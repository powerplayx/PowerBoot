package com.powerboot.app.core

import java.util.Locale

enum class ImageKind(val label: String) {
    RAW_IMAGE("Raw image"),
    HYBRID_ISO("Hybrid ISO"),
    PURE_ISO("Optical ISO"),
    WINDOWS_ISO("Windows ISO"),
    COMPRESSED("Compressed file"),
    UNKNOWN("Unrecognized"),
}

enum class FindingSeverity { INFO, WARNING, BLOCKER }

data class ImageFinding(val severity: FindingSeverity, val message: String)

data class ImageAnalysis(
    val kind: ImageKind,
    val rawWritable: Boolean,
    val headline: String,
    val summary: String,
    val findings: List<ImageFinding>,
    val volumeLabel: String? = null,
    val hasMbr: Boolean = false,
    val hasGpt: Boolean = false,
    val hasIso9660: Boolean = false,
    val hasElTorito: Boolean = false,
    val containsWindowsInstall: Boolean = false,
    val details: List<Pair<String, String>> = emptyList(),
) {
    val blockingReason: String?
        get() = findings.firstOrNull { it.severity == FindingSeverity.BLOCKER }?.message

    val canFlash: Boolean
        get() = rawWritable && blockingReason == null

    val warnings: List<String>
        get() = findings.filter { it.severity == FindingSeverity.WARNING }.map { it.message }
}

/**
 * Classifies a boot image using only a handful of positioned reads. The file is never loaded into
 * memory as a whole.
 *
 * `readAt(offset, length)` should return up to `length` bytes starting at `offset`, or null/short
 * data at end of file. It may be called for ISO directory extents beyond the initial header.
 */
object ImageClassifier {
    private const val ISO_SECTOR = 2048
    private const val HEADER_BYTES = 64 * 1024
    private const val ISO_PVD_OFFSET = 16 * ISO_SECTOR
    private const val MAX_DIRECTORY_BYTES = 1_048_576

    private val rawExtensions = setOf("img", "raw", "dd", "bin", "wic")
    private val isoExtensions = setOf("iso")
    private val compressedExtensions = setOf("zip", "gz", "gzip", "xz", "bz2", "7z", "rar", "zst", "lz4")
    private val unsupportedDiskExtensions = setOf("dmg", "vhd", "vhdx", "vdi", "vmdk", "wim", "esd", "exe", "msi")

    fun analyze(
        fileName: String,
        sizeBytes: Long,
        readAt: (offset: Long, length: Int) -> ByteArray?,
    ): ImageAnalysis {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val header = readAt(0L, HEADER_BYTES) ?: ByteArray(0)

        if (sizeBytes <= 0L) {
            return blocked(
                kind = ImageKind.UNKNOWN,
                headline = "Empty file",
                summary = "There is nothing to write.",
                message = "The selected file is empty.",
            )
        }

        if (extension in compressedExtensions) {
            return blocked(
                kind = ImageKind.COMPRESSED,
                headline = "Compressed image",
                summary = "Compressed files must be extracted before flashing.",
                message = "Compressed images aren't supported. Extract the .${if (extension == "gzip") "gz" else extension} file first, then choose the resulting .img or .iso.",
            )
        }

        if (extension in unsupportedDiskExtensions) {
            return blocked(
                kind = ImageKind.UNKNOWN,
                headline = "Unsupported disk format",
                summary = "This is not a raw disk image.",
                message = "PowerBoot can't convert .$extension files. Use a raw .img or hybrid .iso image instead.",
            )
        }

        val pvd = parseIsoPrimaryVolumeDescriptor(header, ISO_PVD_OFFSET)
        val isoLike = pvd != null || extension in isoExtensions
        val hasIso9660 = pvd != null
        val hasMbr = detectMbr(header)
        val hasGpt = detectGpt(header)
        val hasBootSignature = hasMbr || hasGpt
        val hasElTorito = detectElTorito(header)
        val volumeLabel = pvd?.volumeLabel?.takeIf { it.isNotBlank() }

        var windowsInspected = true
        val windowsInstall = if (pvd != null) {
            val result = detectWindowsInstaller(pvd, sizeBytes, readAt)
            windowsInspected = result.inspected
            result.detected
        } else {
            false
        }

        val findings = mutableListOf<ImageFinding>()
        val details = mutableListOf<Pair<String, String>>()
        if (pvd != null) {
            details += "ISO 9660" to "Yes${volumeLabel?.let { " · $it" } ?: ""}"
            details += "El Torito boot record" to if (hasElTorito) "Present" else "Not found"
        }
        if (windowsInstall) {
            details += "Windows installer files" to "sources/install.wim or .esd found"
        }

        if (isoLike) {
            if (!hasIso9660) {
                return blocked(
                    kind = ImageKind.UNKNOWN,
                    headline = "Unrecognized ISO",
                    summary = "No ISO 9660 volume descriptor was found.",
                    message = "This file doesn't have a valid ISO 9660 volume descriptor. It may be compressed, corrupted, or an optical format PowerBoot doesn't support.",
                )
            }
            if (windowsInstall && !hasBootSignature) {
                return ImageAnalysis(
                    kind = ImageKind.WINDOWS_ISO,
                    rawWritable = false,
                    headline = "Windows installation media",
                    summary = "Optical-only Windows ISO — raw writing won't make it bootable.",
                    findings = listOf(
                        ImageFinding(
                            FindingSeverity.BLOCKER,
                            "This is Windows installation media. Official Windows ISOs need Rufus's ISO mode on a PC; PowerBoot can't build a bootable Windows installer from this file.",
                        ),
                    ),
                    volumeLabel = volumeLabel,
                    hasMbr = hasMbr,
                    hasGpt = hasGpt,
                    hasIso9660 = hasIso9660,
                    hasElTorito = hasElTorito,
                    containsWindowsInstall = true,
                    details = details,
                )
            }
            if (hasMbr) {
                if (windowsInstall) {
                    findings += ImageFinding(
                        FindingSeverity.WARNING,
                        "Windows installer files and a hybrid MBR were found. Raw writing only works if this image was specifically built for direct USB flashing.",
                    )
                }
                if (!windowsInspected) {
                    findings += ImageFinding(
                        FindingSeverity.WARNING,
                        "Could not inspect the ISO file tree to check for Windows installer files.",
                    )
                }
                details += "Partition table" to if (hasGpt) "MBR + GPT" else "MBR"
                return ImageAnalysis(
                    kind = ImageKind.HYBRID_ISO,
                    rawWritable = true,
                    headline = "Hybrid ISO · raw-writable",
                    summary = "An ISO 9660 image with a hybrid MBR, designed to be written byte-for-byte to a drive.",
                    findings = findings,
                    volumeLabel = volumeLabel,
                    hasMbr = hasMbr,
                    hasGpt = hasGpt,
                    hasIso9660 = hasIso9660,
                    hasElTorito = hasElTorito,
                    containsWindowsInstall = windowsInstall,
                    details = details,
                )
            }
            details += "Partition table" to "Not found"
            return ImageAnalysis(
                kind = ImageKind.PURE_ISO,
                rawWritable = false,
                headline = "Optical-only ISO",
                summary = "No hybrid MBR was found, so a raw write would probably not boot.",
                findings = listOf(
                    ImageFinding(
                        FindingSeverity.BLOCKER,
                        "This ISO has no hybrid MBR. Writing it raw would likely produce an unbootable drive. PowerBoot doesn't extract ISOs or install bootloaders — choose a hybrid Linux ISO, or use Rufus on a PC.",
                    ),
                ),
                volumeLabel = volumeLabel,
                hasMbr = false,
                hasGpt = hasGpt,
                hasIso9660 = true,
                hasElTorito = hasElTorito,
                containsWindowsInstall = windowsInstall,
                details = details,
            )
        }

        val rawLike = extension in rawExtensions || hasBootSignature
        if (rawLike) {
            details += "Partition table" to when {
                hasGpt && hasMbr -> "MBR + GPT"
                hasGpt -> "GPT"
                hasMbr -> "MBR"
                else -> "Not found"
            }
            if (!hasBootSignature) {
                findings += ImageFinding(
                    FindingSeverity.WARNING,
                    "No MBR or GPT boot signature was found. Only write this file raw if its target device expects that.",
                )
            }
            val headline = when {
                hasGpt -> "Raw disk image · GPT"
                hasMbr -> "Raw disk image · MBR"
                else -> "Raw disk image"
            }
            return ImageAnalysis(
                kind = ImageKind.RAW_IMAGE,
                rawWritable = true,
                headline = headline,
                summary = if (hasBootSignature) {
                    "A raw disk image with a recognized partition table, written byte-for-byte."
                } else {
                    "A raw file written byte-for-byte to the drive."
                },
                findings = findings,
                hasMbr = hasMbr,
                hasGpt = hasGpt,
                details = details,
            )
        }

        return blocked(
            kind = ImageKind.UNKNOWN,
            headline = "File not recognized",
            summary = "PowerBoot only writes raw disk images and hybrid ISOs.",
            message = "PowerBoot writes raw disk images (.img, .raw, .dd, .bin, .wic) and hybrid ISOs. This file isn't recognized as either.",
        )
    }

    private fun blocked(kind: ImageKind, headline: String, summary: String, message: String) = ImageAnalysis(
        kind = kind,
        rawWritable = false,
        headline = headline,
        summary = summary,
        findings = listOf(ImageFinding(FindingSeverity.BLOCKER, message)),
        details = emptyList(),
    )

    private fun detectMbr(data: ByteArray): Boolean {
        if (data.size < 512) return false
        if ((data[510].toInt() and 0xFF) != 0x55 || (data[511].toInt() and 0xFF) != 0xAA) return false
        for (i in 0 until 4) {
            val offset = 446 + i * 16
            val type = data[offset + 4].toInt() and 0xFF
            val sectorCount = readLe32(data, offset + 12)
            if (type != 0 && sectorCount != 0L) return true
        }
        return false
    }

    private fun detectGpt(data: ByteArray): Boolean {
        if (data.size < 520) return false
        return ascii(data, 512, 8) == "EFI PART"
    }

    private fun detectElTorito(header: ByteArray): Boolean {
        for (sector in 16..30) {
            val offset = sector * ISO_SECTOR
            if (offset + ISO_SECTOR > header.size) break
            if (ascii(header, offset + 1, 5) != "CD001") continue
            val type = header[offset].toInt() and 0xFF
            if (type == 255) break
            if (type == 0 && ascii(header, offset + 7, 32).trim().startsWith("EL TORITO SPECIFICATION")) {
                return true
            }
        }
        return false
    }

    private fun parseIsoPrimaryVolumeDescriptor(data: ByteArray, offset: Int = ISO_PVD_OFFSET): IsoPvd? {
        if (offset < 0 || offset + ISO_SECTOR > data.size) return null
        if ((data[offset].toInt() and 0xFF) != 1) return null
        if (ascii(data, offset + 1, 5) != "CD001") return null
        val rootRecord = offset + 156
        if (rootRecord + 34 > offset + ISO_SECTOR) return null
        val rootExtent = readLe32(data, rootRecord + 2)
        val rootLength = readLe32(data, rootRecord + 10)
        val label = ascii(data, offset + 40, 32).trim()
        return IsoPvd(rootExtent = rootExtent, rootLength = rootLength, volumeLabel = label)
    }

    private data class IsoPvd(val rootExtent: Long, val rootLength: Long, val volumeLabel: String)

    private data class IsoEntry(val name: String, val isDirectory: Boolean, val extent: Long, val length: Long)

    private data class WindowsCheck(val detected: Boolean, val inspected: Boolean)

    private fun detectWindowsInstaller(
        pvd: IsoPvd,
        fileSize: Long,
        readAt: (Long, Int) -> ByteArray?,
    ): WindowsCheck {
        val root = readDirectory(pvd.rootExtent, pvd.rootLength, fileSize, readAt) ?: return WindowsCheck(false, false)
        val sources = root.firstOrNull { it.isDirectory && it.name.equals("SOURCES", ignoreCase = true) }
            ?: return WindowsCheck(false, true)
        val entries = readDirectory(sources.extent, sources.length, fileSize, readAt)
            ?: return WindowsCheck(false, false)
        val detected = entries.any { entry ->
            !entry.isDirectory && entry.name.equals("INSTALL.WIM", true) ||
                !entry.isDirectory && entry.name.equals("INSTALL.ESD", true) ||
                !entry.isDirectory && entry.name.startsWith("INSTALL.", true) &&
                entry.name.substringAfterLast('.', "").lowercase(Locale.US) in setOf("wim", "esd", "swm")
        }
        return WindowsCheck(detected, true)
    }

    private fun readDirectory(
        extentLba: Long,
        length: Long,
        fileSize: Long,
        readAt: (Long, Int) -> ByteArray?,
    ): List<IsoEntry>? {
        if (extentLba <= 0L || length <= 0L || length > MAX_DIRECTORY_BYTES) return null
        val offset = extentLba * ISO_SECTOR
        if (offset < 0L || offset + length > fileSize) return null
        val data = readAt(offset, length.toInt()) ?: return null
        if (data.isEmpty()) return null
        val entries = mutableListOf<IsoEntry>()
        var cursor = 0
        while (cursor < data.size) {
            val recordLength = data[cursor].toInt() and 0xFF
            if (recordLength == 0) {
                val nextSector = ((cursor / ISO_SECTOR) + 1) * ISO_SECTOR
                if (nextSector <= cursor) break
                cursor = nextSector
                continue
            }
            if (recordLength < 34 || cursor + recordLength > data.size) break
            val flags = data[cursor + 25].toInt() and 0xFF
            val nameLength = data[cursor + 32].toInt() and 0xFF
            if (nameLength <= 0 || 33 + nameLength > recordLength) {
                cursor += recordLength
                continue
            }
            val firstByte = data[cursor + 33].toInt() and 0xFF
            if (firstByte == 0 || firstByte == 1) {
                cursor += recordLength
                continue
            }
            val rawName = String(data, cursor + 33, nameLength, Charsets.US_ASCII)
            val name = rawName.substringBefore(';').trimEnd('.', '\u0000').uppercase(Locale.US)
            val extent = readLe32(data, cursor + 2)
            val dataLength = readLe32(data, cursor + 10)
            entries += IsoEntry(
                name = name,
                isDirectory = (flags and 0x02) != 0,
                extent = extent,
                length = dataLength,
            )
            cursor += recordLength
        }
        return entries
    }

    private fun ascii(data: ByteArray, offset: Int, length: Int): String {
        if (offset < 0 || offset >= data.size) return ""
        val end = minOf(data.size, offset + length)
        return String(data, offset, end - offset, Charsets.US_ASCII).trimEnd('\u0000', ' ')
    }

    private fun readLe32(data: ByteArray, offset: Int): Long {
        if (offset < 0 || offset + 4 > data.size) return 0L
        return (data[offset].toLong() and 0xFFL) or
            ((data[offset + 1].toLong() and 0xFFL) shl 8) or
            ((data[offset + 2].toLong() and 0xFFL) shl 16) or
            ((data[offset + 3].toLong() and 0xFFL) shl 24)
    }
}

