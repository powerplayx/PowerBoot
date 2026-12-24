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
import com.powerboot.app.core.BootNetworkAddresses
import com.powerboot.app.core.NetworkBootServer
import com.powerboot.app.core.VerificationException
import com.powerboot.app.core.VentoyFit
import com.powerboot.app.core.VentoyInstallResult
import com.powerboot.app.core.VentoyInstaller
import com.powerboot.app.core.VentoyIsoSource
import com.powerboot.app.core.VentoyPartitionStyle
import com.powerboot.app.core.VentoyProgress
import com.powerboot.app.core.VentoyStage
import com.powerboot.app.data.DriveProbe
import com.powerboot.app.data.ContentBootFileSource
import com.powerboot.app.data.ImageRepository
import com.powerboot.app.data.MassStorageBlockDevice
import com.powerboot.app.data.PhoneUsbGadgetManager
import com.powerboot.app.data.PhoneUsbStartResult
import com.powerboot.app.data.PhoneUsbStopResult
import com.powerboot.app.data.PhoneUsbSupport
import com.powerboot.app.data.UsbDriveRepository
import com.powerboot.app.data.UsbMassStorageException
import com.powerboot.app.data.UsbPermissionMissingException
import com.powerboot.app.data.VentoyAssets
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
    private val ventoyInstaller = VentoyInstaller()
    private val phoneUsbGadget = PhoneUsbGadgetManager(application)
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
    private var networkBootServer: NetworkBootServer? = null
    private var directBootJob: Job? = null
    private var stopDirectBootJob: Job? = null
    private val refreshMutex = Mutex()
    private val cancelRequested = AtomicBoolean(false)
    private val logIds = AtomicLong(0L)
    private val messageIds = AtomicLong(0L)
    private var selectedImageUri: Uri? = null
    private var pendingPermissionDeviceId: Int? = null
    private var flashStartedAtNanos: Long = 0L

    @Volatile
    private var lastStageLogged: FlashStage? = null

    @Volatile
    private var lastVentoyStageLogged: VentoyStage? = null

    @Volatile
    private var lastVentoyIsoLogged: Int = -1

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

    private fun isFlashing(): Boolean = state.value.isRunning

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

    fun setMode(mode: FlashMode) {
        if (state.value.operation !is FlashOperationUi.Idle || state.value.mode == mode ||
            state.value.isStartingDirectBoot
        ) {
            return
        }
        _state.update { it.copy(mode = mode) }
        addLog(
            LogLevel.INFO,
            when (mode) {
                FlashMode.SINGLE_IMAGE -> "Write mode: Single image (raw image / hybrid ISO write)."
                FlashMode.VENTOY -> "Write mode: Ventoy multi-ISO (Ventoy ${VentoyAssets.VERSION})."
                FlashMode.PHONE_USB -> "Boot source: Phone USB drive (root-only USB gadget, experimental)."
                FlashMode.NETWORK_BOOT -> "Boot source: Network boot (HTTP + iPXE, experimental)."
            },
        )
        if (mode == FlashMode.NETWORK_BOOT) refreshNetworkAddresses()
    }

    // ---------------------------------------------------------------------------------------------
    // Direct-from-phone boot modes (experimental): root USB gadget and network boot server
    // ---------------------------------------------------------------------------------------------

    fun refreshNetworkAddresses() {
        if (state.value.mode != FlashMode.NETWORK_BOOT || state.value.operation !is FlashOperationUi.Idle) return
        viewModelScope.launch {
            val addresses = withContext(Dispatchers.IO) { BootNetworkAddresses.localIpv4Addresses() }
            if (state.value.mode == FlashMode.NETWORK_BOOT) {
                _state.update { it.copy(networkAddresses = addresses) }
            }
        }
    }

    fun onDirectBootFileSelected(uri: Uri) {
        val snapshot = state.value
        if (snapshot.operation !is FlashOperationUi.Idle || !snapshot.mode.isDirectFromPhone || snapshot.isStartingDirectBoot) return
        _state.update { it.copy(isLoadingDirectBootFile = true) }
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                imageRepo.persistReadPermission(uri)
                runCatching { imageRepo.describeDocument(uri) }
            }
            val current = state.value
            if (!current.mode.isDirectFromPhone || current.operation !is FlashOperationUi.Idle) {
                _state.update { it.copy(isLoadingDirectBootFile = false) }
                return@launch
            }
            val document = info.getOrNull()
            if (document == null) {
                val error = info.exceptionOrNull()?.message ?: "The provider didn't report the file's details."
                _state.update { it.copy(isLoadingDirectBootFile = false) }
                showMessage("Couldn't read the selected file.")
                addLog(LogLevel.ERROR, "Couldn't read the file for ${current.mode.title}: $error")
                return@launch
            }
            val lowerName = document.name.lowercase(Locale.ROOT)
            if (!lowerName.endsWith(".iso") && !lowerName.endsWith(".img")) {
                _state.update { it.copy(isLoadingDirectBootFile = false) }
                showMessage("Choose an .iso or .img file for this mode.")
                addLog(LogLevel.WARN, "Skipped ${document.name}: ${current.mode.title} accepts .iso or .img files only.")
                return@launch
            }
            if (document.sizeBytes <= 0L) {
                _state.update { it.copy(isLoadingDirectBootFile = false) }
                showMessage("The selected file is empty.")
                addLog(LogLevel.WARN, "Skipped ${document.name}: the file is empty.")
                return@launch
            }
            _state.update {
                it.copy(
                    directBootFile = DirectBootFileUi(uri.toString(), document.name, document.sizeBytes),
                    isLoadingDirectBootFile = false,
                )
            }
            addLog(
                LogLevel.INFO,
                "Selected ${document.name} (${Formatters.bytes(document.sizeBytes)}) for ${current.mode.title}.",
            )
        }
    }

    fun clearDirectBootFile() {
        if (state.value.operation !is FlashOperationUi.Idle || state.value.isStartingDirectBoot) return
        val removed = state.value.directBootFile ?: return
        _state.update { it.copy(directBootFile = null) }
        addLog(LogLevel.INFO, "Removed ${removed.name} from the ${state.value.mode.title} file selection.")
    }

    fun checkPhoneUsbSupport() {
        val snapshot = state.value
        if (snapshot.mode != FlashMode.PHONE_USB || snapshot.operation !is FlashOperationUi.Idle ||
            snapshot.isStartingDirectBoot || snapshot.phoneUsbCheck is PhoneUsbCheckUi.Checking
        ) {
            return
        }
        _state.update { it.copy(phoneUsbCheck = PhoneUsbCheckUi.Checking) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { phoneUsbGadget.checkSupport() }.getOrElse {
                    PhoneUsbSupport.Unsupported("USB gadget check failed", it.message)
                }
            }
            _state.update { it.copy(phoneUsbCheck = PhoneUsbCheckUi.Done(result)) }
            when (result) {
                is PhoneUsbSupport.Supported -> addLog(
                    LogLevel.SUCCESS,
                    "Phone USB support ready: ${result.capabilities.udc}, ConfigFS mass storage" +
                        if (result.capabilities.hasFunctionFs) " and FunctionFS are available." else " is available.",
                )
                is PhoneUsbSupport.Unsupported -> addLog(
                    LogLevel.WARN,
                    "Phone USB drive isn't available: ${result.reason}. ${result.detail.orEmpty()}",
                )
            }
        }
    }

    fun startDirectBoot() {
        val snapshot = state.value
        if (snapshot.operation !is FlashOperationUi.Idle || !snapshot.mode.isDirectFromPhone || snapshot.isStartingDirectBoot) return
        val blocker = directBootBlocker(snapshot)
        if (blocker != null) {
            showMessage(blocker)
            return
        }
        val file = snapshot.directBootFile ?: return
        _state.update { it.copy(isStartingDirectBoot = true) }
        when (snapshot.mode) {
            FlashMode.PHONE_USB -> startPhoneUsb(file)
            FlashMode.NETWORK_BOOT -> startNetworkBoot(file)
            else -> {
                _state.update { it.copy(isStartingDirectBoot = false) }
            }
        }
    }

    private fun startPhoneUsb(file: DirectBootFileUi) {
        directBootJob = viewModelScope.launch {
            val uri = Uri.parse(file.uriString)
            val result = withContext(Dispatchers.IO) {
                phoneUsbGadget.start(uri, file.name, cdrom = file.isIso)
            }
            when (result) {
                is PhoneUsbStartResult.Started -> {
                    _state.update {
                        it.copy(
                            isStartingDirectBoot = false,
                            operation = FlashOperationUi.ActivePhoneUsb(
                                fileName = result.fileName,
                                fileSizeBytes = file.sizeBytes,
                                cdrom = result.cdrom,
                                gadgetPath = result.gadgetPath,
                                udc = result.udc,
                            ),
                        )
                    }
                    addLog(
                        LogLevel.SUCCESS,
                        "Phone USB drive active: ${file.name} (${Formatters.bytes(file.sizeBytes)}) as " +
                            (if (result.cdrom) "virtual USB CD-ROM" else "virtual USB disk") + " on ${result.udc}.",
                    )
                }
                is PhoneUsbStartResult.Failed -> {
                    _state.update { it.copy(isStartingDirectBoot = false) }
                    addLog(
                        LogLevel.ERROR,
                        "Phone USB drive couldn't start: ${result.message}. ${result.detail.orEmpty()}",
                    )
                    showMessage(result.message)
                }
            }
        }
    }

    private fun startNetworkBoot(file: DirectBootFileUi) {
        directBootJob = viewModelScope.launch {
            val addresses = withContext(Dispatchers.IO) { BootNetworkAddresses.localIpv4Addresses() }
            if (addresses.isEmpty()) {
                _state.update { it.copy(isStartingDirectBoot = false, networkAddresses = emptyList()) }
                showMessage("Connect the phone to Wi-Fi or turn on a Wi-Fi hotspot first.")
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val assets = loadIpxeAssets()
                    val source = ContentBootFileSource(
                        resolver = getApplication<Application>().contentResolver,
                        uri = Uri.parse(file.uriString),
                        name = file.name,
                        sizeBytes = file.sizeBytes,
                    )
                    val server = NetworkBootServer(source, assetLoader = { path -> assets[path] })
                    val port = server.start()
                    server to port
                }
            }
            val started = result.getOrNull()
            if (started == null) {
                val error = result.exceptionOrNull()
                _state.update { it.copy(isStartingDirectBoot = false, networkAddresses = addresses) }
                val detail = error?.message ?: error?.javaClass?.simpleName ?: "unknown error"
                addLog(LogLevel.ERROR, "Couldn't start the network boot server: $detail")
                showMessage("Couldn't start the network boot server. See the activity log.")
            } else {
                val (server, port) = started
                networkBootServer = server
                _state.update {
                    it.copy(
                        isStartingDirectBoot = false,
                        networkAddresses = addresses,
                        operation = FlashOperationUi.ActiveNetworkBoot(
                            fileName = file.name,
                            fileSizeBytes = file.sizeBytes,
                            addresses = addresses,
                            port = port,
                        ),
                    )
                }
                addLog(
                    LogLevel.SUCCESS,
                    "Network boot server started on port $port (${addresses.joinToString(", ")}), " +
                        "serving ${file.name} (${Formatters.bytes(file.sizeBytes)}) over HTTP/iPXE.",
                )
            }
        }
    }

    private fun loadIpxeAssets(): Map<String, ByteArray> {
        val assets = getApplication<Application>().assets
        return NetworkBootServer.ASSET_ROUTES.values.distinct().associateWith { path ->
            assets.open("ipxe/$path").use { it.readBytes() }
        }
    }

    fun stopDirectBoot() {
        val operation = state.value.operation
        if (operation !is FlashOperationUi.ActivePhoneUsb && operation !is FlashOperationUi.ActiveNetworkBoot) return
        if (stopDirectBootJob?.isActive == true) return
        stopDirectBootJob = viewModelScope.launch {
            when (operation) {
                is FlashOperationUi.ActiveNetworkBoot -> {
                    withContext(Dispatchers.IO) { networkBootServer?.stop() }
                    networkBootServer = null
                    _state.update { it.copy(operation = FlashOperationUi.Idle) }
                    addLog(LogLevel.INFO, "Network boot server stopped.")
                    showMessage("Network boot stopped.")
                }
                is FlashOperationUi.ActivePhoneUsb -> {
                    val result = withContext(Dispatchers.IO) { phoneUsbGadget.stop() }
                    _state.update { it.copy(operation = FlashOperationUi.Idle) }
                    when (result) {
                        PhoneUsbStopResult.Stopped -> {
                            addLog(LogLevel.INFO, "Phone USB drive stopped; normal USB functions requested.")
                            showMessage("Phone USB drive stopped.")
                        }
                        is PhoneUsbStopResult.Failed -> {
                            addLog(LogLevel.ERROR, "${result.message}. ${result.detail.orEmpty()}")
                            showMessage("Phone USB stopped with a warning. See the activity log or reboot if USB is missing.")
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    fun setVentoyStyle(style: VentoyPartitionStyle) {
        if (state.value.operation !is FlashOperationUi.Idle || state.value.ventoyStyle == style) return
        _state.update { it.copy(ventoyStyle = style) }
        addLog(LogLevel.INFO, "Ventoy partition style: ${style.title}.")
    }

    /**
     * Adds documents chosen with OpenMultipleDocuments to the queue that will be written into
     * the Ventoy data partition. Only .iso files with a known, non-zero size are accepted.
     */
    fun addVentoyIsos(uris: List<Uri>) {
        if (state.value.operation !is FlashOperationUi.Idle || uris.isEmpty()) return
        viewModelScope.launch {
            val existing = state.value.ventoyIsos.map { it.uriString }.toMutableSet()
            val added = mutableListOf<VentoyIsoUi>()
            for (uri in uris) {
                val key = uri.toString()
                if (!existing.add(key)) continue
                imageRepo.persistReadPermission(uri)
                val info = withContext(Dispatchers.IO) {
                    runCatching { imageRepo.describeDocument(uri) }.getOrNull()
                }
                if (info == null) {
                    addLog(LogLevel.WARN, "Couldn't read the selected document $key; it was skipped.")
                    continue
                }
                if (!info.name.endsWith(".iso", ignoreCase = true)) {
                    addLog(LogLevel.WARN, "Skipped ${info.name}: Ventoy multi-ISO mode copies .iso files only.")
                    continue
                }
                if (info.sizeBytes <= 0L) {
                    addLog(LogLevel.WARN, "Skipped ${info.name}: the file is empty.")
                    continue
                }
                added += VentoyIsoUi(uriString = key, name = info.name, sizeBytes = info.sizeBytes)
            }
            if (added.isEmpty()) {
                showMessage("No new .iso files were added. See the activity log for why.")
                return@launch
            }
            _state.update { current -> current.copy(ventoyIsos = current.ventoyIsos + added) }
            val queued = state.value.ventoyIsos
            addLog(
                LogLevel.INFO,
                "Added ${added.size} ISO file(s) (${Formatters.bytes(added.sumOf { it.sizeBytes })}). " +
                    "${queued.size} queued for the Ventoy partition (${Formatters.bytes(queued.sumOf { it.sizeBytes })}).",
            )
            val blocker = setupBlocker(state.value)
            if (blocker != null && state.value.selectedDrive?.isReady == true) showMessage(blocker)
        }
    }

    fun removeVentoyIso(uriString: String) {
        if (state.value.operation !is FlashOperationUi.Idle) return
        val iso = state.value.ventoyIsos.firstOrNull { it.uriString == uriString } ?: return
        _state.update { current ->
            current.copy(ventoyIsos = current.ventoyIsos.filterNot { it.uriString == uriString })
        }
        addLog(LogLevel.INFO, "Removed ${iso.name} from the Ventoy ISO queue.")
    }

    // ---------------------------------------------------------------------------------------------
    // Flashing
    // ---------------------------------------------------------------------------------------------

    fun startFlash() {
        val snapshot = state.value
        if (snapshot.operation !is FlashOperationUi.Idle) return
        if (snapshot.mode.isDirectFromPhone) return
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
        val probe = drive.probe ?: return
        val device = usbDevices[drive.deviceId] ?: run {
            showMessage("The selected drive is no longer connected. Scan again.")
            return
        }
        if (snapshot.mode == FlashMode.VENTOY) {
            startVentoyInstall(snapshot, drive, probe, device)
            return
        }
        val image = snapshot.image ?: return
        val uri = selectedImageUri ?: return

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

    private fun startVentoyInstall(
        snapshot: PowerBootUiState,
        drive: DriveUi,
        probe: DriveProbe,
        device: UsbDevice,
    ) {
        val style = snapshot.ventoyStyle
        val fit = VentoyInstaller.fit(probe.capacityBytes, probe.blockSize, style)
        if (fit !is VentoyFit.Ready) {
            showMessage((fit as VentoyFit.NotReady).reason)
            return
        }
        val layout = fit.layout
        val queuedIsos = snapshot.ventoyIsos
        val isoSources = queuedIsos.map { iso ->
            val uri = Uri.parse(iso.uriString)
            VentoyIsoSource(iso.name, iso.sizeBytes) { imageRepo.openSource(uri) }
        }
        checksumJob?.cancel()
        checksumJob = null
        cancelRequested.set(false)
        flashStartedAtNanos = System.nanoTime()
        lastVentoyStageLogged = VentoyStage.PREPARING
        lastVentoyIsoLogged = -1
        _state.update { current ->
            current.copy(
                tab = AppTab.CREATE,
                operation = FlashOperationUi.RunningVentoy(
                    driveName = drive.displayName,
                    driveCapacityBytes = probe.capacityBytes,
                    partitionStyle = style,
                    stage = VentoyStage.PREPARING,
                    overallFraction = 0f,
                    stageDoneBytes = 0L,
                    stageTotalBytes = 1L,
                    speedBytesPerSecond = 0L,
                    etaSeconds = null,
                    elapsedMillis = 0L,
                    isCancelling = false,
                    dataPartitionBytes = layout.part1SectorCount * VentoyInstaller.SECTOR_SIZE,
                    efiPartitionBytes = layout.part2SectorCount * VentoyInstaller.SECTOR_SIZE,
                    isoCount = queuedIsos.size,
                ),
                checksum = if (current.checksum is ChecksumUi.Computing) ChecksumUi.None else current.checksum,
            )
        }
        addLog(
            LogLevel.INFO,
            "Ventoy install started: Ventoy ${VentoyAssets.VERSION}, ${style.title}, " +
                "data partition ${Formatters.bytes(layout.part1SectorCount * VentoyInstaller.SECTOR_SIZE)} (exFAT), " +
                "VTOYEFI ${Formatters.bytes(layout.part2SectorCount * VentoyInstaller.SECTOR_SIZE)} → " +
                "${drive.displayName} (${Formatters.bytes(probe.capacityBytes)}). " +
                if (queuedIsos.isEmpty()) {
                    "No ISO files selected; the Ventoy partition will be empty."
                } else {
                    "${queuedIsos.size} ISO file(s), ${Formatters.bytes(queuedIsos.sumOf { it.sizeBytes })}, " +
                        "will be copied into the Ventoy partition after VTOYEFI is written."
                },
        )

        flashJob = viewModelScope.launch {
            val installScope = this
            var openedDevice: MassStorageBlockDevice? = null
            try {
                val payload = withContext(Dispatchers.IO) {
                    VentoyAssets.load(getApplication<Application>().assets)
                }
                if (!installScope.isActive) return@launch
                addLog(LogLevel.INFO, "Bundled Ventoy ${payload.version} files passed SHA-256 verification.")
                val result: VentoyInstallResult = withContext(Dispatchers.IO) {
                    val opened = usbRepo.openForFlashing(device)
                    openedDevice = opened
                    opened.use { block ->
                        ventoyInstaller.install(
                            device = block,
                            bootImg = payload.bootImg,
                            coreImg = payload.coreImg,
                            ventoyDiskImg = payload.ventoyDiskImg,
                            style = style,
                            isoSources = isoSources,
                            isCancelled = { cancelRequested.get() || !installScope.isActive },
                            onProgress = ::onVentoyProgress,
                        )
                    }
                }
                if (!installScope.isActive) return@launch
                handleVentoySuccess(result, drive, probe)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!installScope.isActive) return@launch
                handleVentoyFailure(e, drive, style)
            } finally {
                runCatching { openedDevice?.close() }
                cancelRequested.set(false)
            }
        }
    }

    private fun onVentoyProgress(progress: VentoyProgress) {
        val elapsedMillis = ((System.nanoTime() - flashStartedAtNanos).coerceAtLeast(0L)) / 1_000_000L
        if (progress.stage != lastVentoyStageLogged) {
            lastVentoyStageLogged = progress.stage
            when (progress.stage) {
                VentoyStage.PREPARING -> Unit
                VentoyStage.PARTITION_TABLE -> addLog(LogLevel.INFO, "Ventoy: writing partition table and boot code…")
                VentoyStage.BOOTLOADER -> addLog(LogLevel.INFO, "Ventoy: installing the GRUB core image…")
                VentoyStage.DATA_PARTITION -> addLog(LogLevel.INFO, "Ventoy: formatting the exFAT data partition (label Ventoy)…")
                VentoyStage.EFI_PARTITION -> addLog(LogLevel.INFO, "Ventoy: writing the 32 MB VTOYEFI boot partition…")
                VentoyStage.COPYING_ISOS -> addLog(LogLevel.INFO, "Ventoy: copying selected ISO files into the exFAT data partition…")
                VentoyStage.VERIFY -> addLog(LogLevel.INFO, "Ventoy: syncing and verifying the written sectors…")
            }
        }
        if (progress.stage == VentoyStage.COPYING_ISOS && progress.fileIndex > 0 && progress.fileIndex != lastVentoyIsoLogged) {
            lastVentoyIsoLogged = progress.fileIndex
            addLog(
                LogLevel.INFO,
                "Ventoy: copying ${progress.currentFileName ?: "ISO file"} (${progress.fileIndex}/${progress.fileCount})…",
            )
        }
        _state.update { current ->
            val running = current.operation as? FlashOperationUi.RunningVentoy ?: return@update current
            current.copy(
                operation = running.copy(
                    stage = progress.stage,
                    overallFraction = progress.overallFraction,
                    stageDoneBytes = progress.stageDoneBytes,
                    stageTotalBytes = progress.stageTotalBytes,
                    speedBytesPerSecond = progress.speedBytesPerSecond,
                    etaSeconds = progress.etaSeconds,
                    elapsedMillis = elapsedMillis,
                    isoName = progress.currentFileName ?: running.isoName,
                    isoIndex = if (progress.fileIndex > 0) progress.fileIndex else running.isoIndex,
                    isoCount = if (progress.fileCount > 0) progress.fileCount else running.isoCount,
                ),
            )
        }
    }

    private fun handleVentoySuccess(result: VentoyInstallResult, drive: DriveUi, probe: DriveProbe) {
        _state.update {
            it.copy(
                operation = FlashOperationUi.SucceededVentoy(
                    driveName = drive.displayName,
                    driveCapacityBytes = probe.capacityBytes,
                    partitionStyle = result.style,
                    dataPartitionBytes = result.dataPartitionBytes,
                    efiPartitionBytes = result.efiPartitionBytes,
                    ventoyVersion = VentoyAssets.VERSION,
                    durationMillis = result.durationMillis,
                    averageBytesPerSecond = result.averageBytesPerSecond,
                    copiedIsoFiles = result.copiedIsoFiles,
                ),
            )
        }
        val copiedLog = if (result.copiedIsoFiles.isEmpty()) {
            "No ISO files were copied; the Ventoy partition is empty."
        } else {
            "${result.copiedIsoFiles.size} ISO file(s) copied (${Formatters.bytes(result.copiedIsoFiles.sumOf { it.sizeBytes })}): " +
                result.copiedIsoFiles.joinToString(", ") { it.name } + "."
        }
        addLog(
            LogLevel.SUCCESS,
            "Ventoy drive ready: Ventoy ${VentoyAssets.VERSION}, ${result.style.title}, data partition " +
                "${Formatters.bytes(result.dataPartitionBytes)} (exFAT), VTOYEFI ${Formatters.bytes(result.efiPartitionBytes)}. " +
                "Completed in ${Formatters.duration(result.durationMillis)} at ${Formatters.speed(result.averageBytesPerSecond)}; " +
                "written sectors verified. $copiedLog",
        )
    }

    private fun handleVentoyFailure(error: Throwable, drive: DriveUi, style: VentoyPartitionStyle) {
        val failure: FlashOperationUi.FailedVentoy = when (error) {
            is FlashCancelledException -> FlashOperationUi.FailedVentoy(
                driveName = drive.displayName,
                partitionStyle = style,
                title = "Ventoy install stopped",
                message = "The install was stopped before it finished. The drive may be partially overwritten and " +
                    "isn't ready to use. Reconnect it and install Ventoy again before booting from it.",
                cancelledByUser = true,
            )

            is UsbMassStorageException -> {
                val title = when (error.sense?.key) {
                    0x7 -> "Drive is write-protected"
                    0x2, 0x3 -> "Drive error"
                    else -> "Ventoy install couldn't finish"
                }
                val hint = when (error.sense?.key) {
                    0x7 -> "Remove the write protection or use a different drive."
                    0x3 -> "The drive reported a medium error and may be failing. Try another drive."
                    else -> ""
                }
                FlashOperationUi.FailedVentoy(
                    driveName = drive.displayName,
                    partitionStyle = style,
                    title = title,
                    message = listOfNotNull(error.message, hint.takeIf { it.isNotBlank() }).joinToString(" "),
                    cancelledByUser = false,
                )
            }

            is FlashException -> FlashOperationUi.FailedVentoy(
                driveName = drive.displayName,
                partitionStyle = style,
                title = "Ventoy install failed",
                message = error.message ?: "The Ventoy layout could not be written.",
                cancelledByUser = false,
                technicalDetail = error.cause?.message,
            )

            else -> FlashOperationUi.FailedVentoy(
                driveName = drive.displayName,
                partitionStyle = style,
                title = "Ventoy install couldn't finish",
                message = error.message?.takeIf { it.isNotBlank() }
                    ?: "An unexpected error interrupted the install. Reconnect the drive and try again.",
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
        val activeOperation = state.value.operation
        val alreadyCancelling = when (activeOperation) {
            is FlashOperationUi.Running -> activeOperation.isCancelling
            is FlashOperationUi.RunningVentoy -> activeOperation.isCancelling
            else -> return
        }
        if (alreadyCancelling) return
        cancelRequested.set(true)
        _state.update { current ->
            when (val active = current.operation) {
                is FlashOperationUi.Running -> current.copy(operation = active.copy(isCancelling = true))
                is FlashOperationUi.RunningVentoy -> current.copy(operation = active.copy(isCancelling = true))
                else -> current
            }
        }
        addLog(LogLevel.WARN, "Stop requested. Finishing the current write, then syncing the drive…")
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
            is FlashOperationUi.Succeeded, is FlashOperationUi.SucceededVentoy -> flashAnother()
            is FlashOperationUi.Failed, is FlashOperationUi.FailedVentoy -> {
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
        _state.update {
            it.copy(
                image = null,
                isLoadingImage = false,
                checksum = ChecksumUi.None,
                ventoyIsos = emptyList(),
            )
        }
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
        directBootJob?.cancel()
        stopDirectBootJob?.cancel()
        runCatching { networkBootServer?.stop() }
        networkBootServer = null
        runCatching { phoneUsbGadget.stop() }
        usbRepo.unregisterReceiver(permissionReceiver)
        usbRepo.unregisterReceiver(usbEventReceiver)
        super.onCleared()
    }
}
