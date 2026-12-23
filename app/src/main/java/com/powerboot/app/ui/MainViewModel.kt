package com.powerboot.app.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.powerboot.app.BuildConfig
import com.powerboot.app.core.EmptyImageException
import com.powerboot.app.core.FlashCancelledException
import com.powerboot.app.core.FlashEngine
import com.powerboot.app.core.FlashException
import com.powerboot.app.core.FlashOptions
import com.powerboot.app.core.FlashProgress
import com.powerboot.app.core.FlashResult
import com.powerboot.app.core.FlashStage
import com.powerboot.app.core.Formatters
import com.powerboot.app.core.ImageTooLargeException
import com.powerboot.app.core.VerificationException
import com.powerboot.app.data.DriveProbe
import com.powerboot.app.data.ImageRepository
import com.powerboot.app.data.MassStorageBlockDevice
import com.powerboot.app.data.UsbDriveRepository
import com.powerboot.app.data.UsbMassStorageException
import com.powerboot.app.data.UsbPermissionMissingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val usbRepo = UsbDriveRepository(application)
    private val imageRepo = ImageRepository(application)
    private val flashEngine = FlashEngine()
    private val permissionAction = "${application.packageName}.action.USB_PERMISSION"

    private val _state = MutableStateFlow(
        PowerBootUiState(usbHostSupported = usbRepo.supportsUsbHost),
    )
    val state: StateFlow<PowerBootUiState> = _state.asStateFlow()

    private val usbDevices = mutableMapOf<Int, UsbDevice>()
    private var refreshJob: Job? = null
    private var imageJob: Job? = null
    private var checksumJob: Job? = null
    private var flashJob: Job? = null
    private val refreshMutex = Mutex()
    private val cancelRequested = AtomicBoolean(false)
    private val logIds = AtomicLong(0L)
    private val messageIds = AtomicLong(0L)
    private var selectedImageUri: Uri? = null
    private var pendingPermissionDeviceId: Int? = null
    private var flashStartedAtNanos: Long = 0L

    @Volatile
    private var lastStageLogged: FlashStage? = null

    private val logTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).withZone(ZoneId.systemDefault())

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != permissionAction) return
            val device = UsbDriveRepository.extractDevice(intent)
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val pendingId = pendingPermissionDeviceId
            pendingPermissionDeviceId = null
            _state.update { it.copy(permissionRequestInFlightFor = null) }
            val deviceId = device?.deviceId ?: pendingId
            val name = deviceId?.let { id ->
                usbDevices[id]?.let(::describeDeviceName)
            } ?: device?.let(::describeDeviceName) ?: "USB drive"

            if (granted) {
                addLog(LogLevel.SUCCESS, "USB access granted for $name.")
                // Refresh both the device list and the selected drive; the permission applies until
                // the device is detached, so the probe will now be allowed to open it.
                refreshDrives(preferredDeviceId = deviceId)
            } else {
                addLog(LogLevel.WARN, "USB access was denied for $name.")
                if (deviceId != null) {
                    updateDrive(deviceId) {
                        it.copy(hasPermission = false, probeError = "USB access was denied. Tap to request it again.")
                    }
                }
                showMessage("USB access was denied. PowerBoot can't use the drive without it.")
            }
        }
    }

    private val usbEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val device = intent?.let(UsbDriveRepository::extractDevice)
            when (intent?.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    val detail = device?.let { ": ${describeDeviceName(it)}" }.orEmpty()
                    addLog(LogLevel.INFO, "USB device attached$detail.")
                    if (!isFlashing()) {
                        refreshDrives()
                        // Some phones update UsbManager.deviceList just after the broadcast.
                        viewModelScope.launch {
                            delay(600)
                            if (!isFlashing()) refreshDrives()
                        }
                    }
                }

                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val name = device?.let(::describeDeviceName) ?: "USB device"
                    addLog(LogLevel.WARN, "USB device detached: $name.")
                    pendingPermissionDeviceId = null
                    if (isFlashing()) {
                        showMessage("$name was disconnected while flashing. Trying to stop safely…")
                    } else {
                        refreshDrives()
                        showMessage("$name was disconnected.")
                    }
                }
            }
        }
    }

    init {
        // Receiver properties must be initialized before registering them here.
        usbRepo.registerUsbReceiver(permissionReceiver, UsbDriveRepository.permissionFilter(permissionAction))
        usbRepo.registerUsbReceiver(usbEventReceiver, UsbDriveRepository.usbEventsFilter())
        addLog(LogLevel.INFO, "PowerBoot ${BuildConfig.VERSION_NAME} ready.")
        if (!usbRepo.supportsUsbHost) {
            addLog(LogLevel.WARN, "This device doesn't report USB host (OTG) support.")
        }
        refreshDrives()
    }

    // ---------------------------------------------------------------------------------------------
    // Drive discovery and USB permission
    // ---------------------------------------------------------------------------------------------

    private fun isFlashing(): Boolean = state.value.operation is FlashOperationUi.Running

    private fun describeDeviceName(device: UsbDevice): String =
        device.productName?.trim()?.takeIf { it.isNotBlank() }
            ?: device.manufacturerName?.trim()?.takeIf { it.isNotBlank() }
            ?: "USB mass-storage drive"

    fun onScanClicked() {
        if (isFlashing()) return
        addLog(LogLevel.INFO, "Scanning for USB drives…")
        refreshDrives()
    }

    /**
     * Re-enumerates compatible USB drives and probes each one that already has permission.
     * Requests are serialized with a mutex so a queued attach broadcast can't race another probe.
     */
    private fun refreshDrives(preferredDeviceId: Int? = null) {
        if (isFlashing()) return
        refreshJob = viewModelScope.launch {
            refreshMutex.withLock {
                if (isFlashing()) return@withLock
                _state.update { it.copy(isRefreshingDrives = true) }
                try {
                    val descriptors = withContext(Dispatchers.IO) { usbRepo.listDrives() }
                    if (isFlashing()) return@withLock

                    val currentDevices = linkedMapOf<Int, UsbDevice>()
                    for (descriptor in descriptors) {
                        val device = usbRepo.findDevice(descriptor.deviceId) ?: continue
                        if (usbRepo.supports(device)) currentDevices[descriptor.deviceId] = device
                    }
                    usbDevices.clear()
                    usbDevices.putAll(currentDevices)

                    val previous = _state.value
                    val previousDrives = previous.drives.associateBy { it.deviceId }
                    val newDrives = currentDevices.values.mapNotNull { device ->
                        val descriptor = usbRepo.descriptorFor(device) ?: return@mapNotNull null
                        val old = previousDrives[descriptor.deviceId]
                        DriveUi(
                            deviceId = descriptor.deviceId,
                            deviceName = descriptor.deviceName,
                            displayName = descriptor.displayName,
                            vendorName = descriptor.vendorName,
                            productName = descriptor.productName,
                            vendorId = descriptor.vendorId,
                            productId = descriptor.productId,
                            hasPermission = descriptor.hasPermission,
                            probe = null,
                            isProbing = false,
                            probeError = if (old != null && old.hasPermission && !descriptor.hasPermission) {
                                old.probeError
                            } else {
                                null
                            },
                        )
                    }.sortedWith(compareBy({ it.displayName.lowercase(Locale.US) }, { it.deviceId }))

                    val previousSelected = previous.selectedDriveId?.takeIf { id -> newDrives.any { it.deviceId == id } }
                    val preferred = preferredDeviceId?.takeIf { id -> newDrives.any { it.deviceId == id } }
                    val chosen = preferred ?: previousSelected ?: newDrives.singleOrNull()?.deviceId
                    _state.update { it.copy(drives = newDrives, selectedDriveId = chosen) }

                    addLog(
                        LogLevel.INFO,
                        when (newDrives.size) {
                            0 -> "No compatible USB mass-storage drives found."
                            1 -> "Found 1 compatible USB drive."
                            else -> "Found ${newDrives.size} compatible USB drives."
                        },
                    )

                    // Probe the selected drive first, then any other permitted drives so their
                    // capacities are visible too.
                    val toProbe = newDrives
                        .filter { it.hasPermission }
                        .sortedBy { if (it.deviceId == chosen) 0 else 1 }
                    for (drive in toProbe) {
                        if (isFlashing()) break
                        probeDrive(drive.deviceId, selectAfter = false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    addLog(LogLevel.ERROR, "Drive scan failed: ${e.message ?: e.javaClass.simpleName}")
                } finally {
                    _state.update { it.copy(isRefreshingDrives = false) }
                }
            }
        }
    }

    fun onDriveClicked(deviceId: Int) {
        val current = state.value
        if (current.operation !is FlashOperationUi.Idle || current.isRefreshingDrives) return
        val device = usbDevices[deviceId] ?: return
        val drive = current.drives.firstOrNull { it.deviceId == deviceId } ?: return
        _state.update { it.copy(selectedDriveId = deviceId) }
        if (current.permissionRequestInFlightFor != null) return

        if (!drive.hasPermission) {
            addLog(LogLevel.INFO, "Requesting USB access for ${drive.displayName}…")
            pendingPermissionDeviceId = deviceId
            _state.update { it.copy(permissionRequestInFlightFor = deviceId) }
            val requested = usbRepo.requestPermission(device, permissionAction)
            if (!requested) {
                pendingPermissionDeviceId = null
                _state.update { it.copy(permissionRequestInFlightFor = null) }
                updateDrive(deviceId) { it.copy(probeError = "This USB device isn't a supported mass-storage drive.") }
                showMessage("This USB device isn't a supported mass-storage drive.")
            }
        } else if (drive.probe == null && !drive.isProbing) {
            viewModelScope.launch { probeDrive(deviceId, selectAfter = true) }
        }
    }

    private suspend fun probeDrive(deviceId: Int, selectAfter: Boolean) {
        val device = usbDevices[deviceId] ?: return
        if (!usbRepo.supports(device)) return
        updateDrive(deviceId) { it.copy(isProbing = true, probeError = null) }

        var probed: DriveProbe? = null
        var failure: Throwable? = null
        try {
            probed = withContext(Dispatchers.IO) {
                usbRepo.openForFlashing(device).use { it.info }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failure = e
        }

        if (!usbDevices.containsKey(deviceId)) return
        val info = probed
        if (info != null) {
            updateDrive(deviceId) {
                it.copy(hasPermission = true, isProbing = false, probe = info, probeError = null)
            }
            if (selectAfter) _state.update { it.copy(selectedDriveId = deviceId) }
            val name = state.value.drives.firstOrNull { it.deviceId == deviceId }?.displayName ?: describeDeviceName(device)
            addLog(
                LogLevel.SUCCESS,
                "Drive ready: $name — ${Formatters.bytes(info.capacityBytes)}, ${info.blockSize}-byte sectors" +
                    if (info.removable) ", removable." else ".",
            )
        } else {
            val message = probeErrorMessage(failure)
            updateDrive(deviceId) {
                it.copy(isProbing = false, probe = null, probeError = message)
            }
            val name = state.value.drives.firstOrNull { it.deviceId == deviceId }?.displayName ?: describeDeviceName(device)
            addLog(LogLevel.ERROR, "Couldn't read $name: $message")
        }
    }

    private fun probeErrorMessage(error: Throwable?): String = when (error) {
        null -> "The drive didn't respond."
        is UsbPermissionMissingException -> "USB access wasn't granted. Tap to try again."
        is UsbMassStorageException -> error.message ?: "The drive didn't respond."
        else -> error.message?.takeIf { it.isNotBlank() } ?: "The drive didn't respond."
    }

    // ---------------------------------------------------------------------------------------------
    // Image selection, checksum and options
    // ---------------------------------------------------------------------------------------------

    fun onImageSelected(uri: Uri) {
        if (state.value.operation !is FlashOperationUi.Idle) return
        imageJob?.cancel()
        checksumJob?.cancel()
        checksumJob = null
        selectedImageUri = uri
        imageRepo.persistReadPermission(uri)
        addLog(LogLevel.INFO, "Inspecting the selected image…")
        _state.update { it.copy(isLoadingImage = true, image = null, checksum = ChecksumUi.None) }

        imageJob = viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { imageRepo.load(uri) }
                if (!isActive) return@launch
                _state.update {
                    it.copy(
                        isLoadingImage = false,
                        image = BootImageUi(uri.toString(), loaded.name, loaded.sizeBytes, loaded.analysis),
                        checksum = ChecksumUi.None,
                    )
                }
                addLog(
                    LogLevel.INFO,
                    "Selected ${loaded.name} (${Formatters.bytes(loaded.sizeBytes)}) — ${loaded.analysis.headline}.",
                )
                loaded.analysis.warnings.forEach { warning -> addLog(LogLevel.WARN, warning) }
                loaded.analysis.blockingReason?.let { reason -> addLog(LogLevel.WARN, reason) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (selectedImageUri == uri) {
                    selectedImageUri = null
                    _state.update { it.copy(isLoadingImage = false, image = null) }
                }
                addLog(LogLevel.ERROR, "Couldn't inspect the image: ${e.message ?: e.javaClass.simpleName}")
                showMessage("Couldn't read that image. ${e.message ?: "Try copying it to local storage."}")
            }
        }
    }

    fun computeChecksum() {
        val snapshot = state.value
        if (snapshot.operation !is FlashOperationUi.Idle) return
        val image = snapshot.image ?: return
        val uri = selectedImageUri ?: return
        if (snapshot.checksum is ChecksumUi.Computing) return

        checksumJob?.cancel()
        addLog(LogLevel.INFO, "Computing SHA-256 of ${image.name}…")
        _state.update { it.copy(checksum = ChecksumUi.Computing(0f)) }
        checksumJob = viewModelScope.launch {
            val thisJob = this
            try {
                var lastProgressNanos = 0L
                val hash = withContext(Dispatchers.IO) {
                    imageRepo.sha256(
                        uri = uri,
                        expectedSize = image.sizeBytes,
                        isCancelled = { !thisJob.isActive },
                        onProgress = { done ->
                            val now = System.nanoTime()
                            if (now - lastProgressNanos >= 120_000_000L || done >= image.sizeBytes) {
                                lastProgressNanos = now
                                val fraction = (done.toDouble() / image.sizeBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                                _state.update { current ->
                                    if (current.image?.uriString == image.uriString && current.checksum is ChecksumUi.Computing) {
                                        current.copy(checksum = ChecksumUi.Computing(fraction))
                                    } else {
                                        current
                                    }
                                }
                            }
                        },
                    )
                }
                if (!thisJob.isActive) return@launch
                _state.update { it.copy(checksum = ChecksumUi.Ready(hash)) }
                addLog(LogLevel.SUCCESS, "SHA-256 (${image.name}): $hash")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { current ->
                    if (current.image?.uriString == image.uriString) {
                        current.copy(checksum = ChecksumUi.Failed(e.message ?: "Checksum failed."))
                    } else {
                        current
                    }
                }
                addLog(LogLevel.ERROR, "SHA-256 failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun setVerifyAfterWrite(enabled: Boolean) {
        if (state.value.operation !is FlashOperationUi.Idle) return
        _state.update { it.copy(verifyAfterWrite = enabled) }
    }

    fun setClearTailSignatures(enabled: Boolean) {
        if (state.value.operation !is FlashOperationUi.Idle) return
        _state.update { it.copy(clearTailSignatures = enabled) }
    }

    // ---------------------------------------------------------------------------------------------
    // Flashing
    // ---------------------------------------------------------------------------------------------

    fun startFlash() {
        val snapshot = state.value
        if (snapshot.operation !is FlashOperationUi.Idle) return
        if (refreshJob?.isActive == true || refreshMutex.isLocked) {
            showMessage("Still scanning for drives. Try again in a moment.")
            return
        }
        val blocker = setupBlocker(snapshot)
        if (blocker != null) {
            showMessage(blocker)
            return
        }
        val drive = snapshot.selectedDrive ?: return
        val image = snapshot.image ?: return
        val probe = drive.probe ?: return
        val uri = selectedImageUri ?: return
        val device = usbDevices[drive.deviceId] ?: run {
            showMessage("The selected drive is no longer connected. Scan again.")
            return
        }

        val precomputedHash = (snapshot.checksum as? ChecksumUi.Ready)?.sha256
        checksumJob?.cancel()
        checksumJob = null
        val options = FlashOptions(
            verifyAfterWrite = snapshot.verifyAfterWrite,
            clearTailBootSignatures = snapshot.clearTailSignatures,
        )

        cancelRequested.set(false)
        flashStartedAtNanos = System.nanoTime()
        lastStageLogged = FlashStage.PREPARING
        _state.update { current ->
            current.copy(
                tab = AppTab.CREATE,
                operation = FlashOperationUi.Running(
                    imageName = image.name,
                    driveName = drive.displayName,
                    driveCapacityBytes = probe.capacityBytes,
                    imageBytes = image.sizeBytes,
                    stage = FlashStage.PREPARING,
                    overallFraction = 0f,
                    stageDoneBytes = 0L,
                    stageTotalBytes = 1L,
                    speedBytesPerSecond = 0L,
                    etaSeconds = null,
                    elapsedMillis = 0L,
                    isCancelling = false,
                    verifyAfterWrite = snapshot.verifyAfterWrite,
                    clearTailSignatures = snapshot.clearTailSignatures,
                ),
                checksum = if (current.checksum is ChecksumUi.Computing) ChecksumUi.None else current.checksum,
            )
        }
        addLog(
            LogLevel.INFO,
            "Flash started: ${image.name} (${Formatters.bytes(image.sizeBytes)}) → ${drive.displayName} " +
                "(${Formatters.bytes(probe.capacityBytes)}, ${probe.blockSize}-byte sectors). " +
                "Verify=${snapshot.verifyAfterWrite}, clearTail=${snapshot.clearTailSignatures}.",
        )

        flashJob = viewModelScope.launch {
            val flashScope = this
            var openedDevice: MassStorageBlockDevice? = null
            try {
                val result: FlashResult = withContext(Dispatchers.IO) {
                    val opened = usbRepo.openForFlashing(device)
                    openedDevice = opened
                    opened.use { block ->
                        flashEngine.flash(
                            device = block,
                            imageSize = image.sizeBytes,
                            openSource = { imageRepo.openSource(uri) },
                            options = options,
                            isCancelled = { cancelRequested.get() || !flashScope.isActive },
                            onProgress = ::onFlashProgress,
                        )
                    }
                }
                if (!flashScope.isActive) return@launch
                handleFlashSuccess(result, image, drive, probe, precomputedHash)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!flashScope.isActive) return@launch
                handleFlashFailure(e, image, drive)
            } finally {
                runCatching { openedDevice?.close() }
                cancelRequested.set(false)
            }
        }
    }

    private fun onFlashProgress(progress: FlashProgress) {
        val elapsedMillis = ((System.nanoTime() - flashStartedAtNanos).coerceAtLeast(0L)) / 1_000_000L
        val remaining = (progress.overallTotalBytes - progress.overallDoneBytes).coerceAtLeast(0L)
        val etaSeconds: Long? = when {
            progress.stage == FlashStage.FINALIZING -> 0L
            progress.speedBytesPerSecond > 0L ->
                (remaining + progress.speedBytesPerSecond - 1L) / progress.speedBytesPerSecond
            else -> null
        }

        if (progress.stage != lastStageLogged) {
            lastStageLogged = progress.stage
            when (progress.stage) {
                FlashStage.PREPARING -> Unit
                FlashStage.WRITING -> addLog(LogLevel.INFO, "Writing image…")
                FlashStage.CLEARING_TAIL -> addLog(
                    LogLevel.INFO,
                    "Clearing ${Formatters.bytes(progress.stageTotalBytes)} of old tail signatures…",
                )
                FlashStage.VERIFYING -> addLog(LogLevel.INFO, "Verifying every byte by reading it back…")
                FlashStage.FINALIZING -> addLog(LogLevel.INFO, "Syncing the drive's write cache…")
            }
        }

        _state.update { current ->
            val running = current.operation as? FlashOperationUi.Running ?: return@update current
            current.copy(
                operation = running.copy(
                    stage = progress.stage,
                    overallFraction = progress.overallFraction,
                    stageDoneBytes = progress.stageDoneBytes,
                    stageTotalBytes = progress.stageTotalBytes,
                    speedBytesPerSecond = progress.speedBytesPerSecond,
                    etaSeconds = etaSeconds,
                    elapsedMillis = elapsedMillis,
                ),
            )
        }
    }

    private fun handleFlashSuccess(
        result: FlashResult,
        image: BootImageUi,
        drive: DriveUi,
        probe: DriveProbe,
        precomputedHash: String?,
    ) {
        val knownHash = precomputedHash?.takeIf { it == result.sha256 }
        if (precomputedHash != null && precomputedHash != result.sha256) {
            addLog(
                LogLevel.WARN,
                "The image changed after its checksum was computed. The bytes actually flashed have SHA-256 ${result.sha256}.",
            )
        }
        _state.update {
            it.copy(
                operation = FlashOperationUi.Succeeded(
                    imageName = image.name,
                    driveName = drive.displayName,
                    driveCapacityBytes = probe.capacityBytes,
                    imageBytes = result.imageBytes,
                    imageSha256 = knownHash,
                    readbackSha256 = result.sha256,
                    verified = result.verified,
                    durationMillis = result.durationMillis,
                    averageBytesPerSecond = result.averageBytesPerSecond,
                    tailClearedBytes = result.tailClearedBytes,
                ),
            )
        }
        addLog(
            LogLevel.SUCCESS,
            "Flash complete in ${Formatters.duration(result.durationMillis)} at " +
                "${Formatters.speed(result.averageBytesPerSecond)}${if (result.verified) ", readback verified" else ""}. " +
                "SHA-256: ${result.sha256}",
        )
    }

    private fun handleFlashFailure(error: Throwable, image: BootImageUi, drive: DriveUi) {
        val failure: FlashOperationUi.Failed = when (error) {
            is FlashCancelledException -> FlashOperationUi.Failed(
                imageName = image.name,
                driveName = drive.displayName,
                title = "Flashing stopped",
                message = "The flash was stopped before it finished. If it was interrupted while verifying, " +
                    "the image was written but not confirmed. Reconnect the drive and flash again for a clean result.",
                cancelledByUser = true,
            )

            is VerificationException -> FlashOperationUi.Failed(
                imageName = image.name,
                driveName = drive.displayName,
                title = "Verification failed",
                message = "The drive didn't contain the same bytes that were written. It may be failing or the " +
                    "connection may have been interrupted. Reconnect it and try again — don't use this drive as-is.",
                cancelledByUser = false,
                technicalDetail = "First mismatch at byte ${error.offset}.",
            )

            is ImageTooLargeException, is EmptyImageException, is FlashException -> FlashOperationUi.Failed(
                imageName = image.name,
                driveName = drive.displayName,
                title = "Flash failed",
                message = error.message ?: "The image could not be written.",
                cancelledByUser = false,
                technicalDetail = error.cause?.message,
            )

            is UsbMassStorageException -> {
                val title = when (error.sense?.key) {
                    0x7 -> "Drive is write-protected"
                    0x2, 0x3 -> "Drive error"
                    else -> "Flash couldn't finish"
                }
                val hint = when (error.sense?.key) {
                    0x7 -> "Remove the write protection or use a different drive."
                    0x3 -> "The drive reported a medium error and may be failing. Try another drive."
                    else -> ""
                }
                FlashOperationUi.Failed(
                    imageName = image.name,
                    driveName = drive.displayName,
                    title = title,
                    message = listOfNotNull(error.message, hint.takeIf { it.isNotBlank() }).joinToString(" "),
                    cancelledByUser = false,
                )
            }

            else -> FlashOperationUi.Failed(
                imageName = image.name,
                driveName = drive.displayName,
                title = "Flash couldn't finish",
                message = error.message?.takeIf { it.isNotBlank() }
                    ?: "An unexpected error interrupted the flash. Reconnect the drive and try again.",
                cancelledByUser = false,
                technicalDetail = error.javaClass.simpleName,
            )
        }
        _state.update { it.copy(operation = failure) }
        addLog(
            if (failure.cancelledByUser) LogLevel.WARN else LogLevel.ERROR,
            "${failure.title}: ${failure.technicalDetail?.let { detail -> "$detail " }.orEmpty()}${failure.message}",
        )
    }

    fun requestStopFlash() {
        val running = state.value.operation as? FlashOperationUi.Running ?: return
        if (running.isCancelling) return
        cancelRequested.set(true)
        _state.update { current ->
            val active = current.operation as? FlashOperationUi.Running ?: return@update current
            current.copy(operation = active.copy(isCancelling = true))
        }
        addLog(LogLevel.WARN, "Stop requested. Finishing the current transfer, then syncing the drive…")
    }

    // ---------------------------------------------------------------------------------------------
    // Navigation and post-flash actions
    // ---------------------------------------------------------------------------------------------

    fun selectTab(tab: AppTab) {
        if (state.value.operation !is FlashOperationUi.Idle) return
        _state.update { it.copy(tab = tab) }
    }

    fun dismissMessage(id: Long) {
        _state.update { current ->
            if (current.message?.id == id) current.copy(message = null) else current
        }
    }

    fun flashAnother() {
        val previousDriveId = state.value.selectedDriveId
        clearSelectedImage()
        _state.update { it.copy(operation = FlashOperationUi.Idle, tab = AppTab.CREATE) }
        refreshDrives(preferredDeviceId = previousDriveId)
    }

    fun backToSetupFromResult() {
        when (state.value.operation) {
            is FlashOperationUi.Succeeded -> flashAnother()
            is FlashOperationUi.Failed -> {
                _state.update { it.copy(operation = FlashOperationUi.Idle, tab = AppTab.CREATE) }
                refreshDrives(preferredDeviceId = state.value.selectedDriveId)
            }
            else -> Unit
        }
    }

    fun showActivityFromResult() {
        if (state.value.operation is FlashOperationUi.Idle) return
        val previousDriveId = state.value.selectedDriveId
        clearSelectedImage()
        _state.update { it.copy(operation = FlashOperationUi.Idle, tab = AppTab.ACTIVITY) }
        refreshDrives(preferredDeviceId = previousDriveId)
    }

    private fun clearSelectedImage() {
        imageJob?.cancel()
        checksumJob?.cancel()
        checksumJob = null
        selectedImageUri = null
        _state.update { it.copy(image = null, isLoadingImage = false, checksum = ChecksumUi.None) }
    }

    // ---------------------------------------------------------------------------------------------
    // Activity log
    // ---------------------------------------------------------------------------------------------

    fun clearLogs() {
        if (isFlashing()) return
        _state.update { it.copy(logs = emptyList()) }
        showMessage("Activity log cleared.")
    }

    fun exportLog(uri: Uri) {
        val entries = state.value.logs
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = getApplication<Application>().contentResolver.openOutputStream(uri, "w")
                        ?: throw IOException("The document provider didn't open the file for writing.")
                    stream.bufferedWriter(Charsets.UTF_8).use { writer -> writer.write(formatLog(entries)) }
                }
            }
            if (result.isSuccess) {
                showMessage("Activity log saved.")
            } else {
                val error = result.exceptionOrNull()
                addLog(LogLevel.ERROR, "Couldn't save the activity log: ${error?.message ?: "unknown error"}")
                showMessage("Couldn't save the activity log.")
            }
        }
    }

    private fun formatLog(entries: List<LogEntry>): String = buildString {
        appendLine("PowerBoot activity log")
        appendLine("Exported: ${logTimeFormatter.format(Instant.now())}")
        appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
        appendLine()
        if (entries.isEmpty()) {
            appendLine("(no entries)")
        } else {
            for (entry in entries) {
                val time = logTimeFormatter.format(Instant.ofEpochMilli(entry.timestampMillis))
                appendLine("$time  ${entry.level.name.padEnd(7)}  ${entry.message}")
            }
        }
    }

    private fun addLog(level: LogLevel, message: String) {
        val entry = LogEntry(
            id = logIds.incrementAndGet(),
            timestampMillis = System.currentTimeMillis(),
            level = level,
            message = message,
        )
        Log.println(level.toAndroidPriority(), "PowerBoot", message)
        _state.update { current ->
            val next = current.logs + entry
            current.copy(logs = if (next.size > 600) next.takeLast(600) else next)
        }
    }

    private fun LogLevel.toAndroidPriority(): Int = when (this) {
        LogLevel.INFO -> Log.INFO
        LogLevel.SUCCESS -> Log.INFO
        LogLevel.WARN -> Log.WARN
        LogLevel.ERROR -> Log.ERROR
    }

    private fun showMessage(text: String) {
        _state.update { it.copy(message = UiMessage(messageIds.incrementAndGet(), text)) }
    }

    private fun updateDrive(deviceId: Int, transform: (DriveUi) -> DriveUi) {
        _state.update { current ->
            current.copy(drives = current.drives.map { drive -> if (drive.deviceId == deviceId) transform(drive) else drive })
        }
    }

    override fun onCleared() {
        cancelRequested.set(true)
        refreshJob?.cancel()
        imageJob?.cancel()
        checksumJob?.cancel()
        usbRepo.unregisterReceiver(permissionReceiver)
        usbRepo.unregisterReceiver(usbEventReceiver)
        super.onCleared()
    }
}
