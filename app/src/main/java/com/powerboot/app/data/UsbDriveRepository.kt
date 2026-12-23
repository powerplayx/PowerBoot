package com.powerboot.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat

data class UsbDriveDescriptor(
    val deviceId: Int,
    val deviceName: String,
    val displayName: String,
    val vendorName: String?,
    val productName: String?,
    val vendorId: Int,
    val productId: Int,
    val hasPermission: Boolean,
)

data class UsbEndpoints(val usbInterface: UsbInterface, val inEndpoint: UsbEndpoint, val outEndpoint: UsbEndpoint)

/**
 * Android-side USB plumbing: discovery, permission broadcasts and opening a probed drive.
 * Protocol work lives in [MassStorageBlockDevice] and the pure core package.
 */
class UsbDriveRepository(private val context: Context) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager

    val supportsUsbHost: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    fun listDrives(): List<UsbDriveDescriptor> =
        usbManager.deviceList.values
            .mapNotNull { device -> descriptorFor(device) }
            .sortedWith(compareBy({ it.displayName.lowercase() }, { it.deviceId }))

    fun descriptorFor(device: UsbDevice): UsbDriveDescriptor? {
        findBulkOnlyEndpoints(device) ?: return null
        val product = device.productName?.trim().orEmpty()
        val manufacturer = device.manufacturerName?.trim().orEmpty()
        val display = product.ifBlank { manufacturer }.ifBlank {
            "USB mass-storage drive"
        }
        return UsbDriveDescriptor(
            deviceId = device.deviceId,
            deviceName = device.deviceName,
            displayName = display,
            vendorName = manufacturer.ifBlank { null },
            productName = product.ifBlank { null },
            vendorId = device.vendorId,
            productId = device.productId,
            hasPermission = hasPermission(device),
        )
    }

    fun findDevice(deviceId: Int): UsbDevice? =
        usbManager.deviceList.values.firstOrNull { it.deviceId == deviceId }

    fun hasPermission(device: UsbDevice): Boolean = usbManager.hasPermission(device)

    fun supports(device: UsbDevice): Boolean = findBulkOnlyEndpoints(device) != null

    /**
     * Requests USB access. The system result is delivered to the receiver registered for
     * [permissionAction] in this package. Returns false when there is no supported interface.
     */
    fun requestPermission(device: UsbDevice, permissionAction: String): Boolean {
        if (!supports(device)) return false
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = Intent(permissionAction).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(context, device.deviceId, intent, flags)
        usbManager.requestPermission(device, pendingIntent)
        return true
    }

    /**
     * Opens the USB device and claims its mass-storage interface (detaching any kernel driver),
     * probes it with SCSI commands and returns a ready-to-write block device. The caller owns the
     * returned object and must close it.
     */
    fun openForFlashing(device: UsbDevice): MassStorageBlockDevice =
        MassStorageBlockDevice.open(usbManager, device)

    fun registerUsbReceiver(receiver: BroadcastReceiver, filter: IntentFilter) {
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun unregisterReceiver(receiver: BroadcastReceiver) {
        runCatching { context.unregisterReceiver(receiver) }
    }

    companion object {
        fun usbEventsFilter(): IntentFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }

        fun permissionFilter(action: String): IntentFilter = IntentFilter(action)

        fun extractDevice(intent: Intent): UsbDevice? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }

        /**
         * Finds an interface using the SCSI transparent command set over Bulk-Only Transport
         * (class 8, subclass 6, protocol 0x50) with one bulk IN and one bulk OUT endpoint.
         */
        fun findBulkOnlyEndpoints(device: UsbDevice): UsbEndpoints? {
            for (index in 0 until device.interfaceCount) {
                val usbInterface = device.getInterface(index)
                if (usbInterface.interfaceClass != UsbConstants.USB_CLASS_MASS_STORAGE ||
                    usbInterface.interfaceSubclass != 6 ||
                    usbInterface.interfaceProtocol != 0x50
                ) {
                    continue
                }
                var inEndpoint: UsbEndpoint? = null
                var outEndpoint: UsbEndpoint? = null
                for (endpointIndex in 0 until usbInterface.endpointCount) {
                    val endpoint = usbInterface.getEndpoint(endpointIndex)
                    if (endpoint.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                    if (endpoint.direction == UsbConstants.USB_DIR_IN) {
                        if (inEndpoint == null) inEndpoint = endpoint
                    } else if (endpoint.direction == UsbConstants.USB_DIR_OUT) {
                        if (outEndpoint == null) outEndpoint = endpoint
                    }
                }
                if (inEndpoint != null && outEndpoint != null) {
                    return UsbEndpoints(usbInterface, inEndpoint, outEndpoint)
                }
            }
            return null
        }
    }
}

