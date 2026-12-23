package com.powerboot.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScsiBotProtocolTest {
    @Test
    fun buildsA31ByteCommandBlockWrapperForDataOut() {
        val cdb = ScsiCommands.write10(0x12345678L, 0x00A0)
        val cbw = ScsiBotProtocol.buildCbw(
            tag = 0x11223344,
            dataTransferLength = 0x00020000,
            dataIn = false,
            lun = 0,
            cdb = cdb,
        )

        assertEquals(31, cbw.size)
        // dCBWSignature "USBC", little endian.
        assertArrayEquals(byteArrayOf(0x55, 0x53, 0x42, 0x43), cbw.copyOfRange(0, 4))
        assertArrayEquals(byteArrayOf(0x44, 0x33, 0x22, 0x11), cbw.copyOfRange(4, 8))
        assertArrayEquals(byteArrayOf(0x00, 0x00, 0x02, 0x00), cbw.copyOfRange(8, 12))
        assertEquals(0, cbw[12].toInt() and 0xFF)
        assertEquals(0, cbw[13].toInt())
        assertEquals(10, cbw[14].toInt())
        assertArrayEquals(cdb, cbw.copyOfRange(15, 25))
        assertTrue(cbw.copyOfRange(25, 31).all { it == 0.toByte() })
    }

    @Test
    fun buildsDataInAndNoDataWrappers() {
        val cdb = ScsiCommands.read10(0L, 1)
        val dataIn = ScsiBotProtocol.buildCbw(7, 512, dataIn = true, lun = 2, cdb = cdb)
        assertEquals(0x80, dataIn[12].toInt() and 0xFF)
        assertEquals(2, dataIn[13].toInt())
        assertArrayEquals(byteArrayOf(0x00, 0x02, 0x00, 0x00), dataIn.copyOfRange(8, 12))

        val noData = ScsiBotProtocol.buildCbw(Int.MIN_VALUE, 0, dataIn = false, cdb = ScsiCommands.testUnitReady())
        assertEquals(0, noData[12].toInt())
        assertEquals(6, noData[14].toInt())
        assertEquals(0x80.toByte(), noData[7])
    }

    @Test
    fun rejectsInvalidCdbLengthsAndLuns() {
        assertTrue(runCatching { ScsiBotProtocol.buildCbw(1, 0, false, 0, ByteArray(0)) }.isFailure)
        assertTrue(runCatching { ScsiBotProtocol.buildCbw(1, 0, false, 0, ByteArray(17)) }.isFailure)
        assertTrue(runCatching { ScsiBotProtocol.buildCbw(1, 0, false, 16, ByteArray(6)) }.isFailure)
        assertTrue(runCatching { ScsiBotProtocol.buildCbw(1, -1, false, 0, ByteArray(6)) }.isFailure)
    }

    @Test
    fun parsesCommandStatusWrapper() {
        val raw = byteArrayOf(
            0x55, 0x53, 0x42, 0x53, // "USBS"
            0x44, 0x33, 0x22, 0x11, // tag
            0x00, 0x02, 0x00, 0x00, // residue 512
            0x00,
        )
        val csw = ScsiBotProtocol.parseCsw(raw)
        assertEquals(ScsiBotProtocol.CSW_SIGNATURE, csw.signature)
        assertEquals(0x11223344, csw.tag)
        assertEquals(512, csw.residue)
        assertEquals(0, csw.status)
        assertTrue(csw.signatureValid)
        assertTrue(csw.passed)
    }

    @Test
    fun flagsBadSignatureAndFailedStatuses() {
        val raw = ByteArray(13) { 0xFF.toByte() }
        raw[12] = 0x02
        val csw = ScsiBotProtocol.parseCsw(raw)
        assertFalse(csw.signatureValid)
        assertFalse(csw.passed)
        assertEquals(2, csw.status)
        assertTrue(runCatching { ScsiBotProtocol.parseCsw(ByteArray(12)) }.isFailure)
    }
}
