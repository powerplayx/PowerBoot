package com.powerboot.app.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** A random-access source for the ISO/IMG being served by [NetworkBootServer]. */
interface HttpBootFileSource : Closeable {
    val name: String
    val sizeBytes: Long

    /** Opens a fresh stream positioned at [startOffset]. The caller closes it. */
    fun openStream(startOffset: Long): InputStream
}

/**
 * Tiny HTTP/1.1 server used by the experimental Network boot mode.
 *
 * It serves the unmodified official iPXE UEFI binaries and an autoexec script,
 * generated boot script, and the selected ISO/IMG with HTTP Range support for
 * iPXE's SAN boot. It only listens while the user has started a session and
 * never fetches anything from the internet.
 */
class NetworkBootServer(
    private val file: HttpBootFileSource,
    private val assetLoader: (String) -> ByteArray?,
    private val preferredPort: Int = DEFAULT_PORT,
) : Closeable {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val clientPool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "PowerBoot-http-client").apply { isDaemon = true }
    }

    val port: Int
        get() = serverSocket?.localPort ?: -1

    @Synchronized
    @Throws(IOException::class)
    fun start(): Int {
        check(!running) { "The network boot server is already running." }
        val socket = bindSocket()
        serverSocket = socket
        running = true
        acceptThread = Thread({ acceptLoop(socket) }, "PowerBoot-http-accept").apply {
            isDaemon = true
            start()
        }
        return socket.localPort
    }

    @Throws(IOException::class)
    private fun bindSocket(): ServerSocket {
        val preferred = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(preferredPort), 16)
            }
        }.getOrNull()
        if (preferred != null) return preferred
        return ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(0), 16)
        }
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running) {
            val client = try {
                socket.accept()
            } catch (_: SocketException) {
                break
            } catch (_: IOException) {
                break
            }
            clients.add(client)
            runCatching {
                clientPool.execute {
                    try {
                        client.use { handleClient(it) }
                    } catch (_: IOException) {
                        // A client closing early is normal (for example, a Range probe).
                    } finally {
                        clients.remove(client)
                    }
                }
            }.onFailure {
                clients.remove(client)
                runCatching { client.close() }
            }
        }
    }

    @Synchronized
    fun stop() {
        if (!running && serverSocket == null) return
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        clientPool.shutdownNow()
        runCatching { clientPool.awaitTermination(500, java.util.concurrent.TimeUnit.MILLISECONDS) }
        runCatching { file.close() }
    }

    override fun close() = stop()

    private fun handleClient(socket: Socket) {
        socket.soTimeout = 30_000
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) {
            sendStatus(output, "400 Bad Request", "text/plain; charset=utf-8", "Bad request".toByteArray())
            return
        }
        val method = parts[0].uppercase(Locale.ROOT)
        if (method != "GET" && method != "HEAD") {
            sendStatus(output, "405 Method Not Allowed", "text/plain; charset=utf-8", "Method not allowed".toByteArray())
            return
        }
        val target = parts[1].substringBefore('?')
        val headers = HashMap<String, String>()
        var headerCount = 0
        while (headerCount++ < 80) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] = line.substring(colon + 1).trim()
        }
        val baseUrl = baseUrlFromHost(headers["host"]) ?: "http://127.0.0.1:$port"
        val rangeHeader = headers["range"]

        when {
            target == "/" -> {
                val body = statusPage(baseUrl).toByteArray(Charsets.UTF_8)
                sendStatus(output, "200 OK", "text/html; charset=utf-8", body, method == "HEAD")
            }

            target == "/boot.ipxe" -> {
                val body = buildBootScript(baseUrl).toByteArray(Charsets.US_ASCII)
                sendStatus(output, "200 OK", "text/plain; charset=us-ascii", body, method == "HEAD")
            }

            target in AUTOEXEC_ROUTES -> {
                val body = buildAutoexecScript(baseUrl).toByteArray(Charsets.US_ASCII)
                sendStatus(output, "200 OK", "text/plain; charset=us-ascii", body, method == "HEAD")
            }

            target in ASSET_ROUTES -> {
                val bytes = assetLoader(ASSET_ROUTES.getValue(target))
                if (bytes == null) {
                    sendStatus(output, "404 Not Found", "text/plain; charset=utf-8", "Boot file missing".toByteArray(), method == "HEAD")
                } else {
                    sendBytes(output, method, bytes, "application/octet-stream", rangeHeader)
                }
            }

            target == "/image" -> serveBootFile(output, method, rangeHeader)

            else -> sendStatus(output, "404 Not Found", "text/plain; charset=utf-8", "Not found".toByteArray(), method == "HEAD")
        }
        output.flush()
    }

    private fun sendStatus(
        output: OutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        headOnly: Boolean = false,
    ) {
        val header = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        output.write(header)
        if (!headOnly) output.write(body)
        output.flush()
    }

    private fun sendBytes(
        output: OutputStream,
        method: String,
        bytes: ByteArray,
        contentType: String,
        rangeHeader: String?,
    ) {
        val size = bytes.size.toLong()
        val range = parseRange(rangeHeader, size)
        if (range is RangeResult.Unsatisfiable) {
            val header = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$size\r\nContent-Length: 0\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n"
            output.write(header.toByteArray(Charsets.US_ASCII))
            return
        }
        val start: Long
        val end: Long
        val status: String
        if (range is RangeResult.Partial) {
            start = range.start
            end = range.end
            status = "206 Partial Content"
        } else {
            start = 0L
            end = (size - 1L).coerceAtLeast(0L)
            status = "200 OK"
        }
        val length = if (size == 0L) 0L else end - start + 1L
        val header = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(length).append("\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (range is RangeResult.Partial) append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(size).append("\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        output.write(header)
        if (method == "GET" && length > 0L) output.write(bytes, start.toInt(), length.toInt())
    }

    @Throws(IOException::class)
    private fun serveBootFile(output: OutputStream, method: String, rangeHeader: String?) {
        val size = file.sizeBytes
        if (size <= 0L) {
            sendStatus(output, "404 Not Found", "text/plain; charset=utf-8", "The image is empty.".toByteArray(), method == "HEAD")
            return
        }
        val range = parseRange(rangeHeader, size)
        if (range is RangeResult.Unsatisfiable) {
            val header = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$size\r\nContent-Length: 0\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n"
            output.write(header.toByteArray(Charsets.US_ASCII))
            return
        }
        val start: Long
        val end: Long
        val status: String
        if (range is RangeResult.Partial) {
            start = range.start
            end = range.end
            status = "206 Partial Content"
        } else {
            start = 0L
            end = size - 1L
            status = "200 OK"
        }
        val length = end - start + 1L
        val header = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: application/octet-stream\r\n")
            append("Content-Length: ").append(length).append("\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (range is RangeResult.Partial) append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(size).append("\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        output.write(header)
        if (method == "HEAD") return
        file.openStream(start).use { stream ->
            val buffer = ByteArray(256 * 1024)
            var remaining = length
            while (remaining > 0L) {
                val wanted = minOf(remaining, buffer.size.toLong()).toInt()
                val read = stream.read(buffer, 0, wanted)
                if (read < 0) break
                if (read == 0) continue
                output.write(buffer, 0, read)
                remaining -= read
            }
        }
    }

    /** The generated iPXE script that iPXE fetches automatically alongside its binary. */
    fun buildAutoexecScript(baseUrl: String): String = buildString {
        appendLine("#!ipxe")
        appendLine("echo PowerBoot network boot")
        appendLine("dhcp || goto failed")
        appendLine("chain $baseUrl/boot.ipxe || goto failed")
        appendLine(":failed")
        appendLine("echo PowerBoot: could not reach the phone boot server.")
        appendLine("echo Keep PowerBoot open and the PC on the same Wi-Fi or hotspot.")
        appendLine("sleep 20")
        appendLine("exit")
    }

    /** The generated iPXE script that tries to SAN-boot the selected ISO/IMG over HTTP. */
    fun buildBootScript(baseUrl: String): String = buildString {
        appendLine("#!ipxe")
        appendLine("echo PowerBoot network boot")
        appendLine("echo Trying the selected ISO or IMG through iPXE SAN boot...")
        appendLine("sanboot $baseUrl/image || goto failed")
        appendLine(":failed")
        appendLine("echo PowerBoot: iPXE could not boot this image through SAN boot.")
        appendLine("echo This mode is experimental. It works best with a UEFI-bootable IMG or hybrid ISO.")
        appendLine("sleep 30")
        appendLine("exit")
    }

    private fun statusPage(baseUrl: String): String {
        val safeName = escapeHtml(file.name)
        return buildString {
            appendLine("<!doctype html><html><head><meta charset=\"utf-8\">")
            appendLine("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            appendLine("<title>PowerBoot network boot</title></head><body>")
            appendLine("<h1>PowerBoot network boot is running</h1>")
            appendLine("<p>Serving: <strong>$safeName</strong> (${file.sizeBytes} bytes)</p>")
            appendLine("<p>Use one of these URLs in your UEFI HTTP Boot / Network Boot menu:</p><ul>")
            for ((label, path) in BOOT_ENTRYPOINTS) appendLine("<li>$label: <code>$baseUrl$path</code></li>")
            appendLine("</ul><p>Keep PowerBoot open. Stop the server in the app when finished.</p>")
            appendLine("</body></html>")
        }
    }

    private fun escapeHtml(value: String): String = buildString(value.length) {
        for (character in value) {
            when (character) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(character)
            }
        }
    }

    private fun baseUrlFromHost(host: String?): String? {
        val value = host?.trim()?.takeIf { it.isNotEmpty() && it.length <= 96 } ?: return null
        if (!HOST_PATTERN.matches(value)) return null
        return "http://$value"
    }

    private fun readLine(input: InputStream): String? {
        val bytes = java.io.ByteArrayOutputStream(128)
        var any = false
        while (bytes.size() < 16_384) {
            val value = input.read()
            if (value < 0) return if (any) bytes.toString(Charsets.US_ASCII.name()) else null
            any = true
            if (value == '\n'.code) {
                val text = bytes.toString(Charsets.US_ASCII.name())
                return text.trimEnd('\r')
            }
            bytes.write(value)
        }
        return bytes.toString(Charsets.US_ASCII.name()).trimEnd('\r')
    }

    private sealed interface RangeResult {
        data object Absent : RangeResult
        data object Unsatisfiable : RangeResult
        data class Partial(val start: Long, val end: Long) : RangeResult
    }

    private fun parseRange(header: String?, size: Long): RangeResult {
        if (header == null) return RangeResult.Absent
        val value = header.trim()
        if (!value.startsWith("bytes=", ignoreCase = true)) return RangeResult.Absent
        val spec = value.substringAfter('=').trim()
        if (spec.isEmpty() || spec.contains(',')) return RangeResult.Unsatisfiable
        val dash = spec.indexOf('-')
        if (dash < 0) return RangeResult.Unsatisfiable
        val left = spec.substring(0, dash).trim()
        val right = spec.substring(dash + 1).trim()
        if (size <= 0L) return RangeResult.Unsatisfiable
        if (left.isEmpty()) {
            val suffix = right.toLongOrNull() ?: return RangeResult.Unsatisfiable
            if (suffix <= 0L) return RangeResult.Unsatisfiable
            val start = (size - suffix).coerceAtLeast(0L)
            return RangeResult.Partial(start, size - 1L)
        }
        val start = left.toLongOrNull() ?: return RangeResult.Unsatisfiable
        if (start < 0L || start >= size) return RangeResult.Unsatisfiable
        val end = if (right.isEmpty()) size - 1L else {
            val parsed = right.toLongOrNull() ?: return RangeResult.Unsatisfiable
            if (parsed < start) return RangeResult.Unsatisfiable
            parsed.coerceAtMost(size - 1L)
        }
        return RangeResult.Partial(start, end)
    }

    companion object {
        const val DEFAULT_PORT = 8080

        /** Relative to the HTTP root. The boot binary's directory must contain autoexec.ipxe. */
        val ASSET_ROUTES: Map<String, String> = linkedMapOf(
            "/x86_64/ipxe.efi" to "x86_64/ipxe.efi",
            "/x86_64-sb/ipxe.efi" to "x86_64-sb/ipxe.efi",
            "/x86_64-sb/shimx64.efi" to "x86_64-sb/shimx64.efi",
            "/arm64/ipxe.efi" to "arm64/ipxe.efi",
            "/arm64-sb/ipxe.efi" to "arm64-sb/ipxe.efi",
            "/arm64-sb/shimaa64.efi" to "arm64-sb/shimaa64.efi",
        )

        val AUTOEXEC_ROUTES: Set<String> = setOf(
            "/x86_64/autoexec.ipxe",
            "/x86_64-sb/autoexec.ipxe",
            "/arm64/autoexec.ipxe",
            "/arm64-sb/autoexec.ipxe",
        )

        /** Label and path shown in the active screen and the status page. */
        val BOOT_ENTRYPOINTS: List<Pair<String, String>> = listOf(
            "UEFI x86-64 · Secure Boot ON" to "/x86_64-sb/shimx64.efi",
            "UEFI x86-64 · Secure Boot OFF" to "/x86_64/ipxe.efi",
            "UEFI ARM64 · Secure Boot ON" to "/arm64-sb/shimaa64.efi",
            "UEFI ARM64 · Secure Boot OFF" to "/arm64/ipxe.efi",
        )

        private val HOST_PATTERN = Regex("^[A-Za-z0-9.\\-:\\[\\]]+$")
    }
}
