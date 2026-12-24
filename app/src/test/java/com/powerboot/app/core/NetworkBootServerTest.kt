package com.powerboot.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

class NetworkBootServerTest {
    private class TempFileSource(private val file: File, override val name: String = file.name) : HttpBootFileSource {
        override val sizeBytes: Long = file.length()
        override fun openStream(startOffset: Long): InputStream =
            FileInputStream(file).also { it.channel.position(startOffset) }

        override fun close() = Unit
    }

    private fun pattern(size: Int): ByteArray = ByteArray(size) { index -> ((index * 37 + 11) % 251).toByte() }

    @Test
    fun servesIpxeAssetsScriptsAndSelectedFileWithRanges() {
        val image = pattern(300_000)
        val file = Files.createTempFile("powerboot-network-", ".iso").toFile()
        try {
            file.writeBytes(image)
            val assets = mapOf(
                "x86_64/ipxe.efi" to byteArrayOf(0x4D, 0x5A, 0x01),
                "x86_64-sb/ipxe.efi" to byteArrayOf(0x4D, 0x5A, 0x02),
                "x86_64-sb/shimx64.efi" to byteArrayOf(0x4D, 0x5A, 0x03),
                "arm64/ipxe.efi" to byteArrayOf(0x4D, 0x5A, 0x04),
                "arm64-sb/ipxe.efi" to byteArrayOf(0x4D, 0x5A, 0x05),
                "arm64-sb/shimaa64.efi" to byteArrayOf(0x4D, 0x5A, 0x06),
            )
            val server = NetworkBootServer(
                file = TempFileSource(file, "ubuntu test.iso"),
                assetLoader = { path -> assets[path] },
                preferredPort = 0,
            )
            val port = server.start()
            try {
                val base = "http://127.0.0.1:$port"

                val asset = get("$base/x86_64/ipxe.efi")
                assertEquals(200, asset.code)
                assertArrayEquals(assets.getValue("x86_64/ipxe.efi"), asset.body)
                assertEquals("application/octet-stream", asset.contentType)

                val sbAsset = get("$base/x86_64-sb/shimx64.efi")
                assertEquals(200, sbAsset.code)
                assertArrayEquals(assets.getValue("x86_64-sb/shimx64.efi"), sbAsset.body)

                val armAsset = get("$base/arm64-sb/shimaa64.efi")
                assertEquals(200, armAsset.code)
                assertArrayEquals(assets.getValue("arm64-sb/shimaa64.efi"), armAsset.body)

                val autoexec = get("$base/x86_64/autoexec.ipxe")
                assertEquals(200, autoexec.code)
                val autoexecText = autoexec.body.toString(Charsets.US_ASCII)
                assertTrue(autoexecText.startsWith("#!ipxe"))
                assertTrue(autoexecText.contains("dhcp || goto failed"))
                assertTrue(autoexecText.contains("chain $base/boot.ipxe || goto failed"))

                val sbAutoexec = get("$base/x86_64-sb/autoexec.ipxe")
                assertEquals(200, sbAutoexec.code)
                assertTrue(sbAutoexec.body.toString(Charsets.US_ASCII).contains("chain $base/boot.ipxe"))

                val boot = get("$base/boot.ipxe")
                assertEquals(200, boot.code)
                val bootText = boot.body.toString(Charsets.US_ASCII)
                assertTrue(bootText.contains("sanboot $base/image || goto failed"))
                assertTrue(bootText.contains("experimental"))

                val full = get("$base/image")
                assertEquals(200, full.code)
                assertEquals(image.size.toLong(), full.contentLength)
                assertEquals("bytes", full.headers.getValue("accept-ranges"))
                assertArrayEquals(image, full.body)

                val partial = get("$base/image", mapOf("Range" to "bytes=100-199"))
                assertEquals(206, partial.code)
                assertEquals("bytes 100-199/${image.size}", partial.headers.getValue("content-range"))
                assertEquals(100L, partial.contentLength)
                assertArrayEquals(image.copyOfRange(100, 200), partial.body)

                val openEnded = get("$base/image", mapOf("Range" to "bytes=299900-"))
                assertEquals(206, openEnded.code)
                assertEquals(100, openEnded.body.size)
                assertArrayEquals(image.copyOfRange(299_900, 300_000), openEnded.body)

                val suffix = get("$base/image", mapOf("Range" to "bytes=-100"))
                assertEquals(206, suffix.code)
                assertEquals("bytes ${image.size - 100}-${image.size - 1}/${image.size}", suffix.headers.getValue("content-range"))
                assertArrayEquals(image.copyOfRange(image.size - 100, image.size), suffix.body)

                val endClamp = get("$base/image", mapOf("Range" to "bytes=299900-999999"))
                assertEquals(206, endClamp.code)
                assertEquals(100, endClamp.body.size)

                val invalid = rawRequest(port, "GET /image HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nRange: bytes=99999999-\r\n\r\n")
                assertTrue(invalid.startsWith("HTTP/1.1 416"))
                assertTrue(invalid.contains("Content-Range: bytes */${image.size}"))

                val head = head("$base/image")
                assertEquals(200, head.code)
                assertEquals(image.size.toLong(), head.contentLength)
                assertEquals(0, head.body.size)

                val headWithRange = rawRequest(port, "HEAD /image HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nRange: bytes=0-9\r\n\r\n")
                assertTrue(headWithRange.startsWith("HTTP/1.1 206"))
                assertTrue(headWithRange.contains("Content-Length: 10"))
                assertTrue(headWithRange.endsWith("\r\n\r\n"))

                val html = get("$base/")
                assertEquals(200, html.code)
                val htmlText = html.body.toString(Charsets.UTF_8)
                assertTrue(htmlText.contains("ubuntu test.iso"))
                assertTrue(htmlText.contains("$base/x86_64/ipxe.efi"))
                assertFalse(htmlText.contains("127.0.0.1:0"))

                val missing = get("$base/nope")
                assertEquals(404, missing.code)
                val post = rawRequest(port, "POST / HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nContent-Length: 0\r\n\r\n")
                assertTrue("response=[$post]", post.startsWith("HTTP/1.1 405"))
            } finally {
                server.stop()
                val closed = runCatching { URL("http://127.0.0.1:$port/image").openConnection() }
                    .mapCatching { it as HttpURLConnection }.getOrNull()
                if (closed != null) {
                    closed.connectTimeout = 500
                    closed.readTimeout = 500
                    assertTrue(runCatching { closed.responseCode }.isFailure)
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun buildScriptsUseProvidedBaseUrlAndEscapeStatusPageHtml() {
        val file = Files.createTempFile("powerboot-network-", ".img").toFile()
        try {
            file.writeBytes(ByteArray(10) { 7 })
            val server = NetworkBootServer(
                file = TempFileSource(file, "<script>alert(1)</script>.img"),
                assetLoader = { null },
                preferredPort = 0,
            )
            val port = server.start()
            try {
                assertTrue(server.buildAutoexecScript("http://192.168.1.5:8080").contains("http://192.168.1.5:8080/boot.ipxe"))
                assertTrue(server.buildBootScript("http://192.168.1.5:8080").contains("sanboot http://192.168.1.5:8080/image"))
                val html = get("http://127.0.0.1:$port/").body.toString(Charsets.UTF_8)
                assertFalse(html.contains("<script>alert(1)</script>"))
                assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;.img"))
                val badHost = rawRequest(port, "GET /boot.ipxe HTTP/1.1\r\nHost: bad host/evil\r\n\r\n")
                assertTrue(badHost.startsWith("HTTP/1.1 200"))
                assertTrue(badHost.contains("sanboot http://127.0.0.1:$port/image"))
            } finally {
                server.stop()
            }
        } finally {
            file.delete()
        }
    }

    private data class Response(val code: Int, val body: ByteArray, val contentType: String?, val contentLength: Long, val headers: Map<String, String>)

    private fun get(url: String, extraHeaders: Map<String, String> = emptyMap()): Response {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 3000
        connection.readTimeout = 5000
        extraHeaders.forEach { (key, value) -> connection.setRequestProperty(key, value) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use { it.readBytes() } ?: ByteArray(0)
        val headers = connection.headerFields.entries
            .filter { it.key != null && it.key != "null" }
            .associate { it.key.lowercase() to it.value.joinToString(", ") }
        return Response(code, body, connection.contentType, connection.contentLengthLong, headers)
    }

    private fun head(url: String): Response {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "HEAD"
        connection.connectTimeout = 3000
        connection.readTimeout = 5000
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use { it.readBytes() } ?: ByteArray(0)
        val headers = connection.headerFields.entries
            .filter { it.key != null && it.key != "null" }
            .associate { it.key.lowercase() to it.value.joinToString(", ") }
        return Response(code, body, connection.contentType, connection.contentLengthLong, headers)
    }

    private fun rawRequest(port: Int, request: String): String {
        java.net.Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5000
            val output = socket.getOutputStream()
            output.write(request.toByteArray(Charsets.US_ASCII))
            output.flush()
            return socket.getInputStream().bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
        }
    }
}
