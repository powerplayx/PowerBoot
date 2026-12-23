package com.powerboot.app.ui

import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.powerboot.app.PowerBootApp
import com.powerboot.app.core.FindingSeverity
import com.powerboot.app.core.FlashStage
import com.powerboot.app.core.ImageAnalysis
import com.powerboot.app.core.ImageFinding
import com.powerboot.app.core.ImageKind
import com.powerboot.app.data.DriveProbe
import com.powerboot.app.ui.components.AmbientBackground
import com.powerboot.app.ui.screens.AboutScreen
import com.powerboot.app.ui.screens.CreateScreen
import com.powerboot.app.ui.screens.FlashProgressScreen
import com.powerboot.app.ui.screens.FlashResultScreen
import com.powerboot.app.ui.theme.PowerBootTheme
import org.junit.Rule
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

private val sampleLogs = listOf(
    LogEntry(1, 1_766_500_000_000, LogLevel.INFO, "PowerBoot 1.0.0 ready."),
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
        composeRule.onNodeWithText("No drive detected").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_activity").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Activity log").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_about").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("About PowerBoot").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_create").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No drive detected").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("home-empty.png")
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1560dp-xhdpi")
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
