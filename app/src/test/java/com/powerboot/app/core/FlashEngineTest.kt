package com.powerboot.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

class FlashEngineTest {
    private open class MemoryBlockDevice(
        override val capacityBytes: Long,
        override val blockSize: Int,
        fill: Byte = 0x5A,
    ) : BlockDevice {
        val data = ByteArray(capacityBytes.toInt()) { fill }
        var writes = 0
        var reads = 0
        var flushes = 0
        var closed = false

        override fun write(byteOffset: Long, data: ByteArray, offset: Int, length: Int) {
            checkAligned(byteOffset, length)
            System.arraycopy(data, offset, this.data, byteOffset.toInt(), length)
            writes++
        }

        override fun read(byteOffset: Long, data: ByteArray, offset: Int, length: Int) {
            checkAligned(byteOffset, length)
            System.arraycopy(this.data, byteOffset.toInt(), data, offset, length)
            reads++
        }

        override fun flush() {
            flushes++
        }

        override fun close() {
            closed = true
        }

        private fun checkAligned(byteOffset: Long, length: Int) {
            require(byteOffset >= 0 && length > 0) { "Invalid range: $byteOffset + $length" }
            require(byteOffset % blockSize == 0L) { "Unaligned offset: $byteOffset" }
            require(length % blockSize == 0) { "Unaligned length: $length" }
            require(byteOffset + length <= capacityBytes) { "Out of bounds: $byteOffset + $length" }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun writesPadsVerifiesAndClearsOnlyTheTail() {
        val blockSize = 512
        val image = ByteArray(1000) { (it % 251).toByte() }
        val device = MemoryBlockDevice(capacityBytes = 2L * 1024 * 1024, blockSize = blockSize)
        var reported: FlashProgress? = null

        val result = FlashEngine().flash(
            device = device,
            imageSize = image.size.toLong(),
            openSource = { ByteArrayInputStream(image) },
            options = FlashOptions(
                verifyAfterWrite = true,
                clearTailBootSignatures = true,
                tailClearBytes = 4096,
                chunkBytes = 1024,
            ),
            onProgress = { reported = it },
        )

        assertEquals(1000L, result.bytesWritten)
        assertEquals(sha256(image), result.sha256)
        assertTrue(result.verified)
        assertEquals(4096L, result.tailClearedBytes)
        assertArrayEquals(image, device.data.copyOfRange(0, image.size))
        assertTrue(device.data.copyOfRange(image.size, 1024).all { it == 0.toByte() })
        // The body between the padded image and the zeroed tail must stay untouched.
        assertEquals(0x5A.toByte(), device.data[1024])
        assertTrue(device.data.copyOfRange(device.data.size - 4096, device.data.size).all { it == 0.toByte() })
        assertEquals(0x5A.toByte(), device.data[device.data.size - 4097])
        assertTrue(device.reads > 0)
        assertTrue(device.flushes >= 2)
        assertFalse(device.closed)
        assertEquals(1f, reported!!.overallFraction)
        assertEquals(FlashStage.FINALIZING, reported!!.stage)
    }

    @Test
    fun noVerifySkipsAllReadback() {
        val image = ByteArray(4096) { 7 }
        val device = MemoryBlockDevice(1024 * 1024, 512)

        val result = FlashEngine().flash(
            device = device,
            imageSize = image.size.toLong(),
            openSource = { ByteArrayInputStream(image) },
            options = FlashOptions(verifyAfterWrite = false, clearTailBootSignatures = false),
        )

        assertFalse(result.verified)
        assertEquals(0, device.reads)
        assertEquals(1, device.writes) // default 256 KiB chunk holds the whole 4 KiB image
        assertEquals(0L, result.tailClearedBytes)
        assertEquals(1, device.flushes)
        assertArrayEquals(image, device.data.copyOfRange(0, image.size))
    }

    @Test
    fun respectsLogicalBlockSizeOtherThan512() {
        val blockSize = 4096
        val image = ByteArray(9000) { (it % 127).toByte() }
        val device = MemoryBlockDevice(capacityBytes = 1024 * 1024, blockSize = blockSize, fill = 0)
        val progress = mutableListOf<FlashProgress>()

        val result = FlashEngine().flash(
            device = device,
            imageSize = image.size.toLong(),
            openSource = { ByteArrayInputStream(image) },
            options = FlashOptions(verifyAfterWrite = true, clearTailBootSignatures = true, tailClearBytes = 65536),
            onProgress = { progress += it },
        )

        assertEquals(65536L, result.tailClearedBytes)
        assertTrue(result.verified)
        assertArrayEquals(image, device.data.copyOfRange(0, image.size))
        assertTrue(progress.zipWithNext().all { (a, b) -> b.overallFraction >= a.overallFraction })
        assertEquals(
            listOf(FlashStage.WRITING, FlashStage.CLEARING_TAIL, FlashStage.VERIFYING, FlashStage.FINALIZING),
            progress.map { it.stage }.distinct(),
        )
    }

    @Test
    fun rejectsEmptyAndOversizedImagesBeforeWriting() {
        val device = MemoryBlockDevice(1024 * 1024, 512)
        try {
            FlashEngine().flash(device, 0, { ByteArrayInputStream(ByteArray(0)) })
            fail("Expected EmptyImageException")
        } catch (expected: EmptyImageException) {
            assertEquals(0, device.writes)
        }
        try {
            FlashEngine().flash(device, device.capacityBytes + 1, { ByteArrayInputStream(ByteArray(1)) })
            fail("Expected ImageTooLargeException")
        } catch (expected: ImageTooLargeException) {
            assertEquals(0, device.writes)
        }
    }

    @Test
    fun detectsMismatchedReadbackAtTheRightOffset() {
        val image = ByteArray(4096) { 3 }
        val device = object : MemoryBlockDevice(1024 * 1024, 512) {
            override fun write(byteOffset: Long, data: ByteArray, offset: Int, length: Int) {
                super.write(byteOffset, data, offset, length)
                if (byteOffset <= 100 && 100 < byteOffset + length) {
                    this.data[100] = (this.data[100] + 1).toByte()
                }
            }
        }

        try {
            FlashEngine().flash(
                device = device,
                imageSize = image.size.toLong(),
                openSource = { ByteArrayInputStream(image) },
                options = FlashOptions(verifyAfterWrite = true, clearTailBootSignatures = false),
            )
            fail("Expected VerificationException")
        } catch (expected: VerificationException) {
            assertEquals(100L, expected.offset)
            assertTrue(expected.message!!.contains("did not match"))
        }
    }

    @Test
    fun cancellationFlushesAndDoesNotVerify() {
        val device = MemoryBlockDevice(1024 * 1024, 512)
        val result = runCatching {
            FlashEngine().flash(
                device = device,
                imageSize = 4096,
                openSource = { ByteArrayInputStream(ByteArray(4096)) },
                isCancelled = { true },
            )
        }.exceptionOrNull()

        assertTrue(result is FlashCancelledException)
        assertEquals(0, device.writes)
        assertEquals(1, device.flushes)
        assertEquals(0, device.reads)
    }

    @Test
    fun shortSourceFailsInsteadOfPaddingMissingBytes() {
        val device = MemoryBlockDevice(1024 * 1024, 512)
        val result = runCatching {
            FlashEngine().flash(
                device = device,
                imageSize = 4096,
                openSource = { ByteArrayInputStream(ByteArray(100)) },
                options = FlashOptions(clearTailBootSignatures = false, verifyAfterWrite = false),
            )
        }.exceptionOrNull()

        assertTrue(result is FlashException)
        assertTrue(result!!.message!!.contains("ended early"))
        assertEquals(0, device.writes)
    }

    @Test
    fun reportsSpeedFromTheInjectedClock() {
        val ticks = AtomicLong(0L)
        val clock = { ticks.addAndGet(10_000_000L) }
        val device = MemoryBlockDevice(1024 * 1024, 512)
        val progress = mutableListOf<FlashProgress>()

        val result = FlashEngine(nanoClock = clock).flash(
            device = device,
            imageSize = 64 * 1024,
            openSource = { ByteArrayInputStream(ByteArray(64 * 1024)) },
            options = FlashOptions(verifyAfterWrite = false, clearTailBootSignatures = false, chunkBytes = 16 * 1024),
            onProgress = { progress += it },
        )

        assertTrue(progress.isNotEmpty())
        assertTrue(progress.last().speedBytesPerSecond > 0)
        assertTrue(result.durationMillis >= 0)
        assertEquals(FlashStage.FINALIZING, progress.last().stage)
        assertEquals(1L, progress.last().stageDoneBytes)
    }
}
