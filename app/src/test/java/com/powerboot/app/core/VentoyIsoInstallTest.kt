package com.powerboot.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.Locale

class VentoyIsoInstallTest {
    private class MemoryBlockDevice(override val capacityBytes: Long) : BlockDevice {
        override val blockSize: Int = 512
        val data = ByteArray(capacityBytes.toInt()) { 0xA5.toByte() }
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

    private fun source(name: String, data: ByteArray, declaredSize: Long = data.size.toLong()): VentoyIsoSource =
        VentoyIsoSource(name, declaredSize) { ByteArrayInputStream(data) }

    private fun newInstaller(): VentoyInstaller {
        val random = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(20261224L) }
        val ticks = longArrayOf(0L)
        return VentoyInstaller(
            nanoClock = { ticks[0] += 20_000_000L; ticks[0] },
            progressIntervalNanos = 0L,
            random = random,
        )
    }

    private fun leInt(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun clusterByteOffset(
        layout: VentoyLayout,
        plan: VentoyExFatPlan,
        cluster: Int,
    ): Int = ((layout.part1StartSector + plan.volume.clusterHeapOffsetSectors +
        (cluster - 2L) * plan.sectorsPerCluster) * 512L).toInt()

    private fun rootByteOffset(layout: VentoyLayout, plan: VentoyExFatPlan): Int =
        clusterByteOffset(layout, plan, plan.volume.rootDirFirstCluster)

    private fun bitmapByteOffset(layout: VentoyLayout, plan: VentoyExFatPlan): Int =
        clusterByteOffset(layout, plan, plan.volume.bitmapFirstCluster)

    private fun expectedNameHash(name: String): Int {
        var hash = 0
        for (character in name.uppercase(Locale.ROOT)) {
            hash = (((hash and 1) shl 15) or (hash ushr 1)) + (character.code and 0xFF)
            hash = hash and 0xFFFF
            hash = (((hash and 1) shl 15) or (hash ushr 1)) + ((character.code ushr 8) and 0xFF)
            hash = hash and 0xFFFF
        }
        return hash
    }

    private fun expectedSetChecksum(entries: ByteArray): Int {
        var checksum = 0
        for (index in entries.indices) {
            if (index == 2 || index == 3) continue
            checksum = (((checksum and 1) shl 15) or (checksum ushr 1)) + (entries[index].toInt() and 0xFF)
            checksum = checksum and 0xFFFF
        }
        return checksum
    }

    private fun assertDirectoryEntry(
        device: MemoryBlockDevice,
        entryOffset: Int,
        expectedName: String,
        expectedSize: Long,
        expectedFirstCluster: Int,
    ) {
        val nameUnits = expectedName.length
        val entryCount = 2 + (nameUnits + 14) / 15
        val entries = device.data.copyOfRange(entryOffset, entryOffset + entryCount * 32)
        val le = ByteBuffer.wrap(entries).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x85, entries[0].toInt() and 0xFF)
        assertEquals(entryCount - 1, entries[1].toInt() and 0xFF)
        assertEquals(0x20, le.getShort(4).toInt() and 0xFFFF)
        assertEquals(expectedSetChecksum(entries), le.getShort(2).toInt() and 0xFFFF)
        assertEquals(0xC0, entries[32].toInt() and 0xFF)
        assertEquals(0x03, entries[33].toInt() and 0xFF)
        assertEquals(nameUnits, entries[35].toInt() and 0xFF)
        assertEquals(expectedNameHash(expectedName), le.getShort(36).toInt() and 0xFFFF)
        assertEquals(expectedSize, le.getLong(40))
        assertEquals(expectedFirstCluster, le.getInt(52))
        assertEquals(expectedSize, le.getLong(56))
        val decoded = ByteArray((entryCount - 2) * 30)
        for (index in 0 until entryCount - 2) {
            entries.copyInto(decoded, index * 30, (2 + index) * 32 + 2, (2 + index) * 32 + 32)
        }
        assertEquals(expectedName, String(decoded, 0, nameUnits * 2, Charsets.UTF_16LE))
    }

    @Test
    fun installsSelectedIsosDirectlyIntoExfatPartition() {
        val device = MemoryBlockDevice(64L * 1024 * 1024)
        val first = pattern(5_000_000, 21)
        val second = pattern(1_234_567, 22)
        val progress = mutableListOf<VentoyProgress>()

        val result = newInstaller().install(
            device = device,
            bootImg = pattern(512, 1),
            coreImg = pattern(1_048_064, 2),
            ventoyDiskImg = pattern(33_554_432, 3),
            style = VentoyPartitionStyle.MBR,
            isoSources = listOf(source("first.iso", first), source("second.iso", second)),
            onProgress = { progress += it },
        )

        val layout = result.layout
        val plan = (
            VentoyExFatPlanner.plan(
                layout,
                listOf(IsoFileSpec("first.iso", first.size.toLong()), IsoFileSpec("second.iso", second.size.toLong())),
            ) as VentoyCopyFit.Ready
            ).plan
        assertEquals(2, result.copiedIsoFiles.size)
        assertEquals("first.iso", result.copiedIsoFiles[0].name)
        assertEquals(first.size.toLong(), result.copiedIsoFiles[0].sizeBytes)
        assertEquals(second.size.toLong(), result.copiedIsoFiles[1].sizeBytes)

        val copyEvents = progress.filter { it.stage == VentoyStage.COPYING_ISOS }
        assertTrue(copyEvents.isNotEmpty())
        assertTrue(copyEvents.any { it.currentFileName == "first.iso" && it.fileIndex == 1 && it.fileCount == 2 })
        assertTrue(copyEvents.any { it.currentFileName == "second.iso" && it.fileIndex == 2 && it.fileCount == 2 })
        assertEquals(plan.isoBytesTotal, copyEvents.last().stageDoneBytes)
        assertTrue(copyEvents.zipWithNext().all { (a, b) -> b.stageDoneBytes >= a.stageDoneBytes })
        assertTrue(progress.zipWithNext().all { (a, b) -> b.overallFraction >= a.overallFraction - 0.0001f })
        assertEquals(1f, progress.last().overallFraction, 0.0001f)

        val root = rootByteOffset(layout, plan)
        assertEquals(0x81, device.data[root].toInt() and 0xFF)
        assertEquals(0x82, device.data[root + 32].toInt() and 0xFF)
        assertEquals(0x83, device.data[root + 64].toInt() and 0xFF)
        val sources = listOf(first, second)
        for ((index, file) in plan.files.withIndex()) {
            assertDirectoryEntry(device, root + file.rootSlot * 32, file.exfatName, file.sizeBytes, file.firstCluster)
            val dataOffset = clusterByteOffset(layout, plan, file.firstCluster)
            val expected = sources[index]
            assertArrayEquals(expected, device.data.copyOfRange(dataOffset, dataOffset + expected.size))
            val padded = ((expected.size + 511) / 512) * 512
            for (offset in expected.size until padded) {
                assertEquals("tail padding for ${file.name}", 0, device.data[dataOffset + offset].toInt())
            }
        }

        val bitmap = bitmapByteOffset(layout, plan)
        for (bit in 0 until plan.usedClusterCount) {
            assertTrue("bitmap bit $bit", device.data[bitmap + bit / 8].toInt() and (1 shl (bit % 8)) != 0)
        }
        assertEquals(0, device.data[bitmap + plan.usedClusterCount / 8].toInt() and (1 shl (plan.usedClusterCount % 8)))

        val rootFatOffset = (layout.part1StartSector + 24L) * 512L + plan.volume.rootDirFirstCluster * 4L
        assertEquals(0xFFFFFFFFL, leInt(device.data, rootFatOffset.toInt()).toLong() and 0xFFFFFFFFL)
        for (file in plan.files) {
            val startBit = file.firstCluster - 2
            assertTrue(device.data[bitmap + startBit / 8].toInt() and (1 shl (startBit % 8)) != 0)
            val lastBit = startBit + file.clusterCount - 1
            assertTrue(device.data[bitmap + lastBit / 8].toInt() and (1 shl (lastBit % 8)) != 0)
        }
    }

    @Test
    fun manyIsosAreCopiedAcrossAnExpandedRootDirectory() {
        val device = MemoryBlockDevice(64L * 1024 * 1024)
        val files = (0 until 350).map { pattern(1_000, it + 100) }
        val sources = files.mapIndexed { index, bytes -> source("image-%03d.iso".format(index), bytes) }
        val result = newInstaller().install(
            device = device,
            bootImg = pattern(512, 4),
            coreImg = pattern(1_048_064, 5),
            ventoyDiskImg = pattern(33_554_432, 6),
            style = VentoyPartitionStyle.MBR,
            isoSources = sources,
        )
        val layout = result.layout
        val plan = (
            VentoyExFatPlanner.plan(
                layout,
                files.indices.map { IsoFileSpec("image-%03d.iso".format(it), 1_000L) },
            ) as VentoyCopyFit.Ready
            ).plan
        assertEquals(350, result.copiedIsoFiles.size)
        assertEquals(2, plan.rootClusterCount)

        val root = rootByteOffset(layout, plan)
        assertEquals(0x85, device.data[root + 1023 * 32].toInt() and 0xFF)
        assertEquals(0xC0, device.data[root + 1024 * 32].toInt() and 0xFF) // stream entry in root cluster #2
        for (index in intArrayOf(0, 340, 349)) {
            val file = plan.files[index]
            assertDirectoryEntry(device, root + file.rootSlot * 32, file.exfatName, file.sizeBytes, file.firstCluster)
            val dataOffset = clusterByteOffset(layout, plan, file.firstCluster)
            assertArrayEquals(files[index], device.data.copyOfRange(dataOffset, dataOffset + 1_000))
        }

        val rootFatOffset = ((layout.part1StartSector + 24L) * 512L).toInt() +
            plan.volume.rootDirFirstCluster * 4
        val firstRootFat = leInt(device.data, rootFatOffset).toLong() and 0xFFFFFFFFL
        assertEquals((plan.volume.rootDirFirstCluster + 1).toLong(), firstRootFat)
        val secondRootFat = leInt(device.data, rootFatOffset + 4).toLong() and 0xFFFFFFFFL
        assertEquals(0xFFFFFFFFL, secondRootFat)
    }

    @Test
    fun cancellationDuringIsoCopyLeavesDriveIncompleteAndFlushes() {
        val device = MemoryBlockDevice(64L * 1024 * 1024)
        val data = pattern(2_000_000, 31)
        val cancelled = booleanArrayOf(false)
        try {
            newInstaller().install(
                device = device,
                bootImg = pattern(512, 7),
                coreImg = pattern(1_048_064, 8),
                ventoyDiskImg = pattern(33_554_432, 9),
                style = VentoyPartitionStyle.MBR,
                isoSources = listOf(source("cancel.iso", data)),
                isCancelled = { cancelled[0] },
                onProgress = {
                    if (it.stage == VentoyStage.COPYING_ISOS && it.stageDoneBytes >= 512 * 1024) cancelled[0] = true
                },
            )
            fail("Expected FlashCancelledException")
        } catch (expected: FlashCancelledException) {
            assertTrue(device.flushes >= 1)
            val layout = VentoyInstaller.computeLayout(device.capacityBytes / 512L, VentoyPartitionStyle.MBR)
            val plan = (
                VentoyExFatPlanner.plan(layout, listOf(IsoFileSpec("cancel.iso", data.size.toLong()))) as VentoyCopyFit.Ready
                ).plan
            val dataOffset = clusterByteOffset(layout, plan, plan.files.single().firstCluster)
            // Exactly one chunk was copied before cancellation; the rest of the ISO was not written.
            assertEquals(0xA5.toByte(), device.data[dataOffset + 600_000])
        }
    }

    @Test
    fun failsWhenIsoEndsBeforeItsReportedSize() {
        val device = MemoryBlockDevice(64L * 1024 * 1024)
        try {
            newInstaller().install(
                device = device,
                bootImg = pattern(512, 10),
                coreImg = pattern(1_048_064, 11),
                ventoyDiskImg = pattern(33_554_432, 12),
                style = VentoyPartitionStyle.MBR,
                isoSources = listOf(source("short.iso", pattern(100_000, 13), declaredSize = 1_000_000L)),
            )
            fail("Expected a FlashException for a short source")
        } catch (expected: FlashException) {
            assertTrue(expected.message!!.contains("ended early"))
        }
    }

    @Test
    fun rejectsOversizedIsoBeforeWritingAnySector() {
        val device = MemoryBlockDevice(64L * 1024 * 1024)
        try {
            newInstaller().install(
                device = device,
                bootImg = pattern(512, 14),
                coreImg = pattern(1_048_064, 15),
                ventoyDiskImg = pattern(33_554_432, 16),
                style = VentoyPartitionStyle.MBR,
                isoSources = listOf(source("huge.iso", pattern(40_000_000, 17))),
            )
            fail("Expected a FlashException for an oversized ISO")
        } catch (expected: FlashException) {
            assertTrue(expected.message!!.contains("free for files"))
        }
        assertEquals(0, device.writes)
        assertEquals(0, device.flushes)
    }
}
