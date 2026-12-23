package com.powerboot.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScsiCommandsTest {
    @Test
    fun write10EncodesBigEndianLbaAndTransferLength() {
        val cdb = ScsiCommands.write10(0x12345678L, 0x00A0)
        assertEquals(10, cdb.size)
        assertEquals(0x2A, cdb[0].toInt() and 0xFF)
        assertEquals(0, cdb[1].toInt())
        assertArrayEquals(byteArrayOf(0x12, 0x34, 0x56, 0x78), cdb.copyOfRange(2, 6))
        assertEquals(0, cdb[6].toInt())
        assertEquals(0x00A0, ((cdb[7].toInt() and 0xFF) shl 8) or (cdb[8].toInt() and 0xFF))
        assertEquals(0, cdb[9].toInt())
    }

    @Test
    fun read16AndWrite16EncodeEightByteLba() {
        val read = ScsiCommands.read16(0x0102030405060708L, 0x00010203)
        assertEquals(16, read.size)
        assertEquals(0x88, read[0].toInt() and 0xFF)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8), read.copyOfRange(2, 10))
        assertArrayEquals(byteArrayOf(0, 1, 2, 3), read.copyOfRange(10, 14))

        val write = ScsiCommands.write16(0x1122334455667788L, 2048)
        assertEquals(0x8A, write[0].toInt() and 0xFF)
        assertArrayEquals(
            byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte()),
            write.copyOfRange(2, 10),
        )
        assertArrayEquals(byteArrayOf(0, 0, 0x08, 0x00), write.copyOfRange(10, 14))
    }

    @Test
    fun smallCommandsHaveExpectedOpcodes() {
        assertEquals(0x00, ScsiCommands.testUnitReady()[0].toInt())
        assertEquals(0x12, ScsiCommands.inquiry()[0].toInt())
        assertEquals(36, ScsiCommands.inquiry()[4].toInt())
        assertEquals(18, ScsiCommands.requestSense()[4].toInt())
        assertEquals(0x1A, ScsiCommands.modeSense6()[0].toInt())
        assertEquals(0x3F, ScsiCommands.modeSense6()[2].toInt())
        assertEquals(0x25, ScsiCommands.readCapacity10()[0].toInt())
        assertEquals(0x35, ScsiCommands.synchronizeCache10()[0].toInt())
        val readCapacity16 = ScsiCommands.readCapacity16()
        assertEquals(0x9E, readCapacity16[0].toInt() and 0xFF)
        assertEquals(0x10, readCapacity16[1].toInt() and 0xFF)
        assertEquals(32, readCapacity16[13].toInt() and 0xFF)
        assertArrayEquals(byteArrayOf(0, 0, 0, 32), readCapacity16.copyOfRange(10, 14))
    }

    @Test
    fun parsesInquiryFields() {
        val data = ByteArray(36)
        data[0] = 0x00
        data[1] = 0x80.toByte()
        "SanDisk ".toByteArray().copyInto(data, 8)
        "Cruzer Blade    ".toByteArray().copyInto(data, 16)
        "1.00".toByteArray().copyInto(data, 32)

        val info = ScsiCommands.parseInquiry(data)
        assertEquals(0, info.peripheralDeviceType)
        assertTrue(info.removable)
        assertEquals("SanDisk", info.vendor)
        assertEquals("Cruzer Blade", info.product)
        assertEquals("1.00", info.revision)
        assertEquals("Cruzer Blade", info.displayName)
    }

    @Test
    fun parsesCapacity10AndDetectsThe16ByteSentinel() {
        val data = byteArrayOf(
            0x3B, 0x9A.toByte(), 0xC9.toByte(), 0xFF.toByte(),
            0x00, 0x00, 0x02, 0x00,
        )
        val capacity = ScsiCommands.parseReadCapacity10(data)
        assertEquals(0x3B9AC9FFL, capacity.lastLba)
        assertEquals(512, capacity.blockSize)
        assertEquals((0x3B9AC9FFL + 1L) * 512L, capacity.capacityBytes)

        val sentinel = ScsiCommands.parseReadCapacity10(
            byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0, 0, 2, 0),
        )
        assertEquals(-1L, sentinel.lastLba)
        assertEquals(-1L, sentinel.capacityBytes)
    }

    @Test
    fun parsesCapacity16WithBlockSizeAtOffsetEight() {
        val data = ByteArray(32)
        data[3] = 0x01
        data[4] = 0x02
        data[8] = 0
        data[9] = 0
        data[10] = 0x10
        data[11] = 0
        val capacity = ScsiCommands.parseReadCapacity16(data)
        assertEquals(0x0000000102000000L, capacity.lastLba)
        assertEquals(4096, capacity.blockSize)
    }

    @Test
    fun parsesFixedAndDescriptorSenseData() {
        val fixed = ByteArray(18)
        fixed[0] = 0x70
        fixed[2] = 0x02
        fixed[12] = 0x3A
        fixed[13] = 0x00
        val sense = ScsiCommands.parseSense(fixed)
        assertEquals(2, sense.key)
        assertEquals(0x3A, sense.asc)
        assertTrue(sense.describe().contains("NOT READY"))
        assertTrue(sense.describe().contains("No medium"))

        val descriptor = byteArrayOf(0x72, 0x07, 0x27, 0x00)
        val protectedSense = ScsiCommands.parseSense(descriptor)
        assertEquals(7, protectedSense.key)
        assertTrue(protectedSense.describe().contains("write-protected"))
    }

    @Test
    fun modeSenseWriteProtectBit() {
        assertTrue(ScsiCommands.parseWriteProtectedFromModeSense(byteArrayOf(3, 0, 0x80.toByte())) == true)
        assertFalse(ScsiCommands.parseWriteProtectedFromModeSense(byteArrayOf(3, 0, 0)) == true)
        assertNull(ScsiCommands.parseWriteProtectedFromModeSense(byteArrayOf(3, 0)))
    }
}
