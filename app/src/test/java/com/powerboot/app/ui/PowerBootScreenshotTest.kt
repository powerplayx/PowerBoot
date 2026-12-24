package com.powerboot.app.ui

import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.powerboot.app.PowerBootApp
import com.powerboot.app.core.FindingSeverity
import com.powerboot.app.core.CopiedIsoInfo
import com.powerboot.app.core.FlashStage
import com.powerboot.app.core.ImageAnalysis
import com.powerboot.app.core.ImageFinding
import com.powerboot.app.core.ImageKind
import com.powerboot.app.core.VentoyInstaller
import com.powerboot.app.core.VentoyPartitionStyle
import com.powerboot.app.core.VentoyStage
import com.powerboot.app.data.DriveProbe
import com.powerboot.app.data.PhoneUsbCapabilities
import com.powerboot.app.data.PhoneUsbSupport
import com.powerboot.app.ui.components.AmbientBackground
import com.powerboot.app.ui.screens.AboutScreen
import com.powerboot.app.ui.screens.CreateScreen
import com.powerboot.app.ui.screens.FlashProgressScreen
import com.powerboot.app.ui.screens.FlashResultScreen
import com.powerboot.app.ui.screens.VentoyProgressScreen
import com.powerboot.app.ui.screens.VentoyResultScreen
import com.powerboot.app.ui.screens.PhoneUsbActiveScreen
import com.powerboot.app.ui.screens.NetworkBootActiveScreen
import com.powerboot.app.ui.theme.PowerBootTheme
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SAMPLE_SHA256 = "9f2c4d1e6a7b8c9d0e1f2a3b4c5d6e7f8091a2b3c4d5e6f708192a3b4c5d6e7f"

private val sampleProbe = DriveProbe(
    scsiVendor = "SanDisk",
    scsiProduct = "Ultra USB 3.2",
    scsiRevision = "1.00",
    capacityBytes = 64L * 1024 * 1024 * 1024,
    blockSize = 512,
    removable = true,
    peripheralDeviceType = 0,
)

private val sampleDrive = DriveUi(
    deviceId = 7,
    deviceName = "/dev/bus/usb/001/004",
    displayName = "SanDisk Ultra USB 3.2",
    vendorName = "SanDisk",
    productName = "Ultra USB 3.2",
    vendorId = 0x0781,
    productId = 0x5581,
    hasPermission = true,
    probe = sampleProbe,
)

private val sampleImage = BootImageUi(
    uriString = "content://com.android.providers.downloads.documents/document/42",
    name = "ubuntu-24.04.2-desktop-amd64.iso",
    sizeBytes = 5_640_000_000L,
    analysis = ImageAnalysis(
        kind = ImageKind.HYBRID_ISO,
        rawWritable = true,
        headline = "Hybrid ISO · raw-writable",
        summary = "An ISO 9660 image with a hybrid MBR, designed to be written byte-for-byte to a drive.",
        findings = emptyList(),
        volumeLabel = "Ubuntu 24.04.2 LTS amd64",
        hasMbr = true,
        hasGpt = false,
        hasIso9660 = true,
        hasElTorito = true,
        containsWindowsInstall = false,
        details = listOf(
            "ISO 9660" to "Yes · Ubuntu 24.04.2 LTS amd64",
            "El Torito boot record" to "Present",
            "Partition table" to "MBR",
        ),
    ),
)

private fun readyState() = PowerBootUiState(
    drives = listOf(sampleDrive),
    selectedDriveId = sampleDrive.deviceId,
    image = sampleImage,
    verifyAfterWrite = true,
    clearTailSignatures = true,
)

private val sampleRunning = FlashOperationUi.Running(
    imageName = sampleImage.name,
    driveName = sampleDrive.displayName,
    driveCapacityBytes = sampleProbe.capacityBytes,
    imageBytes = sampleImage.sizeBytes,
    stage = FlashStage.WRITING,
    overallFraction = 0.43f,
    stageDoneBytes = 2_425_200_000L,
    stageTotalBytes = sampleImage.sizeBytes,
    speedBytesPerSecond = 18_400_000L,
    etaSeconds = 175L,
    elapsedMillis = 129_000L,
    isCancelling = false,
    verifyAfterWrite = true,
    clearTailSignatures = true,
)

private val sampleSucceeded = FlashOperationUi.Succeeded(
    imageName = sampleImage.name,
    driveName = sampleDrive.displayName,
    driveCapacityBytes = sampleProbe.capacityBytes,
    imageBytes = sampleImage.sizeBytes,
    imageSha256 = SAMPLE_SHA256,
    readbackSha256 = SAMPLE_SHA256,
    verified = true,
    durationMillis = 311_000L,
    averageBytesPerSecond = 18_100_000L,
    tailClearedBytes = 1_048_576L,
)

private val sampleVentoyLayout = VentoyInstaller.computeLayout(
    sampleProbe.capacityBytes / VentoyInstaller.SECTOR_SIZE,
    VentoyPartitionStyle.MBR,
)

private val sampleIsoFiles = listOf(
    VentoyIsoUi(
        uriString = "content://com.android.providers.downloads.documents/document/51",
        name = "ubuntu-24.04.2-desktop-amd64.iso",
        sizeBytes = 5_640_000_000L,
    ),
    VentoyIsoUi(
        uriString = "content://com.android.providers.downloads.documents/document/52",
        name = "Win11_24H2_English_x64.iso",
        sizeBytes = 5_660_000_000L,
    ),
)

private val sampleVentoyRunning = FlashOperationUi.RunningVentoy(
    driveName = sampleDrive.displayName,
    driveCapacityBytes = sampleProbe.capacityBytes,
    partitionStyle = VentoyPartitionStyle.MBR,
    stage = VentoyStage.COPYING_ISOS,
    overallFraction = 0.78f,
    stageDoneBytes = 7_232_000_000L,
    stageTotalBytes = 11_300_000_000L,
    speedBytesPerSecond = 18_400_000L,
    etaSeconds = 221L,
    elapsedMillis = 393_000L,
    isCancelling = false,
    dataPartitionBytes = sampleVentoyLayout.part1SectorCount * VentoyInstaller.SECTOR_SIZE,
    efiPartitionBytes = sampleVentoyLayout.part2SectorCount * VentoyInstaller.SECTOR_SIZE,
    isoName = sampleIsoFiles[1].name,
    isoIndex = 2,
    isoCount = sampleIsoFiles.size,
)

private val sampleVentoySucceeded = FlashOperationUi.SucceededVentoy(
    driveName = sampleDrive.displayName,
    driveCapacityBytes = sampleProbe.capacityBytes,
    partitionStyle = VentoyPartitionStyle.MBR,
    dataPartitionBytes = sampleVentoyLayout.part1SectorCount * VentoyInstaller.SECTOR_SIZE,
    efiPartitionBytes = sampleVentoyLayout.part2SectorCount * VentoyInstaller.SECTOR_SIZE,
    ventoyVersion = "1.1.19",
    durationMillis = 628_000L,
    averageBytesPerSecond = 18_200_000L,
    copiedIsoFiles = sampleIsoFiles.map { CopiedIsoInfo(it.name, it.sizeBytes) },
)

private val sampleDirectBootFile = DirectBootFileUi(
    uriString = "content://com.android.providers.downloads.documents/document/51",
    name = sampleImage.name,
    sizeBytes = sampleImage.sizeBytes,
)

private val samplePhoneUsbCheck = PhoneUsbCheckUi.Done(
    PhoneUsbSupport.Supported(
        PhoneUsbCapabilities(
            gadgetPath = "/config/usb_gadget/g1",
            configPath = "/config/usb_gadget/g1/configs/c.1",
            udc = "a600000.dwc3",
            hasMassStorage = true,
            hasFunctionFs = true,
        ),
    ),
)

private val sampleActivePhoneUsb = FlashOperationUi.ActivePhoneUsb(
    fileName = sampleDirectBootFile.name,
    fileSizeBytes = sampleDirectBootFile.sizeBytes,
    cdrom = true,
    gadgetPath = "/config/usb_gadget/g1",
    udc = "a600000.dwc3",
)

private val sampleActiveNetworkBoot = FlashOperationUi.ActiveNetworkBoot(
    fileName = sampleDirectBootFile.name,
    fileSizeBytes = sampleDirectBootFile.sizeBytes,
    addresses = listOf("192.168.1.114"),
    port = 8080,
)

private val sampleLogs = listOf(
    LogEntry(1, 1_766_500_000_000, LogLevel.INFO, "PowerBoot 1.3.0 ready."),
    LogEntry(2, 1_766_500_001_200, LogLevel.INFO, "USB device attached: Ultra USB 3.2."),
    LogEntry(3, 1_766_500_004_000, LogLevel.SUCCESS, "USB access granted for SanDisk Ultra USB 3.2."),
    LogEntry(4, 1_766_500_005_800, LogLevel.SUCCESS, "Drive ready: SanDisk Ultra USB 3.2 — 64.0 GB, 512-byte sectors, removable."),
    LogEntry(5, 1_766_500_008_100, LogLevel.INFO, "Selected ubuntu-24.04.2-desktop-amd64.iso (5.25 GB) — Hybrid ISO · raw-writable."),
    LogEntry(6, 1_766_500_011_000, LogLevel.INFO, "Flash started: ubuntu-24.04.2-desktop-amd64.iso → SanDisk Ultra USB 3.2. Verify=true, clearTail=true."),
)

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class PowerBootScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureSuccessResult() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    FlashResultScreen(
                        operation = sampleSucceeded,
                        onPrimary = {},
                        onViewActivity = {},
                        onBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("result-success.png")
    }

    @Test
    fun captureAboutScreen() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    AboutScreen()
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("about.png")
    }

    @Test
    fun realAppStartsAndTabsNavigate() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_USB_HOST, true)
        val viewModel = MainViewModel(app)

        composeRule.setContent {
            PowerBootTheme {
                PowerBootApp(viewModel = viewModel)
            }
        }
        composeRule.waitUntil(timeoutMillis = 10_000) { !viewModel.state.value.isRefreshingDrives }
        composeRule.waitForIdle()
        val homeScroll = composeRule.onNode(hasScrollAction())
        homeScroll.performScrollToNode(hasText("No drive detected"))
        composeRule.onNodeWithText("No drive detected").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_activity").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Activity log").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_about").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("About PowerBoot").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_create").performClick()
        composeRule.waitForIdle()
        homeScroll.performScrollToNode(hasText("No drive detected"))
        composeRule.onNodeWithText("No drive detected").assertIsDisplayed()
        homeScroll.performScrollToNode(hasText("Make a drive", substring = true))
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("home-empty.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2050dp-xhdpi")
class CreateScreenScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureReadySetup() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    CreateScreen(
                        state = readyState(),
                        onPickImage = {},
                        onDriveClick = {},
                        onScan = {},
                        onComputeChecksum = {},
                        onVerifyChange = {},
                        onClearTailChange = {},
                        onFlashClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("create-ready.png")
    }

}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1180dp-xhdpi")
class ProgressScreenScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureProgressScreen() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    FlashProgressScreen(operation = sampleRunning, onRequestStop = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("progress-writing.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1180dp-xhdpi")
class VentoyProgressScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureVentoyProgress() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    VentoyProgressScreen(operation = sampleVentoyRunning, onRequestStop = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("ventoy-progress.png")
    }

}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1350dp-xhdpi")
class VentoyResultScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureVentoySuccess() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    VentoyResultScreen(
                        operation = sampleVentoySucceeded,
                        onPrimary = {},
                        onViewActivity = {},
                        onBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("ventoy-result.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2150dp-xhdpi")
class VentoyCreateScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureVentoySetup() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    CreateScreen(
                        state = readyState().copy(
                            mode = FlashMode.VENTOY,
                            ventoyStyle = VentoyPartitionStyle.MBR,
                            ventoyIsos = sampleIsoFiles,
                        ),
                        onPickImage = {},
                        onDriveClick = {},
                        onScan = {},
                        onComputeChecksum = {},
                        onVerifyChange = {},
                        onClearTailChange = {},
                        onFlashClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("create-ventoy.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class VentoyCreateInteractionTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun ventoySetupExposesIsoActionsAndConfirmationRequiresAcknowledgement() {
        var addClicks = 0
        var removedUri: String? = null
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    CreateScreen(
                        state = readyState().copy(
                            mode = FlashMode.VENTOY,
                            ventoyIsos = sampleIsoFiles,
                        ),
                        onPickImage = {},
                        onDriveClick = {},
                        onScan = {},
                        onComputeChecksum = {},
                        onVerifyChange = {},
                        onClearTailChange = {},
                        onFlashClick = {},
                        onAddVentoyIsos = { addClicks++ },
                        onRemoveVentoyIso = { removedUri = it },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val scrollable = composeRule.onNode(hasScrollAction())
        scrollable.performScrollToNode(hasText("ubuntu-24.04.2-desktop-amd64.iso"))
        composeRule.onNodeWithText("ubuntu-24.04.2-desktop-amd64.iso").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Remove Win11_24H2_English_x64.iso").performClick()
        composeRule.runOnIdle { assertEquals(sampleIsoFiles[1].uriString, removedUri) }
        scrollable.performScrollToNode(hasText("Add more"))
        composeRule.onNodeWithText("Add more").performClick()
        composeRule.runOnIdle { assertEquals(1, addClicks) }

        scrollable.performScrollToNode(hasText("Install Ventoy & copy 2 ISOs"))
        composeRule.onNodeWithText("Install Ventoy & copy 2 ISOs").performClick()
        composeRule.onNodeWithText("Confirm multi-ISO setup").assertIsDisplayed()
        composeRule.onNodeWithText("2 ISO files · 10.5 GB").performScrollTo().assertIsDisplayed()
        val confirmButton = composeRule.onNodeWithText("Erase & install")
        confirmButton.performScrollTo().assertIsNotEnabled()
        composeRule
            .onNodeWithText("I understand that all data on this drive will be permanently erased.")
            .performScrollTo()
            .performClick()
        confirmButton.performScrollTo().assertIsEnabled()
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1650dp-xhdpi")
class PhoneUsbCreateScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun capturePhoneUsbSetup() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    CreateScreen(
                        state = readyState().copy(
                            mode = FlashMode.PHONE_USB,
                            directBootFile = sampleDirectBootFile,
                            phoneUsbCheck = samplePhoneUsbCheck,
                            networkAddresses = listOf("192.168.1.114"),
                        ),
                        onPickImage = {},
                        onDriveClick = {},
                        onScan = {},
                        onComputeChecksum = {},
                        onVerifyChange = {},
                        onClearTailChange = {},
                        onFlashClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("create-phone-usb.png")
    }

}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1830dp-xhdpi")
class NetworkBootCreateScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureNetworkBootSetup() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    CreateScreen(
                        state = readyState().copy(
                            mode = FlashMode.NETWORK_BOOT,
                            directBootFile = sampleDirectBootFile,
                            networkAddresses = listOf("192.168.1.114"),
                        ),
                        onPickImage = {},
                        onDriveClick = {},
                        onScan = {},
                        onComputeChecksum = {},
                        onVerifyChange = {},
                        onClearTailChange = {},
                        onFlashClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("create-network.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1040dp-xhdpi")
class PhoneUsbActiveScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun capturePhoneUsbActive() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    PhoneUsbActiveScreen(operation = sampleActivePhoneUsb, onStop = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("phone-usb-active.png")
    }

}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1260dp-xhdpi")
class NetworkBootActiveScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun captureNetworkBootActive() {
        composeRule.setContent {
            PowerBootTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackground(modifier = Modifier.matchParentSize())
                    NetworkBootActiveScreen(operation = sampleActiveNetworkBoot, onStop = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("network-boot-active.png")
    }
}
