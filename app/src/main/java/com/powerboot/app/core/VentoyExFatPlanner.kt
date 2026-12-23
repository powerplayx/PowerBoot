package com.powerboot.app.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.ZoneOffset

/**
 * One ISO file to copy into the Ventoy data partition after VTOYEFI has been written.
 * [name] is the user-visible file name; the planner turns it into a safe, unique exFAT name.
 */
data class IsoFileSpec(
    val name: String,
    val sizeBytes: Long,
)

/** An ISO file placed contiguously in the exFAT cluster heap with an exFAT directory entry set. */
data class PlannedIsoFile(
    val name: String,
    val exfatName: String,
    val sizeBytes: Long,
    val firstCluster: Int,
    val clusterCount: Int,
    val rootSlot: Int,
    val entrySet: ByteArray,
)

/**
 * Complete exFAT plan for a Ventoy data partition. File data is allocated contiguously and
 * flagged NoFatChain, so only the root directory chain needs FAT entries. The allocation
 * bitmap and root directory entries cover every planned file up front.
 */
data class VentoyExFatPlan(
    val sectorsPerCluster: Int,
    val volume: VentoyExFatFormatter.VolumeLayout,
    val rootClusterCount: Int,
    val files: List<PlannedIsoFile>,
    val usedClusterCount: Int,
    val isoBytesTotal: Long,
    val freeBytesAfterCopy: Long,
) {
    val clusterBytes: Long get() = sectorsPerCluster.toLong() * VentoyExFatFormatter.SECTOR_SIZE
}

sealed interface VentoyCopyFit {
    data class Ready(val plan: VentoyExFatPlan) : VentoyCopyFit
    data class NotReady(val reason: String) : VentoyCopyFit
}

/**
 * Plans how selected ISO files are laid out inside Ventoy's exFAT data partition. This is
 * pure Kotlin so both the setup screen (space validation) and the installer use the same plan.
 */
object VentoyExFatPlanner {
    private const val ENTRY_SIZE = 32
    private const val ENTRY_TYPE_FILE = 0x85
    private const val ENTRY_TYPE_STREAM = 0xC0
    private const val ENTRY_TYPE_NAME = 0xC1
    private const val FILE_ATTRIBUTE_ARCHIVE = 0x20
    private const val STREAM_FLAG_ALLOCATION_POSSIBLE = 0x01
    private const val STREAM_FLAG_NO_FAT_CHAIN = 0x02
    private const val MAX_NAME_UNITS = 255
    private const val NAME_UNITS_PER_ENTRY = 15

    private data class EncodedName(
        val originalName: String,
        val exfatName: String,
        val sizeBytes: Long,
        val entryCount: Int,
        val rootSlot: Int,
    )

    fun plan(
        layout: VentoyLayout,
        files: List<IsoFileSpec>,
        timestampMillis: Long = System.currentTimeMillis(),
    ): VentoyCopyFit {
        val spc = VentoyExFatFormatter.sectorsPerCluster(layout.part1SectorCount)
        val volume = runCatching {
            VentoyExFatFormatter.computeVolumeLayout(layout.part1SectorCount, spc)
        }.getOrElse {
            return VentoyCopyFit.NotReady("The Ventoy data partition is too small for exFAT.")
        }
        val clusterBytes = spc.toLong() * VentoyExFatFormatter.SECTOR_SIZE
        val slotsPerCluster = (clusterBytes / ENTRY_SIZE).toInt()

        if (files.any { it.sizeBytes <= 0L }) {
            val empty = files.first { it.sizeBytes <= 0L }
            return VentoyCopyFit.NotReady("${empty.name} is empty and can't be copied to the Ventoy partition.")
        }

        val usedNames = HashSet<String>()
        val encoded = ArrayList<EncodedName>(files.size)
        var nextSlot = 3 // 0: allocation bitmap, 1: upcase table, 2: volume label.
        for (file in files) {
            val exfatName = uniqueExfatName(file.name, usedNames)
            val entryCount = 2 + (exfatName.length + NAME_UNITS_PER_ENTRY - 1) / NAME_UNITS_PER_ENTRY
            encoded += EncodedName(file.name, exfatName, file.sizeBytes, entryCount, nextSlot)
            nextSlot += entryCount
        }
        if (nextSlot.toLong() > Int.MAX_VALUE) {
            return VentoyCopyFit.NotReady("Too many ISO directory entries for one Ventoy partition.")
        }
        val rootClusterCount = ((nextSlot + slotsPerCluster - 1) / slotsPerCluster).coerceAtLeast(1)
        val firstFileCluster = volume.rootDirFirstCluster.toLong() + rootClusterCount
        val lastClusterNumber = volume.clusterCount + 1L
        val availableFileClusters = (lastClusterNumber - firstFileCluster + 1L).coerceAtLeast(0L)
        val availableFileBytes = availableFileClusters * clusterBytes
        val totalIsoBytes = files.sumOf { it.sizeBytes }
        if (firstFileCluster > lastClusterNumber || totalIsoBytes > availableFileBytes) {
            return VentoyCopyFit.NotReady(
                "The selected ISO files need ${Formatters.bytes(totalIsoBytes)}, but this Ventoy data partition has only " +
                    "${Formatters.bytes(availableFileBytes)} free for files. Remove an ISO or use a larger drive.",
            )
        }

        var nextCluster = firstFileCluster
        var totalFileClusters = 0L
        val timestamp = dosTimestamp(timestampMillis)
        val planned = ArrayList<PlannedIsoFile>(encoded.size)
        for (name in encoded) {
            val clusters = maxOf(1L, (name.sizeBytes + clusterBytes - 1L) / clusterBytes)
            if (clusters > lastClusterNumber - nextCluster + 1L || nextCluster + clusters - 1L > Int.MAX_VALUE) {
                return VentoyCopyFit.NotReady(
                    "The selected ISO files don't fit in the free space on this Ventoy data partition.",
                )
            }
            val firstCluster = nextCluster.toInt()
            val entrySet = buildEntrySet(
                name = name.exfatName,
                sizeBytes = name.sizeBytes,
                firstCluster = firstCluster,
                timestamp = timestamp,
                entryCount = name.entryCount,
            )
            planned += PlannedIsoFile(
                name = name.originalName,
                exfatName = name.exfatName,
                sizeBytes = name.sizeBytes,
                firstCluster = firstCluster,
                clusterCount = clusters.toInt(),
                rootSlot = name.rootSlot,
                entrySet = entrySet,
            )
            nextCluster += clusters
            totalFileClusters += clusters
        }

        val usedClusterCount = volume.bitmapClusterCount.toLong() +
            volume.upcaseClusterCount.toLong() + rootClusterCount + totalFileClusters
        if (usedClusterCount > volume.clusterCount || usedClusterCount > Int.MAX_VALUE) {
            return VentoyCopyFit.NotReady("The selected ISO files don't fit in the free space on this Ventoy data partition.")
        }
        val freeBytesAfterCopy = (volume.clusterCount - usedClusterCount) * clusterBytes
        return VentoyCopyFit.Ready(
            VentoyExFatPlan(
                sectorsPerCluster = spc,
                volume = volume,
                rootClusterCount = rootClusterCount,
                files = planned,
                usedClusterCount = usedClusterCount.toInt(),
                isoBytesTotal = totalIsoBytes,
                freeBytesAfterCopy = freeBytesAfterCopy,
            ),
        )
    }

    /** Builds the complete root directory across its contiguous cluster chain. */
    fun buildRootDirectory(plan: VentoyExFatPlan): ByteArray {
        val clusterBytes = plan.clusterBytes.toInt()
        val root = ByteArray(clusterBytes * plan.rootClusterCount)
        val metadata = VentoyExFatFormatter.buildRootDirectoryCluster(plan.sectorsPerCluster, plan.volume)
        metadata.copyInto(root, 0, 0, minOf(metadata.size, root.size))
        for (file in plan.files) {
            val offset = file.rootSlot * ENTRY_SIZE
            require(offset >= 0 && offset + file.entrySet.size <= root.size) { "File directory entry is outside the root directory" }
            file.entrySet.copyInto(root, offset)
        }
        return root
    }

    fun exfatMetadataBytes(plan: VentoyExFatPlan): Long =
        24L * VentoyExFatFormatter.SECTOR_SIZE +
            plan.volume.fatLengthSectors.toLong() * VentoyExFatFormatter.SECTOR_SIZE +
            plan.clusterBytes * (plan.volume.bitmapClusterCount + plan.volume.upcaseClusterCount + plan.rootClusterCount)

    private fun buildEntrySet(
        name: String,
        sizeBytes: Long,
        firstCluster: Int,
        timestamp: Int,
        entryCount: Int,
    ): ByteArray {
        val nameUnits = name.toByteArray(Charsets.UTF_16LE)
        val set = ByteArray(entryCount * ENTRY_SIZE)
        val le = ByteBuffer.wrap(set).order(ByteOrder.LITTLE_ENDIAN)

        // File directory entry (0x85).
        set[0] = ENTRY_TYPE_FILE.toByte()
        set[1] = (entryCount - 1).toByte()
        le.putShort(4, FILE_ATTRIBUTE_ARCHIVE.toShort())
        le.putInt(8, timestamp)
        le.putInt(12, timestamp)
        le.putInt(16, timestamp)

        // Stream extension directory entry (0xC0).
        val stream = ENTRY_SIZE
        set[stream] = ENTRY_TYPE_STREAM.toByte()
        set[stream + 1] = (STREAM_FLAG_ALLOCATION_POSSIBLE or STREAM_FLAG_NO_FAT_CHAIN).toByte()
        set[stream + 3] = name.length.toByte()
        le.putShort(stream + 4, exfatNameHash(name).toShort())
        le.putLong(stream + 8, sizeBytes) // ValidDataLength
        le.putInt(stream + 20, firstCluster)
        le.putLong(stream + 24, sizeBytes) // DataLength

        // File name directory entries (0xC1), 15 UTF-16 code units each.
        val nameEntryCount = entryCount - 2
        for (index in 0 until nameEntryCount) {
            val entryOffset = (2 + index) * ENTRY_SIZE
            set[entryOffset] = ENTRY_TYPE_NAME.toByte()
            val sourceOffset = index * NAME_UNITS_PER_ENTRY * 2
            val copyBytes = minOf((NAME_UNITS_PER_ENTRY * 2), nameUnits.size - sourceOffset).coerceAtLeast(0)
            if (copyBytes > 0) nameUnits.copyInto(set, entryOffset + 2, sourceOffset, sourceOffset + copyBytes)
        }

        // SetChecksum covers the whole set except bytes 2..3 (the checksum field itself).
        var checksum = 0
        for (index in set.indices) {
            if (index == 2 || index == 3) continue
            checksum = rotateRight16(checksum) + (set[index].toInt() and 0xFF)
            checksum = checksum and 0xFFFF
        }
        le.putShort(2, checksum.toShort())
        return set
    }

    private fun exfatNameHash(name: String): Int {
        var hash = 0
        for (unit in name) {
            val upper = VentoyExFatFormatter.upcaseCodeUnit(unit.code)
            hash = (rotateRight16(hash) + (upper and 0xFF)) and 0xFFFF
            hash = (rotateRight16(hash) + ((upper ushr 8) and 0xFF)) and 0xFFFF
        }
        return hash
    }

    private fun rotateRight16(value: Int): Int =
        ((value and 1) shl 15) or ((value ushr 1) and 0x7FFF)

    private fun uniqueExfatName(rawName: String, usedNames: MutableSet<String>): String {
        val cleaned = sanitizeName(rawName)
        val dot = cleaned.lastIndexOf('.')
        var stem = if (dot > 0) cleaned.substring(0, dot) else cleaned
        var extension = if (dot > 0) cleaned.substring(dot) else ".iso"
        if (extension.length > 32) extension = extension.take(32)
        stem = truncateUnits(stem, (MAX_NAME_UNITS - extension.length).coerceAtLeast(1)).trimEnd(' ', '.')
        if (stem.isEmpty()) stem = "image"
        var candidate = stem + extension
        var suffixNumber = 2
        while (!usedNames.add(upcaseName(candidate))) {
            val suffix = " ($suffixNumber)"
            val allowedStem = (MAX_NAME_UNITS - extension.length - suffix.length).coerceAtLeast(1)
            val shortStem = truncateUnits(stem, allowedStem).trimEnd(' ', '.')
            candidate = (shortStem.ifEmpty { "image" }) + suffix + extension
            suffixNumber++
        }
        return candidate
    }

    private fun sanitizeName(rawName: String): String {
        val name = rawName.trim().substringAfterLast('/').substringAfterLast('\\')
        val cleaned = buildString(name.length) {
            for (character in name) {
                val invalid = character.code < 0x20 || character in "<>:\"/\\|?*"
                append(if (invalid) '_' else character)
            }
        }.trimEnd(' ', '.')
        if (cleaned.isEmpty()) return "image.iso"
        return cleaned
    }

    private fun truncateUnits(value: String, maxUnits: Int): String {
        if (maxUnits <= 0) return ""
        if (value.length <= maxUnits) return value
        var end = maxUnits
        if (end > 0 && value[end - 1].isHighSurrogate()) end--
        return value.substring(0, end)
    }

    private fun upcaseName(name: String): String = buildString(name.length) {
        for (unit in name) append(VentoyExFatFormatter.upcaseCodeUnit(unit.code).toChar())
    }

    private fun dosTimestamp(epochMillis: Long): Int {
        val dateTime = Instant.ofEpochMilli(epochMillis).atZone(ZoneOffset.UTC)
        if (dateTime.year !in 1980..2107) {
            return (1 shl 21).toInt() // 1980-01-01 00:00:00
        }
        val date = ((dateTime.year - 1980) shl 9) or (dateTime.monthValue shl 5) or dateTime.dayOfMonth
        val time = (dateTime.hour shl 11) or (dateTime.minute shl 5) or (dateTime.second / 2)
        return (date shl 16) or time
    }
}
