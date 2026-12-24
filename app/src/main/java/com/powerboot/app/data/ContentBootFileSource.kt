package com.powerboot.app.data

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.powerboot.app.core.HttpBootFileSource
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Serves a selected SAF document to [com.powerboot.app.core.NetworkBootServer].
 * A fresh seekable descriptor is opened for every range request. If a provider
 * cannot seek, we fall back to skipping bytes on a fresh stream.
 */
class ContentBootFileSource(
    private val resolver: ContentResolver,
    private val uri: Uri,
    override val name: String,
    override val sizeBytes: Long,
) : HttpBootFileSource {
    @Throws(IOException::class)
    override fun openStream(startOffset: Long): InputStream {
        require(startOffset >= 0L) { "Negative start offset" }
        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: throw IOException("Couldn't open the selected file. It may have moved.")
        val input = ParcelFileDescriptor.AutoCloseInputStream(descriptor)
        return try {
            input.channel.position(startOffset)
            input
        } catch (_: IOException) {
            runCatching { input.close() }
            openWithSkip(startOffset)
        } catch (_: UnsupportedOperationException) {
            runCatching { input.close() }
            openWithSkip(startOffset)
        }
    }

    private fun openWithSkip(startOffset: Long): InputStream {
        val input = resolver.openInputStream(uri)
            ?: throw IOException("Couldn't open the selected file. It may have moved.")
        try {
            var skipped = 0L
            val buffer = ByteArray(64 * 1024)
            while (skipped < startOffset) {
                val wanted = minOf(buffer.size.toLong(), startOffset - skipped).toInt()
                val read = input.read(buffer, 0, wanted)
                if (read < 0) break
                skipped += read
            }
            if (skipped < startOffset) throw IOException("The selected file ended before the requested range.")
            return input
        } catch (e: IOException) {
            runCatching { input.close() }
            throw e
        }
    }

    override fun close() = Unit
}

