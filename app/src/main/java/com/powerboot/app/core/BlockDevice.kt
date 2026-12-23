package com.powerboot.app.core

import java.io.Closeable
import java.io.IOException

/**
 * The small, blocking block-device surface the flashing engine needs. Implementations translate
 * aligned byte ranges to SCSI commands; tests use an in-memory implementation.
 */
interface BlockDevice : Closeable {
    val capacityBytes: Long
    val blockSize: Int

    /** Write [length] bytes to an aligned byte offset. The range must fit in the device. */
    fun write(byteOffset: Long, data: ByteArray, offset: Int = 0, length: Int = data.size)

    /** Read [length] bytes from an aligned byte offset into [data]. */
    fun read(byteOffset: Long, data: ByteArray, offset: Int = 0, length: Int = data.size)

    /** Flush the device's volatile write cache. */
    fun flush()

    /** Release the device. Safe to call more than once. */
    override fun close()
}

open class FlashException(message: String, cause: Throwable? = null) : IOException(message, cause)

class FlashCancelledException : FlashException("Flashing was stopped.")

class EmptyImageException : FlashException("The selected image is empty.")

class ImageTooLargeException(imageBytes: Long, capacityBytes: Long) : FlashException(
    "The image (${Formatters.bytes(imageBytes)}) is larger than the drive (${Formatters.bytes(capacityBytes)}).",
)

class VerificationException(val offset: Long) : FlashException(
    "Verification failed: the drive's contents did not match the image at byte $offset.",
)
