package com.powerboot.app.core

import java.io.InputStream
import java.security.MessageDigest

enum class FlashStage(val title: String) {
    PREPARING("Preparing drive"),
    WRITING("Writing image"),
    CLEARING_TAIL("Clearing tail signatures"),
    VERIFYING("Verifying readback"),
    FINALIZING("Syncing drive"),
}

data class FlashProgress(
    val stage: FlashStage,
    val stageDoneBytes: Long,
    val stageTotalBytes: Long,
    val overallDoneBytes: Long,
    val overallTotalBytes: Long,
    val speedBytesPerSecond: Long,
) {
    val overallFraction: Float
        get() = if (overallTotalBytes <= 0L) 0f else
            (overallDoneBytes.toDouble() / overallTotalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
}

data class FlashOptions(
    val verifyAfterWrite: Boolean = true,
    val clearTailBootSignatures: Boolean = true,
    val tailClearBytes: Long = 1024L * 1024L,
    val chunkBytes: Int = 256 * 1024,
)

data class FlashResult(
    val imageBytes: Long,
    val bytesWritten: Long,
    val sha256: String,
    val verified: Boolean,
    val tailClearedBytes: Long,
    val durationMillis: Long,
    val averageBytesPerSecond: Long,
)

/**
 * Streams a raw image to a [BlockDevice], optionally clears tail signatures, then either reads
 * every byte back and compares it or stops after syncing.
 *
 * This class is deliberately synchronous and free of Android dependencies: the view model runs it
 * on Dispatchers.IO and unit tests run it against an in-memory device.
 */
class FlashEngine(
    private val nanoClock: () -> Long = System::nanoTime,
    private val progressIntervalNanos: Long = 100_000_000L,
) {
    fun flash(
        device: BlockDevice,
        imageSize: Long,
        openSource: () -> InputStream,
        options: FlashOptions = FlashOptions(),
        isCancelled: () -> Boolean = { false },
        onProgress: (FlashProgress) -> Unit = {},
    ): FlashResult {
        val blockSize = device.blockSize
        require(blockSize > 0) { "Block size must be positive" }
        require(device.capacityBytes > 0L) { "Device capacity must be positive" }
        if (imageSize <= 0L) throw EmptyImageException()
        if (imageSize > device.capacityBytes) {
            throw ImageTooLargeException(imageSize, device.capacityBytes)
        }

        val chunkSize = alignedChunkSize(options.chunkBytes, blockSize)
        val paddedImageBytes = roundUp(imageSize, blockSize.toLong())
        val availableTail = (device.capacityBytes - paddedImageBytes).coerceAtLeast(0L)
        val tailClearBytes = if (options.clearTailBootSignatures) {
            minOf(options.tailClearBytes.coerceAtLeast(0L), availableTail) / blockSize * blockSize
        } else {
            0L
        }
        val verifyBytes = if (options.verifyAfterWrite) imageSize else 0L
        val totalWork = imageSize + tailClearBytes + verifyBytes

        val startedAt = nanoClock()
        var lastReportAt = startedAt - progressIntervalNanos

        fun report(stage: FlashStage, stageDone: Long, stageTotal: Long, overallDone: Long, force: Boolean = false) {
            val now = nanoClock()
            if (!force && now - lastReportAt < progressIntervalNanos) return
            lastReportAt = now
            val elapsedNanos = (now - startedAt).coerceAtLeast(1L)
            val speed = (overallDone.toDouble() / (elapsedNanos / 1_000_000_000.0)).toLong()
            onProgress(
                FlashProgress(
                    stage = stage,
                    stageDoneBytes = stageDone.coerceIn(0L, stageTotal),
                    stageTotalBytes = stageTotal,
                    overallDoneBytes = overallDone.coerceIn(0L, totalWork),
                    overallTotalBytes = totalWork,
                    speedBytesPerSecond = speed,
                ),
            )
        }

        val digest = MessageDigest.getInstance("SHA-256")
        var writeOffset = 0L
        var imageDone = 0L
        var overallDone = 0L

        try {
            report(FlashStage.WRITING, 0L, imageSize, 0L, force = true)
            val source = try {
                openSource()
            } catch (e: Exception) {
                throw FlashException("Could not open the image for reading.", e)
            }
            source.use { input ->
                val buffer = ByteArray(chunkSize)
                while (imageDone < imageSize) {
                    ensureNotCancelled(isCancelled)
                    val wanted = minOf(chunkSize.toLong(), imageSize - imageDone).toInt()
                    readFully(input, buffer, wanted, "The image ended early at ${Formatters.bytes(imageDone)}.")
                    digest.update(buffer, 0, wanted)

                    val padded = roundUp(wanted.toLong(), blockSize.toLong()).toInt()
                    if (padded > wanted) buffer.fill(0, wanted, padded)
                    device.write(writeOffset, buffer, 0, padded)

                    writeOffset += padded
                    imageDone += wanted
                    overallDone += wanted
                    report(FlashStage.WRITING, imageDone, imageSize, overallDone)
                }
                if (input.read() != -1) {
                    throw FlashException(
                        "The image contains more data than its reported size. Select it again or copy it to local storage.",
                    )
                }
            }
            report(FlashStage.WRITING, imageSize, imageSize, overallDone, force = true)

            if (tailClearBytes > 0L) {
                report(FlashStage.CLEARING_TAIL, 0L, tailClearBytes, overallDone, force = true)
                val zeros = ByteArray(minOf(chunkSize.toLong(), tailClearBytes).toInt())
                var cleared = 0L
                var tailOffset = device.capacityBytes - tailClearBytes
                while (cleared < tailClearBytes) {
                    ensureNotCancelled(isCancelled)
                    val length = minOf(zeros.size.toLong(), tailClearBytes - cleared).toInt()
                    device.write(tailOffset, zeros, 0, length)
                    tailOffset += length
                    cleared += length
                    overallDone += length
                    report(FlashStage.CLEARING_TAIL, cleared, tailClearBytes, overallDone)
                }
                report(FlashStage.CLEARING_TAIL, tailClearBytes, tailClearBytes, overallDone, force = true)
            }

            val sha256 = digest.digest().toHex()

            if (options.verifyAfterWrite) {
                // Make the writes visible to READ(10/16) before comparing bytes.
                device.flush()
                report(FlashStage.VERIFYING, 0L, verifyBytes, overallDone, force = true)
                val verifyInput = try {
                    openSource()
                } catch (e: Exception) {
                    throw FlashException("Could not reopen the image for verification.", e)
                }
                verifyInput.use { input ->
                    val expected = ByteArray(chunkSize)
                    val actual = ByteArray(chunkSize)
                    val verifyDigest = MessageDigest.getInstance("SHA-256")
                    var verified = 0L
                    var readOffset = 0L
                    while (verified < imageSize) {
                        ensureNotCancelled(isCancelled)
                        val wanted = minOf(chunkSize.toLong(), imageSize - verified).toInt()
                        readFully(input, expected, wanted, "The image ended early while verifying.")
                        val padded = roundUp(wanted.toLong(), blockSize.toLong()).toInt()
                        device.read(readOffset, actual, 0, padded)
                        for (i in 0 until wanted) {
                            if (expected[i] != actual[i]) {
                                throw VerificationException(verified + i)
                            }
                        }
                        verifyDigest.update(expected, 0, wanted)
                        verified += wanted
                        readOffset += padded
                        overallDone += wanted
                        report(FlashStage.VERIFYING, verified, verifyBytes, overallDone)
                    }
                    if (verifyDigest.digest().toHex() != sha256) {
                        throw VerificationException(0L)
                    }
                }
                report(FlashStage.VERIFYING, verifyBytes, verifyBytes, overallDone, force = true)
            }

            report(FlashStage.FINALIZING, 0L, 1L, overallDone, force = true)
            ensureNotCancelled(isCancelled)
            device.flush()
            report(FlashStage.FINALIZING, 1L, 1L, overallDone, force = true)

            val durationMillis = ((nanoClock() - startedAt).coerceAtLeast(0L)) / 1_000_000L
            val averageSpeed = if (durationMillis > 0L) {
                (totalWork * 1000L) / durationMillis
            } else {
                0L
            }
            return FlashResult(
                imageBytes = imageSize,
                bytesWritten = imageSize,
                sha256 = sha256,
                verified = options.verifyAfterWrite,
                tailClearedBytes = tailClearBytes,
                durationMillis = durationMillis,
                averageBytesPerSecond = averageSpeed,
            )
        } catch (e: FlashCancelledException) {
            runCatching { device.flush() }
            throw e
        }
    }

    private fun ensureNotCancelled(isCancelled: () -> Boolean) {
        if (isCancelled()) throw FlashCancelledException()
    }

    private fun readFully(input: InputStream, buffer: ByteArray, wanted: Int, earlyMessage: String) {
        var read = 0
        while (read < wanted) {
            val count = input.read(buffer, read, wanted - read)
            if (count < 0) throw FlashException(earlyMessage)
            if (count > 0) read += count
        }
    }

    private fun alignedChunkSize(requested: Int, blockSize: Int): Int {
        val blocks = (requested.coerceAtLeast(1) / blockSize).coerceAtLeast(1)
        return blocks * blockSize
    }

    private fun roundUp(value: Long, unit: Long): Long = ((value + unit - 1L) / unit) * unit

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
