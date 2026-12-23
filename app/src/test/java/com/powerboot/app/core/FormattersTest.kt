package com.powerboot.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {
    @Test
    fun bytesUsesBinaryUnitsAndReadablePrecision() {
        assertEquals("0 B", Formatters.bytes(0))
        assertEquals("512 B", Formatters.bytes(512))
        assertEquals("1.00 KB", Formatters.bytes(1024))
        assertEquals("1.50 KB", Formatters.bytes(1536))
        assertEquals("10.0 MB", Formatters.bytes(10L * 1024 * 1024))
        assertEquals("100 MB", Formatters.bytes(100L * 1024 * 1024))
        assertEquals("5.00 GB", Formatters.bytes(5L * 1024 * 1024 * 1024))
        assertEquals("—", Formatters.bytes(-1))
    }

    @Test
    fun durationAndEtaAreCompact() {
        assertEquals("0s", Formatters.duration(-10))
        assertEquals("5s", Formatters.duration(5_999))
        assertEquals("1m 05s", Formatters.duration(65_000))
        assertEquals("1h 01m", Formatters.duration(3_665_000))
        assertEquals("Almost done", Formatters.eta(0))
        assertEquals("42s left", Formatters.eta(42))
        assertEquals("2m 00s left", Formatters.eta(120))
        assertEquals("Calculating…", Formatters.eta(null))
    }

    @Test
    fun speedAndPercentAreStable() {
        assertEquals("—", Formatters.speed(0))
        assertEquals("1.50 KB/s", Formatters.speed(1536))
        assertEquals("43%", Formatters.percent(0.426f))
        assertEquals("100%", Formatters.percent(4f))
        assertEquals("0%", Formatters.percent(-1f))
    }
}

