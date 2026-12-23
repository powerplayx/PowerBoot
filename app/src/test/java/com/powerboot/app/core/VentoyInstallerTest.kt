package com.powerboot.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.zip.CRC32

class VentoyInstallerTest {
    private class MemoryBlockDevice(
        override val capacityBytes: Long,
        fill: Byte = 0xA5.toByte(),
    ) : BlockDevice {
        override val blockSize: Int = 512
        val data = ByteArray(capacityBytes.toInt()) { fill }
        var writes = 0
        var reads = 0
        var flushes = 0

        override fun write(byteOffset: Long, data: ByteArray, offset: Int, length: Int) {
            check(byteOffset >= 0 && byteOffset % blockSize == 0L) { "Unaligned write at $byteOffset" }
            check(length > 0 && length % blockSize == 0) { "Unaligned write length $length" }
            check(offset >= 0 && offset + length <= data.size) { "Invalid source slice" }
            check(byteOffset + length <= capacityBytes) { "Write beyond device" }
            System.arraycopy(data, offset, this.data, byteOffset.toInt(), length)
            writes++
        }

        override fun read(byteOffset: Long, data: ByteArray, offset: Int, length: Int) {
            check(byteOffset >= 0 && byteOffset % blockSize == 0L) { "Unaligned read at $byteOffset" }
            check(length > 0 && length % blockSize == 0) { "Unaligned read length $length" }
            System.arraycopy(this.data, byteOffset.toInt(), data, offset, length)
            reads++
        }

        override fun flush() {
            flushes++
        }

        override fun close() = Unit
    }

    private fun pattern(size: Int, seed: Int): ByteArray = ByteArray(size) { index ->
        ((index * 31 + seed * 17 + (index ushr 8)) % 251).toByte()
    }

    private fun leInt(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun leLong(data: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) value = value or ((data[offset + i].toLong() and 0xFF) shl (i * 8))
        return value
    }

    private fun crc32(data: ByteArray, offset: Int, length: Int): Long =
        CRC32().apply { update(data, offset, length) }.value

    private fun newInstaller(): VentoyInstaller {
        val random = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(20261224L) }
        val ticks = longArrayOf(0L)
        return VentoyInstaller(
            nanoClock = { ticks[0] += 20_000_000L; ticks[0] },
            progressIntervalNanos = 0L,
            random = random,
        )
    }

    @Test
    fun mbrLayoutMatchesUpstreamFormulaAndAlignsTo4k() {
        val aligned = VentoyInstaller.computeLayout(131_072L, VentoyPartitionStyle.MBR)
        assertEquals(2048L, aligned.part1StartSector)
        assertEquals(2048L + aligned.part1SectorCount, aligned.part2StartSector)
        assertEquals(0L, aligned.part2StartSector % 8L)
        assertEquals(65_536L, aligned.part2SectorCount)
        assertEquals(131_072L - 65_536L - 1L, aligned.part1EndSector)
        assertEquals(131_071L, aligned.part2EndSector)

        // A disk whose natural boundary isn't 4K-aligned gets part1 shortened.
        val unaligned = VentoyInstaller.computeLayout(131_075L, VentoyPartitionStyle.MBR)
        assertEquals(0L, unaligned.part2StartSector % 8L)
        assertEquals(65_536L, unaligned.part2SectorCount)
        assertEquals(unaligned.part1StartSector + unaligned.part1SectorCount, unaligned.part2StartSector)
        assertTrue(unaligned.part2EndSector <= 131_075L - 1L)
    }

    @Test
    fun gptLayoutReservesBackupTableAndAligns() {
        val disk = 131_072L
        val layout = VentoyInstaller.computeLayout(disk, VentoyPartitionStyle.GPT)
        assertEquals(2048L, layout.part1StartSector)
        assertEquals(layout.part1StartSector + layout.part1SectorCount, layout.part2StartSector)
        assertEquals(0L, layout.part2StartSector % 8L)
        assertEquals(65_536L, layout.part2SectorCount)
        assertTrue(layout.part2EndSector <= disk - 34L)
        assertTrue(layout.part1EndSector < layout.part2StartSector)
        assertTrue(layout.part2StartSector + layout.part2SectorCount - 1L == layout.part2EndSector)
    }

    @Test
    fun fitRejects4kDrivesTinyDrivesAndMbrAbove2Tb() {
        val small = 64L * 1024 * 1024
        assertTrue(VentoyInstaller.fit(small, 4096, VentoyPartitionStyle.MBR) is VentoyFit.NotReady)
        assertTrue(
            (VentoyInstaller.fit(small, 4096, VentoyPartitionStyle.MBR) as VentoyFit.NotReady)
                .reason.contains("512-byte"),
        )
        assertTrue(VentoyInstaller.fit(small, 512, VentoyPartitionStyle.MBR) is VentoyFit.Ready)
        assertTrue(VentoyInstaller.fit(small, 512, VentoyPartitionStyle.GPT) is VentoyFit.Ready)
        assertTrue(VentoyInstaller.fit(16L * 1024 * 1024, 512, VentoyPartitionStyle.MBR) is VentoyFit.NotReady)

        val overTwoTb = (0x1_0000_0000L + 2048L) * 512L
        val mbr = VentoyInstaller.fit(overTwoTb, 512, VentoyPartitionStyle.MBR)
        assertTrue(mbr is VentoyFit.NotReady)
        assertTrue((mbr as VentoyFit.NotReady).reason.contains("GPT"))
        assertTrue(VentoyInstaller.fit(overTwoTb, 512, VentoyPartitionStyle.GPT) is VentoyFit.Ready)
    }

    @Test
    fun exFatFormatterProducesChecksummedBootRegionAndMetadata() {
        val sectors = 63_488L
        val spc = VentoyExFatFormatter.sectorsPerCluster(sectors)
        val layout = VentoyExFatFormatter.computeVolumeLayout(sectors, spc)
        val main = VentoyExFatFormatter.buildMainBootRegion(2048L, sectors, spc, layout.fatLengthSectors, layout.clusterHeapOffsetSectors)

        assertEquals(12 * 512, main.size)
        assertEquals("EXFAT   ", String(main, 3, 8, Charsets.US_ASCII))
        assertEquals(0x55, main[510].toInt() and 0xFF)
        assertEquals(0xAA, main[511].toInt() and 0xFF)
        assertEquals(2048L, leLong(main, 64))
        assertEquals(sectors, leLong(main, 72))
        assertEquals(24, leInt(main, 80))
        assertEquals(layout.fatLengthSectors, leInt(main, 84))
        assertEquals(layout.clusterHeapOffsetSectors.toInt(), leInt(main, 88))
        val checksum = VentoyExFatFormatter.bootChecksum(main)
        val stored = leInt(main, 11 * 512)
        assertEquals(checksum, stored)
        for (offset in 11 * 512 until 12 * 512 step 4) assertEquals(checksum, leInt(main, offset))
        assertArrayEquals(main, VentoyExFatFormatter.buildBackupBootRegion(main))

        val fatSector = VentoyExFatFormatter.buildFatRange(layout, 0, 1)
        assertEquals(0xFFFFFFF8.toInt(), leInt(fatSector, 0))
        assertEquals(-1, leInt(fatSector, 4))
        // Cluster 2 is the single-cluster allocation bitmap; cluster 7 is the root directory.
        assertEquals(-1, leInt(fatSector, 8))
        assertEquals(-1, leInt(fatSector, 7 * 4))
        assertEquals(4, leInt(fatSector, 3 * 4)) // first upcase-table cluster links to the next
        val root = VentoyExFatFormatter.buildRootDirectoryCluster(spc, layout)
        assertEquals(0x81, root[0].toInt() and 0xFF)
        assertEquals(0x82, root[32].toInt() and 0xFF)
        assertEquals(0x83, root[64].toInt() and 0xFF)
        assertEquals("Ventoy", String(root, 66, 12, Charsets.UTF_16LE))
    }

    @Test
    fun installsMbrLayoutWithBothPartitionsAndVentoyPayload() {
        val boot = pattern(512, 1)
        val core = pattern(1_048_064, 2)
        val efi = pattern(33_554_432, 3)
        val device = MemoryBlockDevice(64L * 1024 * 1024)
        val progress = mutableListOf<VentoyProgress>()

        val result = newInstaller().install(
            device = device,
            bootImg = boot,
            coreImg = core,
            ventoyDiskImg = efi,
            style = VentoyPartitionStyle.MBR,
            onProgress = { progress += it },
        )

        val layout = result.layout
        assertEquals(VentoyPartitionStyle.MBR, result.style)
        assertEquals(65_536L, layout.part2StartSector)
        assertEquals(VentoyInstaller.EFI_PARTITION_BYTES, result.efiPartitionBytes)
        assertEquals(layout.part1SectorCount * 512L, result.dataPartitionBytes)
        assertEquals(0x55, device.data[510].toInt() and 0xFF)
        assertEquals(0xAA, device.data[511].toInt() and 0xFF)
        assertEquals(0x07, device.data[450].toInt() and 0xFF)
        assertEquals(0xEF, device.data[466].toInt() and 0xFF)
        assertEquals(layout.part1StartSector, leInt(device.data, 454).toLong())
        assertEquals(layout.part1SectorCount, leInt(device.data, 458).toLong())
        assertEquals(layout.part2StartSector, leInt(device.data, 470).toLong())
        assertEquals(layout.part2SectorCount, leInt(device.data, 474).toLong())

        // boot.img code is preserved, apart from the upstream-randomised disk UUID/signature.
        for (i in 0 until 446) {
            if (i in 384 until 400 || i in 440 until 444) continue
            assertEquals("boot code byte $i", boot[i], device.data[i])
        }
        assertFalse(device.data.copyOfRange(384, 400).all { it == boot[384] })

        assertArrayEquals(core.copyOfRange(0, 2047 * 512), device.data.copyOfRange(512, 2048 * 512))
        val efiOffset = (layout.part2StartSector * 512).toInt()
        assertArrayEquals(efi, device.data.copyOfRange(efiOffset, efiOffset + efi.size))
        assertEquals("EXFAT   ", String(device.data, 2048 * 512 + 3, 8, Charsets.US_ASCII))

        val spc = VentoyExFatFormatter.sectorsPerCluster(layout.part1SectorCount)
        val ex = VentoyExFatFormatter.computeVolumeLayout(layout.part1SectorCount, spc)
        val rootSector = layout.part1StartSector + ex.clusterHeapOffsetSectors + (ex.rootDirFirstCluster - 2L) * spc
        val rootOffset = (rootSector * 512).toInt()
        assertEquals(0x83, device.data[rootOffset + 64].toInt() and 0xFF)
        assertEquals("Ventoy", String(device.data, rootOffset + 66, 12, Charsets.UTF_16LE))

        assertEquals(
            listOf(
                VentoyStage.PARTITION_TABLE,
                VentoyStage.BOOTLOADER,
                VentoyStage.DATA_PARTITION,
                VentoyStage.EFI_PARTITION,
                VentoyStage.VERIFY,
            ),
            progress.map { it.stage }.distinct(),
        )
        assertTrue(progress.zipWithNext().all { (a, b) -> b.overallFraction >= a.overallFraction })
        assertEquals(1f, progress.last().overallFraction)
        assertTrue(result.durationMillis > 0L)
        assertTrue(device.flushes >= 2)
    }

    @Test
    fun installsGptWithBackupHeaderCrcAndGrubPatches() {
        val boot = pattern(512, 5)
        val core = pattern(1_048_064, 6)
        val efi = pattern(33_554_432, 7)
        val device = MemoryBlockDevice(64L * 1024 * 1024)

        val result = newInstaller().install(
            device = device,
            bootImg = boot,
            coreImg = core,
            ventoyDiskImg = efi,
            style = VentoyPartitionStyle.GPT,
        )

        val layout = result.layout
        val diskSectors = device.capacityBytes / 512L
        assertEquals(0xEE, device.data[450].toInt() and 0xFF)
        assertEquals(1, leInt(device.data, 454))
        assertEquals(34L, leLong(device.data, 92))
        for (i in 0 until 446) {
            if (i in 92 until 100 || i in 384 until 400 || i in 440 until 444) continue
            assertEquals("protective MBR boot code byte $i", boot[i], device.data[i])
        }

        val primary = device.data.copyOfRange(512, 1024)
        assertEquals("EFI PART", String(primary, 0, 8, Charsets.US_ASCII))
        assertEquals(0x00010000, leInt(primary, 8))
        assertEquals(92, leInt(primary, 12))
        assertEquals(1L, leLong(primary, 24))
        assertEquals(diskSectors - 1L, leLong(primary, 32))
        assertEquals(34L, leLong(primary, 40))
        assertEquals(diskSectors - 34L, leLong(primary, 48))
        assertEquals(2L, leLong(primary, 72))
        assertEquals(128, leInt(primary, 80))
        assertEquals(128, leInt(primary, 84))
        val storedCrc = leInt(primary, 16)
        val zeroed = primary.copyOf()
        for (i in 16 until 20) zeroed[i] = 0
        assertEquals(storedCrc.toLong() and 0xFFFF_FFFFL, crc32(zeroed, 0, 92))

        val backup = device.data.copyOfRange(((diskSectors - 1L) * 512).toInt(), ((diskSectors - 1L) * 512 + 512).toInt())
        assertEquals("EFI PART", String(backup, 0, 8, Charsets.US_ASCII))
        assertEquals(diskSectors - 1L, leLong(backup, 24))
        assertEquals(1L, leLong(backup, 32))
        assertEquals(diskSectors - 33L, leLong(backup, 72))
        val backupStoredCrc = leInt(backup, 16)
        val backupZeroed = backup.copyOf()
        for (i in 16 until 20) backupZeroed[i] = 0
        assertEquals(backupStoredCrc.toLong() and 0xFFFF_FFFFL, crc32(backupZeroed, 0, 92))

        val primaryEntries = device.data.copyOfRange(1024, 1024 + 128 * 128)
        val backupEntries = device.data.copyOfRange(((diskSectors - 33L) * 512).toInt(), ((diskSectors - 33L) * 512 + 128 * 128).toInt())
        assertArrayEquals(primaryEntries, backupEntries)
        assertEquals(
            leInt(primary, 88).toLong() and 0xFFFF_FFFFL,
            crc32(primaryEntries, 0, primaryEntries.size),
        )
        assertArrayEquals(byteArrayOf(0xA2.toByte(), 0xA0.toByte(), 0xD0.toByte(), 0xEB.toByte()), primaryEntries.copyOfRange(0, 4))
        assertEquals(layout.part1StartSector, leLong(primaryEntries, 32))
        assertEquals(layout.part1EndSector, leLong(primaryEntries, 40))
        assertEquals("Ventoy", String(primaryEntries, 56, 12, Charsets.UTF_16LE))
        val second = 128
        assertEquals(layout.part2StartSector, leLong(primaryEntries, second + 32))
        assertEquals(layout.part2EndSector, leLong(primaryEntries, second + 40))
        assertEquals(Long.MIN_VALUE, leLong(primaryEntries, second + 48))
        assertEquals("VTOYEFI", String(primaryEntries, second + 56, 14, Charsets.UTF_16LE))

        val coreOffset = 34 * 512
        assertEquals(0x23, device.data[coreOffset + 0x1F4].toInt() and 0xFF)
        for (i in 0x1F5..0x1FB) assertEquals(0, device.data[coreOffset + i].toInt())
        for (i in 0 until 0x1F4) assertEquals("core head byte $i", core[i], device.data[coreOffset + i])
        for (i in 0x1FC until 512) assertEquals("core head byte $i", core[i], device.data[coreOffset + i])
        assertArrayEquals(core.copyOfRange(512, 2014 * 512), device.data.copyOfRange(coreOffset + 512, coreOffset + 2014 * 512))

        val efiOffset = (layout.part2StartSector * 512).toInt()
        assertArrayEquals(efi, device.data.copyOfRange(efiOffset, efiOffset + efi.size))
        assertEquals("EXFAT   ", String(device.data, 2048 * 512 + 3, 8, Charsets.US_ASCII))
    }

    @Test
    fun cancelledInstallFlushesAndStopsBeforeFinishing() {
        val device = MemoryBlockDevice(64L * 1024 * 1024)
        val cancelled = booleanArrayOf(false)
        try {
            newInstaller().install(
                device = device,
                bootImg = pattern(512, 10),
                coreImg = pattern(1_048_064, 11),
                ventoyDiskImg = pattern(33_554_432, 12),
                style = VentoyPartitionStyle.MBR,
                isCancelled = { cancelled[0] },
                onProgress = { if (it.stage == VentoyStage.EFI_PARTITION && it.stageDoneBytes > 512 * 1024) cancelled[0] = true },
            )
            fail("Expected FlashCancelledException")
        } catch (expected: FlashCancelledException) {
            assertTrue(device.flushes >= 1)
            val layout = VentoyInstaller.computeLayout(device.capacityBytes / 512L, VentoyPartitionStyle.MBR)
            val efiStart = (layout.part2StartSector * 512).toInt()
            // Only part of the EFI image was written before cancellation.
            assertEquals(0xA5.toByte(), device.data[efiStart + 31 * 1024 * 1024])
        }
    }
}
