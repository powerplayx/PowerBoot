package com.powerboot.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PhoneUsbGadgetManagerTest {
    private val caps = PhoneUsbCapabilities(
        gadgetPath = "/config/usb_gadget/g1",
        configPath = "/config/usb_gadget/g1/configs/c.1",
        udc = "a600000.dwc3",
        hasMassStorage = true,
        hasFunctionFs = true,
    )

    @Test
    fun parsesRootDiagnosticOutput() {
        val output = """
            some unrelated line
            UID=0
            GADGET=/config/usb_gadget/g1
            UDC=a600000.dwc3
            WRITABLE=1
            CONFIG=c.1
            MASS_STORAGE=1
            FUNCTIONFS=1
            DONE=1
        """.trimIndent()
        val values = PhoneUsbGadgetManager.parseKeyValues(output)
        assertEquals("0", values["UID"])
        assertEquals("/config/usb_gadget/g1", values["GADGET"])
        assertEquals("a600000.dwc3", values["UDC"])
        assertEquals("1", values["MASS_STORAGE"])
        assertEquals("1", values["FUNCTIONFS"])
        assertEquals("1", values["DONE"])
        assertEquals(null, values["bad key"])
        assertEquals("NO_PATH", PhoneUsbGadgetManager.parseStartError("UID=0\nERR=NO_PATH"))
    }

    @Test
    fun detectionScriptLooksForRootGadgetMassStorageAndFunctionFs() {
        val script = PhoneUsbGadgetManager.detectScriptForTests()
        assertTrue(script.contains("echo UID=\$(id -u"))
        assertTrue(script.contains("/config/usb_gadget/*"))
        assertTrue(script.contains("/sys/class/udc/*"))
        assertTrue(script.contains("mass_storage.pbprobe"))
        assertTrue(script.contains("ffs.pbprobe"))
        assertTrue(script.contains("echo DONE=1"))
        assertFalse(script.contains("__DOLLAR__"))
        assertFalse(script.contains("@GADGET@"))
    }

    @Test
    fun startScriptUsesConfigFsMassStorageAndRestoresOnFailure() {
        val script = PhoneUsbGadgetManager.buildStartScript(caps, cdrom = true, pid = 1234, fd = 56)
        assertTrue(script.contains("G='/config/usb_gadget/g1'"))
        assertTrue(script.contains("CFG='/config/usb_gadget/g1/configs/c.1'"))
        assertTrue(script.contains("UDC='a600000.dwc3'"))
        assertTrue(script.contains("CDROM=1"))
        assertTrue(script.contains("PID=1234"))
        assertTrue(script.contains("FD=56"))
        assertTrue(script.contains("/proc/\$PID/fd/\$FD"))
        assertTrue(script.contains("mkdir \"\$MS\""))
        assertTrue(script.contains("lun.0/cdrom"))
        assertTrue(script.contains("lun.0/ro"))
        assertTrue(script.contains("lun.0/file"))
        assertTrue(script.contains("ln -s \"\$MS\" \"\$CFG/mass_storage.pb0\""))
        assertTrue(script.contains("fail BIND 28"))
        assertTrue(script.contains("setprop sys.usb.config none"))
        assertTrue(script.contains("setprop sys.usb.config \"\$ORIG\""))
        assertFalse(script.contains("__DOLLAR__"))
        assertFalse(script.contains("@PID@"))
        assertFalse(script.contains("@FD@"))
        val imgScript = PhoneUsbGadgetManager.buildStartScript(caps, cdrom = false, pid = 2, fd = 3)
        assertTrue(imgScript.contains("CDROM=0"))
    }

    @Test
    fun stopScriptReleasesFunctionAndRequestsOriginalUsbConfig() {
        val script = PhoneUsbGadgetManager.buildStopScript(caps)
        assertTrue(script.contains("echo \"\" > \"\$G/UDC\""))
        assertTrue(script.contains("rm -f \"\$CFG/mass_storage.pb0\""))
        assertTrue(script.contains("rmdir \"\$MS\""))
        assertTrue(script.contains("setprop sys.usb.config \"\$ORIG\""))
        assertTrue(script.contains("echo OK=1"))
        assertFalse(script.contains("__DOLLAR__"))
        assertFalse(script.contains("@GADGET@"))
    }

    @Test
    fun shellQuotingHandlesSingleQuotesInGadgetPath() {
        val script = PhoneUsbGadgetManager.buildStartScript(
            caps.copy(gadgetPath = "/config/pb'g1", configPath = "/config/pb'g1/configs/c.1"),
            cdrom = true,
            pid = 1,
            fd = 2,
        )
        assertTrue(script.contains("G='/config/pb'\\''g1'"))
        assertFalse(script.contains("G='/config/pb'g1'"))
    }

    @Test
    fun generatedShellScriptsPassBashSyntaxCheckWhenAvailable() {
        val bash = listOf(
            File("C:/Program Files/Git/bin/bash.exe"),
            File("/bin/bash"),
            File("/usr/bin/bash"),
        ).firstOrNull { it.canExecute() } ?: return
        val scripts = mapOf(
            "detect" to PhoneUsbGadgetManager.detectScriptForTests(),
            "start-cdrom" to PhoneUsbGadgetManager.buildStartScript(caps, cdrom = true, pid = 1234, fd = 56),
            "start-disk" to PhoneUsbGadgetManager.buildStartScript(caps, cdrom = false, pid = 1234, fd = 56),
            "stop" to PhoneUsbGadgetManager.buildStopScript(caps),
        )
        for ((name, script) in scripts) {
            val temp = Files.createTempFile("powerboot-$name-", ".sh").toFile()
            try {
                temp.writeText(script)
                val process = ProcessBuilder(bash.absolutePath, "-n", temp.absolutePath.replace('\\', '/'))
                    .redirectErrorStream(true)
                    .start()
                val output = process.inputStream.bufferedReader().use { it.readText() }
                val exit = process.waitFor()
                assertEquals("$name script failed bash -n: $output", 0, exit)
            } finally {
                temp.delete()
            }
        }
    }
}
