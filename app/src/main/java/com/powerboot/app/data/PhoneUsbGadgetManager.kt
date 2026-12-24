package com.powerboot.app.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.IOException
import java.util.concurrent.TimeUnit

data class PhoneUsbCapabilities(
    val gadgetPath: String,
    val configPath: String,
    val udc: String,
    val hasMassStorage: Boolean,
    val hasFunctionFs: Boolean,
)

sealed interface PhoneUsbSupport {
    data class Supported(val capabilities: PhoneUsbCapabilities) : PhoneUsbSupport
    data class Unsupported(val reason: String, val detail: String? = null) : PhoneUsbSupport
}

sealed interface PhoneUsbStartResult {
    data class Started(val fileName: String, val cdrom: Boolean, val gadgetPath: String, val udc: String) : PhoneUsbStartResult
    data class Failed(val message: String, val detail: String? = null) : PhoneUsbStartResult
}

sealed interface PhoneUsbStopResult {
    data object Stopped : PhoneUsbStopResult
    data class Failed(val message: String, val detail: String? = null) : PhoneUsbStopResult
}

/**
 * Experimental root-only USB gadget manager.
 *
 * It attaches a ConfigFS mass-storage LUN to Android's existing gadget. Root is
 * obtained through the device's `su` implementation; PowerBoot never attempts to
 * root the device itself. This path cannot be exercised on stock, unrooted Android.
 */
class PhoneUsbGadgetManager(private val context: Context) {
    private var lastCapabilities: PhoneUsbCapabilities? = null
    private var activeCapabilities: PhoneUsbCapabilities? = null
    private var heldFile: ParcelFileDescriptor? = null

    fun checkSupport(): PhoneUsbSupport {
        val result = runRoot(DETECT_SCRIPT, timeoutSeconds = 20)
        if (result.error != null) {
            return PhoneUsbSupport.Unsupported(
                "Root access isn't available on this phone",
                "PowerBoot couldn't run 'su'. This is normal on stock Android. The Phone USB drive mode needs root (for example Magisk or KernelSU) and a kernel with USB gadget mass storage; PowerBoot doesn't root the phone.",
            )
        }
        if (result.exitCode != 0) {
            return PhoneUsbSupport.Unsupported(
                "Root access was denied",
                result.output.trim().takeLast(500).ifBlank { "The root manager didn't grant access." },
            )
        }
        val values = parseKeyValues(result.output)
        if (values["UID"] != "0" || values["DONE"] != "1") {
            return PhoneUsbSupport.Unsupported(
                "Couldn't verify root access",
                result.output.trim().takeLast(500).ifBlank { "The root shell didn't return the expected result." },
            )
        }
        val gadgetPath = values["GADGET"].orEmpty()
        val configName = values["CONFIG"].orEmpty()
        val udc = values["UDC"].orEmpty()
        if (gadgetPath.isBlank()) {
            return PhoneUsbSupport.Unsupported(
                "No Android USB gadget was found",
                "PowerBoot looked for /config/usb_gadget and /sys/kernel/config/usb_gadget but found no gadget to attach to.",
            )
        }
        if (values["WRITABLE"] != "1") {
            return PhoneUsbSupport.Unsupported(
                "The USB gadget isn't writable",
                "Root is present, but SELinux or the kernel won't let PowerBoot change the USB gadget at $gadgetPath.",
            )
        }
        val hasMassStorage = values["MASS_STORAGE"] == "1"
        val hasFunctionFs = values["FUNCTIONFS"] == "1"
        if (!hasMassStorage) {
            return PhoneUsbSupport.Unsupported(
                "This kernel doesn't provide USB ConfigFS mass storage",
                if (hasFunctionFs) {
                    "FunctionFS was detected, but PowerBoot's current Phone USB mode needs CONFIG_USB_CONFIGFS_MASS_STORAGE. A FunctionFS backend isn't implemented yet."
                } else {
                    "The kernel needs CONFIG_USB_CONFIGFS_MASS_STORAGE to expose an ISO/IMG as a USB drive."
                },
            )
        }
        if (configName.isBlank()) {
            return PhoneUsbSupport.Unsupported(
                "No USB gadget configuration was found",
                "The gadget at $gadgetPath has no configs directory entry to attach a mass-storage function to.",
            )
        }
        if (udc.isBlank()) {
            return PhoneUsbSupport.Unsupported(
                "No USB device controller was found",
                "The kernel didn't list a UDC under /sys/class/udc.",
            )
        }
        val capabilities = PhoneUsbCapabilities(
            gadgetPath = gadgetPath,
            configPath = "$gadgetPath/configs/$configName",
            udc = udc,
            hasMassStorage = true,
            hasFunctionFs = hasFunctionFs,
        )
        lastCapabilities = capabilities
        return PhoneUsbSupport.Supported(capabilities)
    }

    /**
     * Opens the SAF document, keeps its descriptor alive, resolves its local path
     * with root, attaches a read-only mass-storage LUN (CD-ROM for ISO, disk for IMG)
     * to Android's gadget and binds it. Call [stop] to restore normal USB functions.
     */
    fun start(uri: Uri, name: String, cdrom: Boolean): PhoneUsbStartResult {
        val capabilities = lastCapabilities
            ?: return PhoneUsbStartResult.Failed("Run the root and USB support check before starting.")
        if (activeCapabilities != null) {
            return PhoneUsbStartResult.Failed("Phone USB drive is already active. Stop it before starting again.")
        }
        val descriptor = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (e: Exception) {
            return PhoneUsbStartResult.Failed("Couldn't open $name", e.message)
        } ?: return PhoneUsbStartResult.Failed(
            "Couldn't open $name",
            "The document provider didn't return a file descriptor.",
        )
        val script = buildStartScript(
            capabilities = capabilities,
            cdrom = cdrom,
            pid = Process.myPid(),
            fd = descriptor.fd,
        )
        val result = runRoot(script, timeoutSeconds = 30)
        if (result.error != null) {
            runCatching { descriptor.close() }
            return PhoneUsbStartResult.Failed("Root command failed", result.error)
        }
        if (result.exitCode != 0 || !result.output.contains("OK=1")) {
            runCatching { descriptor.close() }
            runCatching { runRoot(buildStopScript(capabilities), timeoutSeconds = 20) }
            val error = parseKeyValues(result.output)["ERR"]
            return PhoneUsbStartResult.Failed(startErrorMessage(error), result.output.trim().takeLast(500))
        }
        heldFile?.let { runCatching { it.close() } }
        heldFile = descriptor
        activeCapabilities = capabilities
        return PhoneUsbStartResult.Started(name, cdrom, capabilities.gadgetPath, capabilities.udc)
    }

    fun stop(): PhoneUsbStopResult {
        val capabilities = activeCapabilities
        if (capabilities != null) {
            val result = runRoot(buildStopScript(capabilities), timeoutSeconds = 25)
            heldFile?.let { runCatching { it.close() } }
            heldFile = null
            activeCapabilities = null
            if (result.error != null || result.exitCode != 0 || !result.output.contains("OK=1")) {
                return PhoneUsbStopResult.Failed(
                    "Couldn't stop the virtual USB drive cleanly",
                    result.error ?: result.output.trim().takeLast(500).ifBlank { "No detail from the root shell." },
                )
            }
            return PhoneUsbStopResult.Stopped
        }
        return PhoneUsbStopResult.Stopped
    }

    private data class RootResult(val exitCode: Int?, val output: String, val error: String?)

    private fun runRoot(script: String, timeoutSeconds: Long): RootResult {
        val process = try {
            ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
        } catch (e: IOException) {
            return RootResult(null, "", e.message ?: "su isn't available")
        } catch (e: SecurityException) {
            return RootResult(null, "", e.message ?: "Root execution was blocked")
        }
        val output = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        synchronized(output) { output.appendLine(line) }
                    }
                }
            } catch (_: IOException) {
                // Process ended; output is whatever was captured.
            }
        }.apply {
            isDaemon = true
            start()
        }
        val finished = try {
            process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!finished) {
            runCatching { process.destroyForcibly() }
            reader.join(500)
            return RootResult(null, synchronized(output) { output.toString() }, "The root command timed out after ${timeoutSeconds}s.")
        }
        reader.join(1000)
        return RootResult(process.exitValue(), synchronized(output) { output.toString() }, null)
    }

    companion object {
        /** For tests: parse one `KEY=value` per line from a root diagnostic script. */
        fun parseKeyValues(output: String): Map<String, String> {
            val values = LinkedHashMap<String, String>()
            for (line in output.lineSequence()) {
                val equals = line.indexOf('=')
                if (equals <= 0) continue
                val key = line.substring(0, equals)
                if (key.all { it.isLetterOrDigit() || it == '_' }) values[key] = line.substring(equals + 1)
            }
            return values
        }

        /** The quoted value [value] is emitted by the persistent service; safe to embed in a shell command. */
        fun parseStartError(output: String): String? = parseKeyValues(output)["ERR"]

        private fun startErrorMessage(code: String?): String = when (code) {
            "ROOT_DENIED", "ROOT" -> "Root access was denied."
            "NO_PATH" -> "The root shell couldn't resolve this document to a local file path. Move the ISO/IMG to the phone's Download folder and select it again."
            "STALE_FUNCTION" -> "An old PowerBoot USB function is still attached. Reboot the tablet, then try again."
            "FUNCTION" -> "The kernel wouldn't let PowerBoot create a mass-storage function."
            "CONFIGURE", "STATE", "LINK", "UNBIND", "BIND" -> "The USB gadget couldn't be configured. See the detail below; reboot restores normal USB if needed."
            "IMAGE" -> "The kernel refused to open the selected ISO/IMG for the virtual drive."
            else -> "The root command failed."
        }

        private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

        private fun template(text: String): String = text.trimIndent().replace("__DOLLAR__", "$")

        private val DETECT_SCRIPT = template(
            """
            echo UID=__DOLLAR__(id -u 2>/dev/null || echo 99)
            G=""
            for d in /config/usb_gadget/* /sys/kernel/config/usb_gadget/*; do
              if [ -d "__DOLLAR__d" ]; then G="__DOLLAR__d"; break; fi
            done
            echo "GADGET=__DOLLAR__G"
            if [ -d /sys/class/udc ]; then
              for u in /sys/class/udc/*; do
                if [ -e "__DOLLAR__u" ]; then echo "UDC=__DOLLAR__(basename "__DOLLAR__u")"; break; fi
              done
            fi
            if [ -n "__DOLLAR__G" ]; then
              if [ -w "__DOLLAR__G" ]; then echo WRITABLE=1; else echo WRITABLE=0; fi
              for c in "__DOLLAR__G"/configs/*; do
                if [ -d "__DOLLAR__c" ]; then echo "CONFIG=__DOLLAR__(basename "__DOLLAR__c")"; break; fi
              done
              if mkdir "__DOLLAR__G/functions/mass_storage.pbprobe" 2>/dev/null; then
                rmdir "__DOLLAR__G/functions/mass_storage.pbprobe" 2>/dev/null
                echo MASS_STORAGE=1
              else
                echo MASS_STORAGE=0
              fi
              if mkdir "__DOLLAR__G/functions/ffs.pbprobe" 2>/dev/null; then
                rmdir "__DOLLAR__G/functions/ffs.pbprobe" 2>/dev/null
                echo FUNCTIONFS=1
              else
                echo FUNCTIONFS=0
              fi
            fi
            echo DONE=1
            """,
        )

        private val START_TEMPLATE = """
            set -u
            G=@GADGET@
            CFG=@CONFIG@
            UDC=@UDC@
            CDROM=@CDROM@
            PID=@PID@
            FD=@FD@
            MS="__DOLLAR__G/functions/mass_storage.pb0"
            STATE=/data/local/tmp/powerboot-phone-usb.state
            ORIGFILE=/data/local/tmp/powerboot-phone-usb.orig
            ORIG=__DOLLAR__(getprop sys.usb.config 2>/dev/null || echo "")
            cleanup() {
              echo "" > "__DOLLAR__G/UDC" 2>/dev/null || true
              rm -f "__DOLLAR__CFG/mass_storage.pb0" 2>/dev/null || true
              if [ -d "__DOLLAR__MS" ]; then printf '' > "__DOLLAR__MS/lun.0/file" 2>/dev/null || true; rmdir "__DOLLAR__MS" 2>/dev/null || true; fi
              rm -f "__DOLLAR__STATE" "__DOLLAR__ORIGFILE" 2>/dev/null || true
              if [ -n "__DOLLAR__ORIG" ]; then
                setprop sys.usb.config none 2>/dev/null || true
                sleep 1
                setprop sys.usb.config "__DOLLAR__ORIG" 2>/dev/null || true
              fi
            }
            fail() { cleanup; echo "ERR=__DOLLAR__1"; exit "__DOLLAR__2"; }
            [ "__DOLLAR__(id -u 2>/dev/null)" = "0" ] || { echo ERR=ROOT_DENIED; exit 20; }
            IMG=__DOLLAR__(readlink -f "/proc/__DOLLAR__PID/fd/__DOLLAR__FD" 2>/dev/null)
            case "__DOLLAR__IMG" in
              /*) ;;
              *) echo ERR=NO_PATH; exit 21 ;;
            esac
            [ -f "__DOLLAR__IMG" ] || { echo ERR=NO_PATH; exit 21; }
            if [ -e "__DOLLAR__MS" ]; then
              echo "" > "__DOLLAR__G/UDC" 2>/dev/null || true
              for c in "__DOLLAR__G"/configs/*; do [ -L "__DOLLAR__c/mass_storage.pb0" ] && rm -f "__DOLLAR__c/mass_storage.pb0"; done
              printf '' > "__DOLLAR__MS/lun.0/file" 2>/dev/null || true
              rmdir "__DOLLAR__MS" 2>/dev/null || fail STALE_FUNCTION 22
            fi
            mkdir "__DOLLAR__MS" 2>/dev/null || fail FUNCTION 22
            echo "__DOLLAR__CDROM" > "__DOLLAR__MS/lun.0/cdrom" 2>/dev/null || fail CONFIGURE 23
            echo 1 > "__DOLLAR__MS/lun.0/ro" 2>/dev/null || fail CONFIGURE 23
            echo 1 > "__DOLLAR__MS/lun.0/removable" 2>/dev/null || true
            echo 0 > "__DOLLAR__MS/lun.0/nofua" 2>/dev/null || true
            printf '%s' "__DOLLAR__IMG" > "__DOLLAR__MS/lun.0/file" 2>/dev/null || fail IMAGE 24
            printf '%s\n%s\n%s\n%s\n' "__DOLLAR__G" "__DOLLAR__CFG" "__DOLLAR__MS" "__DOLLAR__UDC" > "__DOLLAR__STATE" 2>/dev/null || fail STATE 25
            printf '%s' "__DOLLAR__ORIG" > "__DOLLAR__ORIGFILE" 2>/dev/null || fail STATE 25
            printf '' > "__DOLLAR__G/UDC" 2>/dev/null || fail UNBIND 26
            ln -s "__DOLLAR__MS" "__DOLLAR__CFG/mass_storage.pb0" 2>/dev/null || fail LINK 27
            echo "__DOLLAR__UDC" > "__DOLLAR__G/UDC" 2>/dev/null || fail BIND 28
            echo OK=1
        """.trimIndent()

        internal fun buildStartScript(
            capabilities: PhoneUsbCapabilities,
            cdrom: Boolean,
            pid: Int,
            fd: Int,
        ): String = template(
            START_TEMPLATE
                .replace("@GADGET@", shellQuote(capabilities.gadgetPath))
                .replace("@CONFIG@", shellQuote(capabilities.configPath))
                .replace("@UDC@", shellQuote(capabilities.udc))
                .replace("@CDROM@", if (cdrom) "1" else "0")
                .replace("@PID@", pid.toString())
                .replace("@FD@", fd.toString()),
        )

        internal fun buildStopScript(capabilities: PhoneUsbCapabilities): String = template(
            """
            G=@GADGET@
            CFG=@CONFIG@
            UDC=@UDC@
            MS="__DOLLAR__G/functions/mass_storage.pb0"
            STATE=/data/local/tmp/powerboot-phone-usb.state
            ORIGFILE=/data/local/tmp/powerboot-phone-usb.orig
            ORIG=""
            [ -f "__DOLLAR__ORIGFILE" ] && ORIG=__DOLLAR__(cat "__DOLLAR__ORIGFILE" 2>/dev/null)
            [ "__DOLLAR__(id -u 2>/dev/null)" = "0" ] || { echo ERR=ROOT_DENIED; exit 20; }
            echo "" > "__DOLLAR__G/UDC" 2>/dev/null || true
            rm -f "__DOLLAR__CFG/mass_storage.pb0" 2>/dev/null || true
            if [ -d "__DOLLAR__MS" ]; then printf '' > "__DOLLAR__MS/lun.0/file" 2>/dev/null || true; rmdir "__DOLLAR__MS" 2>/dev/null || true; fi
            rm -f "__DOLLAR__STATE" "__DOLLAR__ORIGFILE" 2>/dev/null || true
            if [ -n "__DOLLAR__ORIG" ]; then
              setprop sys.usb.config none 2>/dev/null || true
              sleep 1
              setprop sys.usb.config "__DOLLAR__ORIG" 2>/dev/null || true
            fi
            echo OK=1
            """,
        ).replace("@GADGET@", shellQuote(capabilities.gadgetPath))
            .replace("@CONFIG@", shellQuote(capabilities.configPath))
            .replace("@UDC@", shellQuote(capabilities.udc))

        internal fun detectScriptForTests(): String = DETECT_SCRIPT
    }
}
