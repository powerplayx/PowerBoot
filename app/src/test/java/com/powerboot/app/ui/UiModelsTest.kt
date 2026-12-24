package com.powerboot.app.ui

import com.powerboot.app.core.FlashStage
import com.powerboot.app.core.ImageAnalysis
import com.powerboot.app.core.ImageFinding
import com.powerboot.app.core.ImageKind
import com.powerboot.app.core.FindingSeverity
import com.powerboot.app.core.VentoyPartitionStyle
import com.powerboot.app.core.VentoyCopyFit
import com.powerboot.app.data.PhoneUsbCapabilities
import com.powerboot.app.data.PhoneUsbSupport
import com.powerboot.app.data.DriveProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiModelsTest {
    private val probe = DriveProbe(
        scsiVendor = "SanDisk",
        scsiProduct = "Ultra USB",
        scsiRevision = "1.00",
        capacityBytes = 32L * 1024 * 1024 * 1024,
        blockSize = 512,
        removable = true,
        peripheralDeviceType = 0,
    )

    private fun drive(
        hasPermission: Boolean = true,
        probe: DriveProbe? = this.probe,
        isProbing: Boolean = false,
        probeError: String? = null,
    ) = DriveUi(
        deviceId = 7,
        deviceName = "/dev/bus/usb/001/002",
        displayName = "Ultra USB",
        vendorName = "SanDisk",
        productName = "Ultra USB",
        vendorId = 0x0781,
        productId = 0x5581,
        hasPermission = hasPermission,
        probe = probe,
        isProbing = isProbing,
        probeError = probeError,
    )

    private fun image(
        kind: ImageKind = ImageKind.HYBRID_ISO,
        rawWritable: Boolean = true,
        size: Long = 4L * 1024 * 1024 * 1024,
        blocker: String? = null,
    ) = BootImageUi(
        uriString = "content://example/ubuntu.iso",
        name = "ubuntu.iso",
        sizeBytes = size,
        analysis = ImageAnalysis(
            kind = kind,
            rawWritable = rawWritable,
            headline = "Hybrid ISO",
            summary = "Test image",
            findings = listOfNotNull(
                blocker?.let { ImageFinding(FindingSeverity.BLOCKER, it) },
            ),
        ),
    )

    private fun readyState() = PowerBootUiState(
        drives = listOf(drive()),
        selectedDriveId = 7,
        image = image(),
    )

    @Test
    fun readySetupHasNoBlockerAndCanStart() {
        val state = readyState()
        assertNull(setupBlocker(state))
        assertTrue(state.canStartFlash)
    }

    @Test
    fun missingUsbHostIsExplained() {
        val blocker = setupBlocker(readyState().copy(usbHostSupported = false))
        assertTrue(blocker!!.contains("USB host"))
    }

    @Test
    fun scanningBlocksUntilComplete() {
        assertEquals("Scanning for USB drives…", setupBlocker(readyState().copy(isRefreshingDrives = true)))
        assertFalse(readyState().copy(isRefreshingDrives = true).canStartFlash)
    }

    @Test
    fun driveSelectionAndInspectionStatesGiveActionableHints() {
        val noDrive = PowerBootUiState(drives = emptyList())
        assertTrue(setupBlocker(noDrive)!!.contains("Plug in"))

        val multiple = readyState().copy(drives = listOf(drive(), drive().copy(deviceId = 8)), selectedDriveId = null)
        assertEquals("Choose a target USB drive.", setupBlocker(multiple))

        val needsPermission = readyState().copy(drives = listOf(drive(hasPermission = false, probe = null)))
        assertEquals("Tap the drive to grant USB access.", setupBlocker(needsPermission))

        val probing = readyState().copy(drives = listOf(drive(probe = null, isProbing = true)))
        assertEquals("Inspecting the drive…", setupBlocker(probing))

        val failed = readyState().copy(drives = listOf(drive(probe = null, probeError = "No medium is present.")))
        assertEquals("No medium is present.", setupBlocker(failed))
    }

    @Test
    fun imageMustExistAndBeInspectedFirst() {
        assertEquals("Inspecting the selected image…", setupBlocker(readyState().copy(isLoadingImage = true)))
        assertEquals("Choose an ISO or IMG boot image.", setupBlocker(readyState().copy(image = null)))
    }

    @Test
    fun blockersFromImageClassificationDisableStart() {
        val pureIso = readyState().copy(
            image = image(kind = ImageKind.PURE_ISO, rawWritable = false, blocker = "No hybrid MBR was found."),
        )
        assertFalse(pureIso.canStartFlash)
        assertTrue(setupBlocker(pureIso)!!.contains("hybrid ISO"))

        val windows = readyState().copy(
            image = image(kind = ImageKind.WINDOWS_ISO, rawWritable = false, blocker = "Windows needs Rufus."),
        )
        assertTrue(setupBlocker(windows)!!.contains("Windows"))

        val compressed = readyState().copy(
            image = image(kind = ImageKind.COMPRESSED, rawWritable = false, blocker = "Extract it."),
        )
        assertTrue(setupBlocker(compressed)!!.contains("Extract"))
    }

    @Test
    fun imageLargerThanDriveIsBlocked() {
        val tooBig = readyState().copy(image = image(size = 64L * 1024 * 1024 * 1024))
        assertEquals("The image is larger than the selected drive.", setupBlocker(tooBig))
        assertFalse(tooBig.canStartFlash)
    }

    @Test
    fun runningOperationNeverAllowsStartingAgain() {
        val running = FlashOperationUi.Running(
            imageName = "ubuntu.iso",
            driveName = "Ultra USB",
            driveCapacityBytes = probe.capacityBytes,
            imageBytes = 1024,
            stage = FlashStage.WRITING,
            overallFraction = 0.1f,
            stageDoneBytes = 100,
            stageTotalBytes = 1024,
            speedBytesPerSecond = 0,
            etaSeconds = null,
            elapsedMillis = 0,
            isCancelling = false,
            verifyAfterWrite = true,
            clearTailSignatures = true,
        )
        assertFalse(readyState().copy(operation = running).canStartFlash)
    }

    @Test
    fun ventoyModeNeedsOnlyAReadyDriveAndValidLayout() {
        val state = PowerBootUiState(
            drives = listOf(drive()),
            selectedDriveId = 7,
            mode = FlashMode.VENTOY,
        )
        assertNull(setupBlocker(state))
        assertTrue(state.canStartFlash)

        // A raw-only image blocker must not affect Ventoy mode; the image is not used there.
        val withBlockedImage = state.copy(
            image = image(kind = ImageKind.PURE_ISO, rawWritable = false, blocker = "No hybrid MBR."),
        )
        assertNull(setupBlocker(withBlockedImage))

        // Drive/setup blockers still apply.
        assertEquals(
            "Plug in a USB drive with an OTG adapter to get started.",
            setupBlocker(state.copy(drives = emptyList(), selectedDriveId = null)),
        )
    }

    @Test
    fun ventoyModeExplainsUnsupportedDriveLayouts() {
        val base = PowerBootUiState(
            drives = listOf(drive()),
            selectedDriveId = 7,
            mode = FlashMode.VENTOY,
        )

        val fourK = base.copy(drives = listOf(drive(probe = probe.copy(blockSize = 4096))))
        assertTrue(setupBlocker(fourK)!!.contains("512-byte"))
        assertFalse(fourK.canStartFlash)

        val tooSmall = base.copy(drives = listOf(drive(probe = probe.copy(capacityBytes = 16L * 1024 * 1024))))
        assertTrue(setupBlocker(tooSmall)!!.contains("too small"))
        assertFalse(tooSmall.canStartFlash)

        val twoTbProbe = probe.copy(capacityBytes = (0x1_0000_0000L + 2048L) * 512L)
        val largeMbr = base.copy(
            drives = listOf(drive(probe = twoTbProbe)),
            ventoyStyle = VentoyPartitionStyle.MBR,
        )
        assertTrue(setupBlocker(largeMbr)!!.contains("GPT"))
        assertNull(setupBlocker(largeMbr.copy(ventoyStyle = VentoyPartitionStyle.GPT)))
        assertTrue(largeMbr.copy(ventoyStyle = VentoyPartitionStyle.GPT).canStartFlash)
    }

    @Test
    fun ventoyIsoQueueIsValidatedAgainstTheExfatPartition() {
        val base = PowerBootUiState(
            drives = listOf(drive()),
            selectedDriveId = 7,
            mode = FlashMode.VENTOY,
        )
        val oneIso = base.copy(
            ventoyIsos = listOf(VentoyIsoUi("content://docs/ubuntu.iso", "ubuntu.iso", 1_000_000L)),
        )
        assertNull(setupBlocker(oneIso))
        assertTrue(oneIso.canStartFlash)
        val planFit = ventoyCopyFit(oneIso) as VentoyCopyFit.Ready
        assertEquals(1, planFit.plan.files.size)
        assertEquals(1_000_000L, planFit.plan.isoBytesTotal)
        assertTrue(planFit.plan.freeBytesAfterCopy > 0L)

        // A raw-invalid image and an unfinished checksum do not block Ventoy copying.
        val withBlockedImage = oneIso.copy(
            image = image(kind = ImageKind.PURE_ISO, rawWritable = false, blocker = "No hybrid MBR."),
            checksum = ChecksumUi.None,
        )
        assertNull(setupBlocker(withBlockedImage))

        val smallDrive = base.copy(
            drives = listOf(drive(probe = probe.copy(capacityBytes = 64L * 1024 * 1024))),
            ventoyIsos = listOf(VentoyIsoUi("content://docs/huge.iso", "huge.iso", 40_000_000L)),
        )
        assertTrue(setupBlocker(smallDrive)!!.contains("free for files"))
        assertFalse(smallDrive.canStartFlash)
        val tooBigPlan = ventoyCopyFit(smallDrive)
        assertTrue(tooBigPlan is VentoyCopyFit.NotReady)

        val emptyIso = base.copy(
            ventoyIsos = listOf(VentoyIsoUi("content://docs/empty.iso", "empty.iso", 0L)),
        )
        assertTrue(setupBlocker(emptyIso)!!.contains("empty"))
        assertFalse(emptyIso.canStartFlash)
    }

    @Test
    fun directFromPhoneModesValidateFileAndPrerequisitesWithoutAUsbDrive() {
        val file = DirectBootFileUi("content://docs/ubuntu.iso", "ubuntu.iso", 1_000_000L)
        val capabilities = PhoneUsbCapabilities(
            gadgetPath = "/config/usb_gadget/g1",
            configPath = "/config/usb_gadget/g1/configs/c.1",
            udc = "a600000.dwc3",
            hasMassStorage = true,
            hasFunctionFs = true,
        )
        val base = PowerBootUiState(mode = FlashMode.PHONE_USB, directBootFile = file)
        assertTrue(setupBlocker(base)!!.contains("Check root"))
        assertFalse(base.canStartFlash)

        val ready = base.copy(phoneUsbCheck = PhoneUsbCheckUi.Done(PhoneUsbSupport.Supported(capabilities)))
        assertNull(setupBlocker(ready))
        assertTrue(ready.canStartFlash)

        val unsupported = base.copy(
            phoneUsbCheck = PhoneUsbCheckUi.Done(PhoneUsbSupport.Unsupported("Root access isn't available on this phone")),
        )
        assertEquals("Root access isn't available on this phone", setupBlocker(unsupported))
        assertFalse(unsupported.canStartFlash)

        assertTrue(setupBlocker(ready.copy(directBootFile = null))!!.contains("Choose an ISO or IMG"))
        assertTrue(
            setupBlocker(ready.copy(directBootFile = DirectBootFileUi("content://docs/a.zip", "a.zip", 100L)))!!
                .contains(".iso or .img"),
        )
        assertTrue(setupBlocker(ready.copy(isLoadingDirectBootFile = true))!!.contains("Reading"))
        assertTrue(setupBlocker(ready.copy(isStartingDirectBoot = true))!!.contains("Starting"))

        val network = PowerBootUiState(
            mode = FlashMode.NETWORK_BOOT,
            directBootFile = file,
            networkAddresses = listOf("192.168.1.50"),
        )
        assertNull(setupBlocker(network))
        assertTrue(network.canStartFlash)
        assertTrue(setupBlocker(network.copy(networkAddresses = emptyList()))!!.contains("Wi-Fi"))
        assertFalse(network.copy(networkAddresses = emptyList()).canStartFlash)

        // Active direct-boot operations are busy and keep the screen awake until stopped.
        val activePhone = ready.copy(operation = FlashOperationUi.ActivePhoneUsb("ubuntu.iso", 1_000_000L, true, "/config/usb_gadget/g1", "a600000.dwc3"))
        val activeNetwork = network.copy(operation = FlashOperationUi.ActiveNetworkBoot("ubuntu.iso", 1_000_000L, listOf("192.168.1.50"), 8080))
        assertTrue(activePhone.isRunning)
        assertTrue(activeNetwork.isRunning)
        assertFalse(activePhone.canStartFlash)
        assertFalse(activeNetwork.canStartFlash)
    }
}
