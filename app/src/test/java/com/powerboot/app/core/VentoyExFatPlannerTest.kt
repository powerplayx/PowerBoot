package com.powerboot.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.Locale

class VentoyExFatPlannerTest {
    private val layout: VentoyLayout =
        VentoyInstaller.computeLayout(131_072L, VentoyPartitionStyle.MBR)

    private fun plan(vararg files: IsoFileSpec): VentoyExFatPlan =
        (VentoyExFatPlanner.plan(layout, files.toList(), TIMESTAMP) as VentoyCopyFit.Ready).plan

    @Test
    fun emptyPlanKeepsOneRootClusterAndReportsFreeSpace() {
        val fit = VentoyExFatPlanner.plan(layout, emptyList(), TIMESTAMP)
        val plan = (fit as VentoyCopyFit.Ready).plan
        assertEquals(1, plan.rootClusterCount)
        assertTrue(plan.files.isEmpty())
        assertEquals(0L, plan.isoBytesTotal)
        assertEquals(
            plan.volume.clusterCount - plan.usedClusterCount.toLong(),
            plan.freeBytesAfterCopy / plan.clusterBytes,
        )
        assertEquals(
            plan.volume.bitmapClusterCount + plan.volume.upcaseClusterCount + 1,
            plan.usedClusterCount,
        )
    }

    @Test
    fun plansContiguousClustersUniqueSafeNamesAndExplicitFreeSpace() {
        val longRaw = "x".repeat(260) + ".iso"
        val files = listOf(
            IsoFileSpec("ubuntu-24.04.iso", 700_000L),
            IsoFileSpec("UBUNTU-24.04.ISO", 200_000L),
            IsoFileSpec("a:b?c*d.iso", 1_000L),
            IsoFileSpec(longRaw, 3_200_000L),
        )
        val plan = (VentoyExFatPlanner.plan(layout, files, TIMESTAMP) as VentoyCopyFit.Ready).plan

        assertEquals(4, plan.files.size)
        assertEquals("ubuntu-24.04.iso", plan.files[0].exfatName)
        assertEquals("UBUNTU-24.04 (2).ISO", plan.files[1].exfatName)
        assertEquals("a_b_c_d.iso", plan.files[2].exfatName)
        assertEquals(255, plan.files[3].exfatName.length)
        assertTrue(plan.files[3].exfatName.endsWith(".iso"))
        assertEquals(4, plan.files.map { it.exfatName.lowercase() }.toSet().size)

        assertEquals(3, plan.files[0].rootSlot)
        for (index in plan.files.indices) {
            val file = plan.files[index]
            val expectedClusters = (file.sizeBytes + plan.clusterBytes - 1) / plan.clusterBytes
            assertEquals(expectedClusters.toInt(), file.clusterCount)
            if (index > 0) {
                val previous = plan.files[index - 1]
                assertEquals(previous.firstCluster + previous.clusterCount, file.firstCluster)
                assertEquals(previous.rootSlot + previous.entrySet.size / 32, file.rootSlot)
            }
        }
        val last = plan.files.last()
        assertTrue(last.rootSlot + last.entrySet.size / 32 <= plan.rootClusterCount * (plan.clusterBytes / 32).toInt())
        assertTrue(plan.usedClusterCount > plan.volume.bitmapClusterCount + plan.volume.upcaseClusterCount + 1)
        assertEquals(
            (plan.volume.clusterCount - plan.usedClusterCount.toLong()) * plan.clusterBytes,
            plan.freeBytesAfterCopy,
        )
        assertEquals(files.sumOf { it.sizeBytes }, plan.isoBytesTotal)
    }

    @Test
    fun rejectsOversizedEmptyAndTooManyFilesWithActionableReasons() {
        val tooBig = VentoyExFatPlanner.plan(layout, listOf(IsoFileSpec("huge.iso", 64L * 1024 * 1024)), TIMESTAMP)
        assertTrue(tooBig is VentoyCopyFit.NotReady)
        assertTrue((tooBig as VentoyCopyFit.NotReady).reason.contains("free for files"))

        val empty = VentoyExFatPlanner.plan(layout, listOf(IsoFileSpec("empty.iso", 0L)), TIMESTAMP)
        assertTrue(empty is VentoyCopyFit.NotReady)
        assertTrue((empty as VentoyCopyFit.NotReady).reason.contains("empty"))

        val many = (0 until 40_000).map { IsoFileSpec("file-$it.iso", 1_000L) }
        val tooMany = VentoyExFatPlanner.plan(layout, many, TIMESTAMP)
        assertTrue(tooMany is VentoyCopyFit.NotReady)
    }

    @Test
    fun manyFilesSpillIntoAnExtraRootClusterWithoutGaps() {
        val files = (0 until 350).map { IsoFileSpec("image-%03d.iso".format(it), 1_000L) }
        val plan = (VentoyExFatPlanner.plan(layout, files, TIMESTAMP) as VentoyCopyFit.Ready).plan
        assertEquals(2, plan.rootClusterCount)
        assertEquals(1023, plan.files[340].rootSlot) // its 3-slot entry set crosses the cluster boundary
        assertTrue(plan.files[340].rootSlot + plan.files[340].entrySet.size / 32 > 1024)

        val root = VentoyExFatPlanner.buildRootDirectory(plan)
        assertEquals(2 * plan.clusterBytes, root.size.toLong())
        assertEquals(0x81, root[0].toInt() and 0xFF)
        assertEquals(0x82, root[32].toInt() and 0xFF)
        assertEquals(0x83, root[64].toInt() and 0xFF)
        val crossFile = plan.files[340]
        val offset = crossFile.rootSlot * 32
        assertEquals(0x85, root[offset].toInt() and 0xFF)
        assertEquals(0xC0, root[offset + 32].toInt() and 0xFF)
        assertEquals(0xC1, root[offset + 64].toInt() and 0xFF)
        assertEquals(3, crossFile.entrySet.size / 32) // file + stream + one name entry
        val last = plan.files.last()
        assertEquals(0xC1, root[last.rootSlot * 32 + 64].toInt() and 0xFF)
    }

    @Test
    fun entrySetDescribesFileWithValidChecksumNameHashAndTimestamps() {
        val name = "Example Long ISO Name.iso"
        val size = 3_456_789L
        val plan = plan(IsoFileSpec(name, size))
        val file = plan.files.single()
        val entries = file.entrySet
        val le = ByteBuffer.wrap(entries).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(4, entries.size / 32) // file + stream + 2 name entries
        assertEquals(0x85, entries[0].toInt() and 0xFF)
        assertEquals(3, entries[1].toInt() and 0xFF)
        assertEquals(0x20, le.getShort(4).toInt())

        assertEquals(0xC0, entries[32].toInt() and 0xFF)
        assertEquals(0x03, entries[33].toInt() and 0xFF) // AllocationPossible | NoFatChain
        assertEquals(name.length, entries[35].toInt() and 0xFF)
        assertEquals(expectedNameHash(name), le.getShort(36).toInt() and 0xFFFF)
        assertEquals(size, le.getLong(40))
        assertEquals(file.firstCluster, le.getInt(52))
        assertEquals(size, le.getLong(56))

        assertEquals(0xC1, entries[64].toInt() and 0xFF)
        assertEquals(0xC1, entries[96].toInt() and 0xFF)
        val nameBytes = ByteArray(name.toByteArray(StandardCharsets.UTF_16LE).size)
        val nameUnits = entries.copyOfRange(66, 96) + entries.copyOfRange(98, 128)
        nameUnits.copyInto(nameBytes, 0, 0, nameBytes.size)
        assertEquals(name, String(nameBytes, StandardCharsets.UTF_16LE))
        val lastEntryOffset = 96 // second name entry (entryCount is 4)
        val usedUnitsInLastEntry = name.length - 15
        assertEquals(0, entries[lastEntryOffset + 2 + usedUnitsInLastEntry * 2].toInt())
        assertEquals(expectedSetChecksum(entries), le.getShort(2).toInt() and 0xFFFF)
    }

    @Test
    fun timestampFieldsArePopulatedAndConsistent() {
        val plan = plan(IsoFileSpec("time.iso", 1_000L))
        val entries = plan.files.single().entrySet
        val le = ByteBuffer.wrap(entries).order(ByteOrder.LITTLE_ENDIAN)
        val created = le.getInt(8)
        val modified = le.getInt(12)
        val accessed = le.getInt(16)
        assertEquals(created, modified)
        assertEquals(created, accessed)
        assertTrue(created != 0)
        // 2023-11-14 22:13:20 UTC. Encoded as DOS date in the upper half and DOS time in the lower.
        val year = 2023
        val date = ((year - 1980) shl 9) or (11 shl 5) or 14
        val time = (22 shl 11) or (13 shl 5) or (20 / 2)
        assertEquals((date shl 16) or time, created)
        // All UTC-offset bytes are zero (UTC), as are the 10 ms increment bytes.
        assertEquals(0, entries[20].toInt())
        assertEquals(0, entries[21].toInt())
        assertEquals(0, entries[22].toInt())
        assertEquals(0, entries[23].toInt())
        assertEquals(0, entries[24].toInt())
    }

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

    private companion object {
        const val TIMESTAMP = 1_700_000_000_000L
    }
}
