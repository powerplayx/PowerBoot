package com.powerboot.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageClassifierTest {
    private class SyntheticImage(val bytes: ByteArray) {
        val readAt: (Long, Int) -> ByteArray? = { offset, length ->
            if (offset < 0 || offset >= bytes.size) {
                ByteArray(0)
            } else {
                val start = offset.toInt()
                val end = minOf(bytes.size, start + length)
                bytes.copyOfRange(start, end)
            }
        }

        fun analyze(name: String): ImageAnalysis =
            ImageClassifier.analyze(name, bytes.size.toLong(), readAt)
    }

    private fun putLe32(data: ByteArray, offset: Int, value: Long) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun directoryRecord(extent: Long, length: Long, isDirectory: Boolean, name: String): ByteArray {
        val nameBytes = name.toByteArray(Charsets.US_ASCII)
        val recordLength = (33 + nameBytes.size + 1) and 1.inv()
        val record = ByteArray(recordLength)
        record[0] = recordLength.toByte()
        putLe32(record, 2, extent)
        putLe32(record, 10, length)
        record[25] = if (isDirectory) 0x02 else 0x00
        record[32] = nameBytes.size.toByte()
        nameBytes.copyInto(record, 33)
        return record
    }

    private fun writeDirectory(target: ByteArray, sector: Int, entries: List<ByteArray>) {
        val base = sector * 2048
        var cursor = base
        for (entry in entries) {
            entry.copyInto(target, cursor)
            cursor += entry.size
        }
    }

    /** Builds a tiny valid-enough ISO 9660 layout with a PVD, El Torito record and file tree. */
    private fun isoImage(hybridMbr: Boolean, windowsFiles: Boolean, volumeLabel: String = "TEST_ISO"): SyntheticImage {
        val bytes = ByteArray(40 * 2048)
        val pvd = 16 * 2048
        bytes[pvd] = 1
        "CD001".toByteArray().copyInto(bytes, pvd + 1)
        volumeLabel.toByteArray().copyInto(bytes, pvd + 40)
        putLe32(bytes, pvd + 156 + 2, 20)
        putLe32(bytes, pvd + 156 + 10, 2048)
        bytes[pvd + 156] = 34
        bytes[pvd + 156 + 25] = 0x02

        val boot = 17 * 2048
        bytes[boot] = 0
        "CD001".toByteArray().copyInto(bytes, boot + 1)
        "EL TORITO SPECIFICATION".toByteArray().copyInto(bytes, boot + 7)
        val terminator = 18 * 2048
        bytes[terminator] = 0xFF.toByte()
        "CD001".toByteArray().copyInto(bytes, terminator + 1)

        if (windowsFiles) {
            val install = directoryRecord(22, 4096, false, "INSTALL.WIM;1")
            writeDirectory(bytes, 21, listOf(install))
            writeDirectory(bytes, 20, listOf(directoryRecord(21, 2048, true, "SOURCES")))
        } else {
            writeDirectory(bytes, 20, listOf(directoryRecord(22, 2048, false, "README.TXT;1")))
        }

        if (hybridMbr) {
            bytes[510] = 0x55
            bytes[511] = 0xAA.toByte()
            bytes[446 + 4] = 0x83.toByte()
            putLe32(bytes, 446 + 12, 1)
        }
        return SyntheticImage(bytes)
    }

    @Test
    fun hybridIsoIsRawWritableAndReportsBootMetadata() {
        val analysis = isoImage(hybridMbr = true, windowsFiles = false).analyze("ubuntu-24.04-desktop-amd64.iso")

        assertEquals(ImageKind.HYBRID_ISO, analysis.kind)
        assertTrue(analysis.canFlash)
        assertEquals("TEST_ISO", analysis.volumeLabel)
        assertTrue(analysis.hasIso9660)
        assertTrue(analysis.hasMbr)
        assertTrue(analysis.hasElTorito)
        assertFalse(analysis.containsWindowsInstall)
        assertTrue(analysis.blockingReason == null)
        assertTrue(analysis.findings.none { it.severity == FindingSeverity.WARNING })
        assertTrue(analysis.details.any { it.first == "El Torito boot record" && it.second == "Present" })
    }

    @Test
    fun pureIsoIsRejectedWithGuidance() {
        val analysis = isoImage(hybridMbr = false, windowsFiles = false).analyze("debian-12.5.0-amd64-netinst.iso")

        assertEquals(ImageKind.PURE_ISO, analysis.kind)
        assertFalse(analysis.canFlash)
        assertNotNull(analysis.blockingReason)
        assertTrue(analysis.blockingReason!!.contains("hybrid MBR"))
        assertTrue(analysis.hasElTorito)
    }

    @Test
    fun windowsInstallMediaIsDetectedAndBlocked() {
        val analysis = isoImage(hybridMbr = false, windowsFiles = true, volumeLabel = "CCCOMA_X64FRE_EN-US_DV9")
            .analyze("Win11_24H2_English_x64.iso")

        assertEquals(ImageKind.WINDOWS_ISO, analysis.kind)
        assertEquals("CCCOMA_X64FRE_EN-US_DV9", analysis.volumeLabel)
        assertTrue(analysis.containsWindowsInstall)
        assertFalse(analysis.canFlash)
        assertTrue(analysis.blockingReason!!.contains("Windows"))
        assertTrue(analysis.blockingReason!!.contains("Rufus"))
        assertTrue(analysis.details.any { it.first == "Windows installer files" })
    }

    @Test
    fun hybridWindowsImageIsAllowedOnlyWithAWarning() {
        val analysis = isoImage(hybridMbr = true, windowsFiles = true).analyze("windows-community-raw.iso")

        assertEquals(ImageKind.HYBRID_ISO, analysis.kind)
        assertTrue(analysis.canFlash)
        assertTrue(analysis.containsWindowsInstall)
        assertTrue(analysis.warnings.any { it.contains("specifically built") })
    }

    @Test
    fun rawImageWithMbrAndGptIsRecognized() {
        val bytes = ByteArray(128 * 1024) { 0x11 }
        bytes[510] = 0x55
        bytes[511] = 0xAA.toByte()
        bytes[446 + 4] = 0xEE.toByte()
        putLe32(bytes, 446 + 12, 1)
        "EFI PART".toByteArray().copyInto(bytes, 512)

        val analysis = SyntheticImage(bytes).analyze("beaglebone.img")

        assertEquals(ImageKind.RAW_IMAGE, analysis.kind)
        assertTrue(analysis.canFlash)
        assertTrue(analysis.hasMbr)
        assertTrue(analysis.hasGpt)
        assertTrue(analysis.headline.contains("GPT"))
        assertTrue(analysis.warnings.isEmpty())
    }

    @Test
    fun rawFileWithoutBootSignatureIsAllowedWithWarning() {
        val bytes = ByteArray(128 * 1024) { 0 }
        val analysis = SyntheticImage(bytes).analyze("firmware.img")

        assertEquals(ImageKind.RAW_IMAGE, analysis.kind)
        assertTrue(analysis.canFlash)
        assertTrue(analysis.warnings.single().contains("boot signature"))
    }

    @Test
    fun compressedImageIsBlockedAndNotMistakenForRaw() {
        val analysis = isoImage(hybridMbr = true, windowsFiles = false).analyze("ubuntu.iso.xz")

        assertEquals(ImageKind.COMPRESSED, analysis.kind)
        assertFalse(analysis.canFlash)
        assertTrue(analysis.blockingReason!!.contains("Extract"))
    }

    @Test
    fun unknownFileAndCorruptIsoAreRejected() {
        val text = SyntheticImage("hello world, not an image".toByteArray()).analyze("notes.txt")
        assertEquals(ImageKind.UNKNOWN, text.kind)
        assertFalse(text.canFlash)

        val fakeIso = SyntheticImage(ByteArray(64 * 1024) { 0x42 }).analyze("broken.iso")
        assertEquals(ImageKind.UNKNOWN, fakeIso.kind)
        assertTrue(fakeIso.blockingReason!!.contains("ISO 9660"))
    }

    @Test
    fun emptyFileIsRejected() {
        val analysis = ImageClassifier.analyze("empty.img", 0L) { _, _ -> ByteArray(0) }
        assertFalse(analysis.canFlash)
        assertEquals(ImageKind.UNKNOWN, analysis.kind)
        assertTrue(analysis.blockingReason!!.contains("empty"))
    }
}

