package com.powerboot.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.powerboot.app.core.ImageAnalysis
import com.powerboot.app.core.ImageClassifier
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

data class BootImageFile(
    val name: String,
    val sizeBytes: Long,
    val analysis: ImageAnalysis,
)

/**
 * Reads boot-image metadata through Android's Storage Access Framework. Only the selected
 * document is read; no broad storage permission is requested.
 */
data class DocumentInfo(
    val name: String,
    val sizeBytes: Long,
)

class ImageRepository(private val context: Context) {
    private val resolver = context.contentResolver

    fun persistReadPermission(uri: Uri) {
        runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    @Throws(IOException::class)
    fun describeDocument(uri: Uri): DocumentInfo {
        val (name, size) = queryNameAndSize(uri)
        return DocumentInfo(name, size)
    }

    @Throws(IOException::class)
    fun load(uri: Uri): BootImageFile {
        val (name, size) = queryNameAndSize(uri)
        val analysis = ImageClassifier.analyze(name, size) { offset, length -> readAt(uri, offset, length) }
        return BootImageFile(name = name, sizeBytes = size, analysis = analysis)
    }

    @Throws(IOException::class)
    fun openSource(uri: Uri): InputStream =
        resolver.openInputStream(uri) ?: throw IOException("Couldn't open the selected image. The file may have moved.")

    /**
     * Streams the image through SHA-256. Blocking; call from a background dispatcher. Cancellation
     * is cooperative through [CancellationException] thrown by [onProgress] or returned by
     * [isCancelled].
     */
    @Throws(IOException::class)
    fun sha256(uri: Uri, expectedSize: Long, isCancelled: () -> Boolean, onProgress: (Long) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        var done = 0L
        openSource(uri).use { input ->
            while (true) {
                if (isCancelled()) throw CancellationException("Checksum cancelled")
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                digest.update(buffer, 0, read)
                done += read
                onProgress(if (expectedSize > 0L) done.coerceAtMost(expectedSize) else done)
            }
        }
        return digest.digest().toHex()
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size: Long? = null
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        } catch (_: RuntimeException) {
            // Some document providers don't implement query(); fall back to the URI and descriptor.
        }
        if (size == null || size < 0L) {
            size = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                    if (descriptor.length >= 0L) descriptor.length else null
                }
            }.getOrNull()
        }
        val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "boot-image"
        return (name?.takeIf { it.isNotBlank() } ?: fallbackName) to
            (size ?: throw IOException("The file provider didn't report a size. Copy the image to local storage and try again."))
    }

    /**
     * Positioned read built on a fresh InputStream per call. This works even for SAF providers
     * that don't expose a seekable file descriptor; only a few reads are needed for classification.
     */
    @Throws(IOException::class)
    private fun readAt(uri: Uri, offset: Long, length: Int): ByteArray {
        if (offset < 0L || length <= 0) return ByteArray(0)
        openSource(uri).use { input ->
            skipFully(input, offset)
            val buffer = ByteArray(length)
            var read = 0
            while (read < length) {
                val count = input.read(buffer, read, length - read)
                if (count < 0) break
                if (count > 0) read += count
            }
            return if (read == length) buffer else buffer.copyOf(read)
        }
    }

    @Throws(IOException::class)
    private fun skipFully(input: InputStream, bytes: Long) {
        var remaining = bytes
        val discard = ByteArray(64 * 1024)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
                continue
            }
            val read = input.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
            if (read < 0) return
            remaining -= read
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
