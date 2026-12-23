package com.powerboot.app.ui

import com.powerboot.app.core.FlashStage
import com.powerboot.app.core.Formatters
import com.powerboot.app.core.ImageAnalysis
import com.powerboot.app.core.ImageKind
import com.powerboot.app.data.DriveProbe

enum class AppTab(val label: String) {
    CREATE("Create"),
    ACTIVITY("Activity"),
    ABOUT("About"),
}

enum class LogLevel { INFO, SUCCESS, WARN, ERROR }

data class LogEntry(
    val id: Long,
    val timestampMillis: Long,
    val level: LogLevel,
    val message: String,
)

data class UiMessage(val id: Long, val text: String)

data class DriveUi(
    val deviceId: Int,
    val deviceName: String,
    val displayName: String,
    val vendorName: String?,
    val productName: String?,
    val vendorId: Int,
    val productId: Int,
    val hasPermission: Boolean,
    val probe: DriveProbe? = null,
    val isProbing: Boolean = false,
    val probeError: String? = null,
) {
    val isReady: Boolean get() = hasPermission && probe != null && !isProbing

    val capacityBytes: Long? get() = probe?.capacityBytes

    val secondaryLine: String
        get() = buildList {
            vendorName?.takeIf { it.isNotBlank() && !displayName.contains(it, ignoreCase = true) }?.let(::add)
            add("${Formatters.hex(vendorId.toLong(), 4)}:${Formatters.hex(productId.toLong(), 4)}")
        }.joinToString("  ·  ")
}

data class BootImageUi(
    val uriString: String,
    val name: String,
    val sizeBytes: Long,
    val analysis: ImageAnalysis,
)

sealed interface ChecksumUi {
    data object None : ChecksumUi
    data class Computing(val progress: Float) : ChecksumUi
    data class Ready(val sha256: String) : ChecksumUi
    data class Failed(val message: String) : ChecksumUi
}

sealed interface FlashOperationUi {
    data object Idle : FlashOperationUi

    data class Running(
        val imageName: String,
        val driveName: String,
        val driveCapacityBytes: Long,
        val imageBytes: Long,
        val stage: FlashStage,
        val overallFraction: Float,
        val stageDoneBytes: Long,
        val stageTotalBytes: Long,
        val speedBytesPerSecond: Long,
        val etaSeconds: Long?,
        val elapsedMillis: Long,
        val isCancelling: Boolean,
        val verifyAfterWrite: Boolean,
        val clearTailSignatures: Boolean,
    ) : FlashOperationUi

    data class Succeeded(
        val imageName: String,
        val driveName: String,
        val driveCapacityBytes: Long,
        val imageBytes: Long,
        val imageSha256: String?,
        val readbackSha256: String,
        val verified: Boolean,
        val durationMillis: Long,
        val averageBytesPerSecond: Long,
        val tailClearedBytes: Long,
    ) : FlashOperationUi

    data class Failed(
        val imageName: String,
        val driveName: String,
        val title: String,
        val message: String,
        val cancelledByUser: Boolean,
        val technicalDetail: String? = null,
    ) : FlashOperationUi
}

data class PowerBootUiState(
    val tab: AppTab = AppTab.CREATE,
    val usbHostSupported: Boolean = true,
    val drives: List<DriveUi> = emptyList(),
    val selectedDriveId: Int? = null,
    val isRefreshingDrives: Boolean = false,
    val permissionRequestInFlightFor: Int? = null,
    val image: BootImageUi? = null,
    val isLoadingImage: Boolean = false,
    val checksum: ChecksumUi = ChecksumUi.None,
    val verifyAfterWrite: Boolean = true,
    val clearTailSignatures: Boolean = true,
    val operation: FlashOperationUi = FlashOperationUi.Idle,
    val logs: List<LogEntry> = emptyList(),
    val message: UiMessage? = null,
) {
    val selectedDrive: DriveUi?
        get() = drives.firstOrNull { it.deviceId == selectedDriveId }

    val isSetupVisible: Boolean
        get() = operation is FlashOperationUi.Idle
}

/**
 * The single source of truth for whether the Flash button may be enabled and what short hint to
 * show when it is disabled. Kept independent of Android so it can be unit tested.
 */
fun setupBlocker(state: PowerBootUiState): String? {
    if (!state.usbHostSupported) {
        return "This device doesn't support USB host (OTG) mode."
    }
    if (state.isRefreshingDrives) {
        return "Scanning for USB drives…"
    }
    val drive = state.selectedDrive
    if (drive == null) {
        return if (state.drives.isEmpty()) {
            "Plug in a USB drive with an OTG adapter to get started."
        } else {
            "Choose a target USB drive."
        }
    }
    if (!drive.hasPermission) {
        return drive.probeError ?: "Tap the drive to grant USB access."
    }
    if (drive.isProbing) {
        return "Inspecting the drive…"
    }
    if (drive.probe == null) {
        return drive.probeError ?: "The drive isn't ready. Tap it to try again."
    }
    if (state.isLoadingImage) {
        return "Inspecting the selected image…"
    }
    val image = state.image ?: return "Choose an ISO or IMG boot image."
    image.analysis.blockingReason?.let { reason ->
        return when (image.analysis.kind) {
            ImageKind.PURE_ISO -> "This ISO isn't raw-writable. Choose a hybrid ISO."
            ImageKind.WINDOWS_ISO -> "Windows installation ISOs aren't supported on Android."
            ImageKind.COMPRESSED -> "Extract the compressed file first, then choose the image inside."
            else -> reason
        }
    }
    if (!image.analysis.canFlash) return "This image can't be flashed."
    if (image.sizeBytes > drive.probe.capacityBytes) {
        return "The image is larger than the selected drive."
    }
    return null
}

val PowerBootUiState.canStartFlash: Boolean
    get() = operation is FlashOperationUi.Idle && setupBlocker(this) == null

