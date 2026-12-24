package com.powerboot.app.ui

import com.powerboot.app.core.FlashStage
import com.powerboot.app.core.Formatters
import com.powerboot.app.core.ImageAnalysis
import com.powerboot.app.core.ImageKind
import com.powerboot.app.core.CopiedIsoInfo
import com.powerboot.app.core.IsoFileSpec
import com.powerboot.app.core.VentoyCopyFit
import com.powerboot.app.core.VentoyExFatPlanner
import com.powerboot.app.core.VentoyFit
import com.powerboot.app.core.VentoyInstaller
import com.powerboot.app.core.VentoyPartitionStyle
import com.powerboot.app.core.VentoyStage
import com.powerboot.app.data.DriveProbe
import com.powerboot.app.data.PhoneUsbSupport

enum class AppTab(val label: String) {
    CREATE("Create"),
    ACTIVITY("Activity"),
    ABOUT("About"),
}

enum class LogLevel { INFO, SUCCESS, WARN, ERROR }

enum class FlashMode(val title: String, val tagline: String, val description: String) {
    SINGLE_IMAGE(
        title = "Single image",
        tagline = "DIRECT WRITE",
        description = "One ISO or IMG written directly to the drive. Best for a single boot image.",
    ),
    VENTOY(
        title = "Ventoy multi-ISO",
        tagline = "ONE DRIVE · MANY ISOS",
        description = "Install Ventoy and copy your selected ISOs straight into its data partition.",
    ),
    PHONE_USB(
        title = "Phone USB drive",
        tagline = "ROOT · VIRTUAL MEDIA",
        description = "Expose one ISO or IMG from this phone as a virtual USB CD-ROM or disk for the PC. Root required.",
    ),
    NETWORK_BOOT(
        title = "Network boot",
        tagline = "WI-FI · IPXE · EXPERIMENTAL",
        description = "Serve an ISO or IMG over Wi-Fi to an iPXE-capable UEFI PC. No USB drive.",
    ),
}

val FlashMode.isDirectFromPhone: Boolean
    get() = this == FlashMode.PHONE_USB || this == FlashMode.NETWORK_BOOT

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

data class VentoyIsoUi(
    val uriString: String,
    val name: String,
    val sizeBytes: Long,
)

data class DirectBootFileUi(
    val uriString: String,
    val name: String,
    val sizeBytes: Long,
) {
    val isIso: Boolean get() = name.endsWith(".iso", ignoreCase = true)
    val isImg: Boolean get() = name.endsWith(".img", ignoreCase = true)
}

sealed interface PhoneUsbCheckUi {
    data object Unknown : PhoneUsbCheckUi
    data object Checking : PhoneUsbCheckUi
    data class Done(val support: PhoneUsbSupport) : PhoneUsbCheckUi
}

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

    data class RunningVentoy(
        val driveName: String,
        val driveCapacityBytes: Long,
        val partitionStyle: VentoyPartitionStyle,
        val stage: VentoyStage,
        val overallFraction: Float,
        val stageDoneBytes: Long,
        val stageTotalBytes: Long,
        val speedBytesPerSecond: Long,
        val etaSeconds: Long?,
        val elapsedMillis: Long,
        val isCancelling: Boolean,
        val dataPartitionBytes: Long,
        val efiPartitionBytes: Long,
        val isoName: String? = null,
        val isoIndex: Int = 0,
        val isoCount: Int = 0,
    ) : FlashOperationUi

    data class SucceededVentoy(
        val driveName: String,
        val driveCapacityBytes: Long,
        val partitionStyle: VentoyPartitionStyle,
        val dataPartitionBytes: Long,
        val efiPartitionBytes: Long,
        val ventoyVersion: String,
        val durationMillis: Long,
        val averageBytesPerSecond: Long,
        val copiedIsoFiles: List<CopiedIsoInfo> = emptyList(),
    ) : FlashOperationUi

    data class FailedVentoy(
        val driveName: String,
        val partitionStyle: VentoyPartitionStyle,
        val title: String,
        val message: String,
        val cancelledByUser: Boolean,
        val technicalDetail: String? = null,
    ) : FlashOperationUi

    data class ActivePhoneUsb(
        val fileName: String,
        val fileSizeBytes: Long,
        val cdrom: Boolean,
        val gadgetPath: String,
        val udc: String,
    ) : FlashOperationUi

    data class ActiveNetworkBoot(
        val fileName: String,
        val fileSizeBytes: Long,
        val addresses: List<String>,
        val port: Int,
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
    val mode: FlashMode = FlashMode.SINGLE_IMAGE,
    val ventoyStyle: VentoyPartitionStyle = VentoyPartitionStyle.MBR,
    val ventoyIsos: List<VentoyIsoUi> = emptyList(),
    val directBootFile: DirectBootFileUi? = null,
    val isLoadingDirectBootFile: Boolean = false,
    val isStartingDirectBoot: Boolean = false,
    val phoneUsbCheck: PhoneUsbCheckUi = PhoneUsbCheckUi.Unknown,
    val networkAddresses: List<String> = emptyList(),
    val operation: FlashOperationUi = FlashOperationUi.Idle,
    val logs: List<LogEntry> = emptyList(),
    val message: UiMessage? = null,
) {
    val selectedDrive: DriveUi?
        get() = drives.firstOrNull { it.deviceId == selectedDriveId }

    val isSetupVisible: Boolean
        get() = operation is FlashOperationUi.Idle

    val isRunning: Boolean
        get() = operation is FlashOperationUi.Running ||
            operation is FlashOperationUi.RunningVentoy ||
            operation is FlashOperationUi.ActivePhoneUsb ||
            operation is FlashOperationUi.ActiveNetworkBoot
}

/**
 * Everything that blocks drive selection, independent of the chosen write mode.
 */
fun driveBlocker(state: PowerBootUiState): String? {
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
    return null
}

/** The Ventoy layout fit for the currently selected drive, or null when no probed drive is selected. */
fun ventoyFit(state: PowerBootUiState): VentoyFit? {
    val probe = state.selectedDrive?.probe ?: return null
    return VentoyInstaller.fit(probe.capacityBytes, probe.blockSize, state.ventoyStyle)
}

/** The ISO-copy plan for the selected drive and files, or null when there is no valid Ventoy layout. */
fun ventoyCopyFit(state: PowerBootUiState): VentoyCopyFit? {
    val layout = (ventoyFit(state) as? VentoyFit.Ready)?.layout ?: return null
    return VentoyExFatPlanner.plan(
        layout,
        state.ventoyIsos.map { IsoFileSpec(it.name, it.sizeBytes) },
    )
}

/**
 * The validation for the two direct-from-phone modes. These modes do not need a USB drive;
 * Phone USB needs root + USB gadget mass storage, Network boot needs a reachable phone address.
 */
fun directBootBlocker(state: PowerBootUiState): String? {
    if (state.mode == FlashMode.PHONE_USB) {
        when (val check = state.phoneUsbCheck) {
            PhoneUsbCheckUi.Unknown -> return "Check root access and USB gadget support first."
            PhoneUsbCheckUi.Checking -> return "Checking root and USB gadget support…"
            is PhoneUsbCheckUi.Done -> if (check.support is PhoneUsbSupport.Unsupported) return check.support.reason
        }
    }
    if (state.mode == FlashMode.NETWORK_BOOT && state.networkAddresses.isEmpty()) {
        return "Connect the phone to Wi-Fi or turn on a Wi-Fi hotspot first."
    }
    if (state.isLoadingDirectBootFile) return "Reading the selected file…"
    if (state.isStartingDirectBoot) return "Starting…"
    val file = state.directBootFile ?: return "Choose an ISO or IMG file."
    if (file.sizeBytes <= 0L) return "The selected file is empty."
    if (!file.isIso && !file.isImg) return "Choose an .iso or .img file."
    return null
}

/**
 * The single source of truth for whether the primary action may be enabled and what short hint
 * to show when it is disabled. Kept independent of Android so it can be unit tested.
 */
fun setupBlocker(state: PowerBootUiState): String? {
    if (state.mode.isDirectFromPhone) return directBootBlocker(state)
    driveBlocker(state)?.let { return it }
    val drive = state.selectedDrive ?: return null
    val probe = drive.probe ?: return null
    if (state.mode == FlashMode.VENTOY) {
        return when (val fit = VentoyInstaller.fit(probe.capacityBytes, probe.blockSize, state.ventoyStyle)) {
            is VentoyFit.Ready -> when (
                val copyFit = VentoyExFatPlanner.plan(
                    fit.layout,
                    state.ventoyIsos.map { IsoFileSpec(it.name, it.sizeBytes) },
                )
            ) {
                is VentoyCopyFit.Ready -> null
                is VentoyCopyFit.NotReady -> copyFit.reason
            }
            is VentoyFit.NotReady -> fit.reason
        }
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
    if (image.sizeBytes > probe.capacityBytes) {
        return "The image is larger than the selected drive."
    }
    return null
}

val PowerBootUiState.canStartFlash: Boolean
    get() = operation is FlashOperationUi.Idle && setupBlocker(this) == null
