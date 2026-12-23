package com.powerboot.app.data

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.powerboot.app.core.BlockDevice
import com.powerboot.app.core.Csw
import com.powerboot.app.core.InquiryInfo
import com.powerboot.app.core.ScsiBotProtocol
import com.powerboot.app.core.ScsiCommands
import com.powerboot.app.core.SenseInfo
import java.io.IOException

data class DriveProbe(
    val scsiVendor: String,
    val scsiProduct: String,
    val scsiRevision: String,
    val capacityBytes: Long,
    val blockSize: Int,
    val removable: Boolean,
    val peripheralDeviceType: Int,
) {
    val displayName: String
        get() = scsiProduct.ifBlank { scsiVendor.ifBlank { "USB mass-storage drive" } }
}

class UsbPermissionMissingException : IOException("USB access hasn't been granted for this drive.")

class UsbMassStorageException(
    message: String,
    cause: Throwable? = null,
    val sense: SenseInfo? = null,
) : IOException(message, cause)

private class UsbBotTransportException(message: String) : IOException(message)

/**
 * A USB mass-storage drive driven through SCSI transparent commands over Bulk-Only Transport.
 * No root access, native library or filesystem mount is required.
 */
class MassStorageBlockDevice private constructor(
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val transport: BulkOnlyTransport,
    private val maxBlocksPerCommand: Int = 2048,
) : BlockDevice {

    private var probe: DriveProbe? = null
    private var closed = false

    val info: DriveProbe
        get() = probe ?: error("Drive hasn't been probed")

    override val capacityBytes: Long
        get() = info.capacityBytes

    override val blockSize: Int
        get() = info.blockSize

    override fun write(byteOffset: Long, data: ByteArray, offset: Int, length: Int) {
        checkRange(byteOffset, data.size, offset, length)
        var lba = byteOffset / blockSize
        var remainingBlocks = length / blockSize
        var dataOffset = offset
        while (remainingBlocks > 0) {
            val blocks = minOf(remainingBlocks, maxBlocksPerCommand)
            val byteCount = blocks * blockSize
            val cdb = if (lba <= 0xFFFFFFFFL) {
                ScsiCommands.write10(lba, blocks)
            } else {
                ScsiCommands.write16(lba, blocks)
            }
            runCommand(
                cdb = cdb,
                dataOut = data,
                dataOutOffset = dataOffset,
                dataOutLength = byteCount,
                retries = 1,
            )
            lba += blocks
            remainingBlocks -= blocks
            dataOffset += byteCount
        }
    }

    override fun read(byteOffset: Long, data: ByteArray, offset: Int, length: Int) {
        checkRange(byteOffset, data.size, offset, length)
        var lba = byteOffset / blockSize
        var remainingBlocks = length / blockSize
        var dataOffset = offset
        while (remainingBlocks > 0) {
            val blocks = minOf(remainingBlocks, maxBlocksPerCommand)
            val byteCount = blocks * blockSize
            val cdb = if (lba <= 0xFFFFFFFFL) {
                ScsiCommands.read10(lba, blocks)
            } else {
                ScsiCommands.read16(lba, blocks)
            }
            runCommand(
                cdb = cdb,
                dataIn = data,
                dataInOffset = dataOffset,
                dataInLength = byteCount,
                retries = 1,
            )
            lba += blocks
            remainingBlocks -= blocks
            dataOffset += byteCount
        }
    }

    override fun flush() {
        ensureOpen()
        try {
            runCommand(ScsiCommands.synchronizeCache10(), retries = 1)
        } catch (e: UsbMassStorageException) {
            // Some inexpensive bridges don't implement SYNCHRONIZE CACHE and answer ILLEGAL
            // REQUEST. The writes themselves completed, so don't fail the whole flash for it.
            if (e.sense?.key != 0x5) throw e
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { connection.releaseInterface(usbInterface) }
        runCatching { connection.close() }
    }

    private fun initialize() {
        var lastError: Exception? = null
        for (attempt in 0 until 15) {
            try {
                runCommand(ScsiCommands.testUnitReady(), retries = 0)
                lastError = null
                break
            } catch (e: Exception) {
                lastError = e
                // NOT READY and UNIT ATTENTION are normal while a freshly attached drive spins up.
                val sense = (e as? UsbMassStorageException)?.sense
                if (e !is UsbMassStorageException || (sense != null && sense.key != 0x2 && sense.key != 0x6)) {
                    break
                }
                Thread.sleep(200)
            }
        }
        if (lastError != null) {
            val reason = lastError.message?.trim().orEmpty().ifBlank { "No further details were reported." }
            throw UsbMassStorageException(
                "The drive didn't become ready. $reason${if (reason.endsWith(".")) "" else "."}",
                lastError,
            )
        }

        val inquiryBytes = ByteArray(36)
        runCommand(ScsiCommands.inquiry(36), dataIn = inquiryBytes, dataInLength = 36, retries = 2)
        val inquiry = ScsiCommands.parseInquiry(inquiryBytes)
        if (inquiry.peripheralDeviceType == 0x05 || inquiry.peripheralDeviceType == 0x07) {
            throw UsbMassStorageException("Optical drives aren't supported. Use a USB flash drive, SSD enclosure or card reader.")
        }

        val capacity10Bytes = ByteArray(8)
        runCommand(ScsiCommands.readCapacity10(), dataIn = capacity10Bytes, dataInLength = 8, retries = 2)
        var capacity = ScsiCommands.parseReadCapacity10(capacity10Bytes)
        if (capacity.lastLba < 0L) {
            val capacity16Bytes = ByteArray(32)
            runCommand(ScsiCommands.readCapacity16(), dataIn = capacity16Bytes, dataInLength = 32, retries = 2)
            capacity = ScsiCommands.parseReadCapacity16(capacity16Bytes)
        }
        val blockSize = capacity.blockSize
        if (capacity.capacityBytes <= 0L) {
            throw UsbMassStorageException("The drive reported no usable storage capacity.")
        }
        if (blockSize < 512 || blockSize > 1_048_576 || (blockSize and (blockSize - 1)) != 0) {
            throw UsbMassStorageException("This drive uses an unsupported sector size of $blockSize bytes.")
        }
        // SCSI READ/WRITE(10) address at most 2 TiB. The 16-byte commands used above this limit
        // are implemented, but refuse absurd capacities that would overflow our byte arithmetic.
        if (capacity.capacityBytes > 64L * 1024L * 1024L * 1024L * 1024L) {
            throw UsbMassStorageException("This drive is too large for PowerBoot.")
        }
        probe = DriveProbe(
            scsiVendor = inquiry.vendor,
            scsiProduct = inquiry.product,
            scsiRevision = inquiry.revision,
            capacityBytes = capacity.capacityBytes,
            blockSize = blockSize,
            removable = inquiry.removable,
            peripheralDeviceType = inquiry.peripheralDeviceType,
        )
    }

    private fun runCommand(
        cdb: ByteArray,
        dataOut: ByteArray? = null,
        dataOutOffset: Int = 0,
        dataOutLength: Int = 0,
        dataIn: ByteArray? = null,
        dataInOffset: Int = 0,
        dataInLength: Int = 0,
        retries: Int = 1,
    ): Csw {
        ensureOpen()
        require(dataOut == null || dataIn == null) { "Bidirectional SCSI transfers aren't supported" }
        val outLength = if (dataOut != null) dataOutLength else 0
        val inLength = if (dataIn != null) dataInLength else 0
        var lastFailure: UsbMassStorageException? = null
        var attempt = 0
        while (attempt <= retries) {
            attempt++
            try {
                val csw = transport.execute(
                    cdb = cdb,
                    dataOut = dataOut,
                    dataOutOffset = dataOutOffset,
                    dataOutLength = outLength,
                    dataIn = dataIn,
                    dataInOffset = dataInOffset,
                    dataInLength = inLength,
                )
                if (csw.passed) {
                    if (csw.residue != 0 && maxOf(inLength, outLength) > 0) {
                        val failure = UsbMassStorageException(
                            "The drive accepted an incomplete transfer (${csw.residue} bytes missing).",
                        )
                        lastFailure = failure
                        if (attempt <= retries) {
                            runCatching { transport.resetRecovery() }
                            continue
                        }
                        throw failure
                    }
                    return csw
                }

                val sense = if (csw.status == ScsiBotProtocol.STATUS_FAILED) {
                    runCatching { requestSenseOnce() }.getOrNull()
                } else {
                    null
                }
                val message = when (csw.status) {
                    ScsiBotProtocol.STATUS_FAILED -> sense?.describe()
                        ?: "The drive rejected the command (SCSI CHECK CONDITION)."
                    ScsiBotProtocol.STATUS_PHASE_ERROR -> "The drive reported a USB mass-storage phase error."
                    else -> "The drive returned an unknown command status (${csw.status})."
                }
                val retryable = csw.status == ScsiBotProtocol.STATUS_PHASE_ERROR ||
                    csw.status == ScsiBotProtocol.STATUS_FAILED && (
                        sense == null ||
                            sense.key == 0x6 ||
                            (sense.key == 0x2 && sense.asc == 0x28)
                        )
                val failure = UsbMassStorageException(message, sense = sense)
                lastFailure = failure
                if (retryable && attempt <= retries) {
                    if (sense?.key == 0x6) Thread.sleep(50)
                    runCatching { transport.resetRecovery() }
                    continue
                }
                throw failure
            } catch (e: UsbBotTransportException) {
                lastFailure = UsbMassStorageException("USB communication failed: ${e.message}", e)
                if (attempt <= retries) {
                    runCatching { transport.resetRecovery() }
                    continue
                }
                throw lastFailure
            }
        }
        throw lastFailure ?: UsbMassStorageException("The drive command failed.")
    }

    /** REQUEST SENSE must not recurse through runCommand: it is how failed commands are explained. */
    private fun requestSenseOnce(): SenseInfo? {
        val data = ByteArray(18)
        val csw = transport.execute(
            cdb = ScsiCommands.requestSense(18),
            dataIn = data,
            dataInOffset = 0,
            dataInLength = 18,
        )
        if (!csw.passed && csw.status != ScsiBotProtocol.STATUS_FAILED) return null
        return ScsiCommands.parseSense(data)
    }

    private fun ensureOpen() {
        if (closed) throw UsbMassStorageException("The USB drive connection is closed.")
    }

    private fun checkRange(byteOffset: Long, arraySize: Int, arrayOffset: Int, length: Int) {
        ensureOpen()
        require(byteOffset >= 0L) { "Byte offset can't be negative" }
        require(arrayOffset >= 0 && length > 0 && arrayOffset + length <= arraySize) { "Invalid data slice" }
        require(byteOffset % blockSize == 0L) { "Byte offset $byteOffset isn't aligned to $blockSize bytes" }
        require(length % blockSize == 0) { "Length $length isn't aligned to $blockSize bytes" }
        require(byteOffset + length <= capacityBytes) {
            "Transfer goes beyond the drive (${byteOffset + length} > $capacityBytes)"
        }
    }

    companion object {
        fun open(usbManager: UsbManager, device: UsbDevice): MassStorageBlockDevice {
            if (!usbManager.hasPermission(device)) throw UsbPermissionMissingException()
            val endpoints = UsbDriveRepository.findBulkOnlyEndpoints(device)
                ?: throw UsbMassStorageException(
                    "This USB device doesn't expose a supported SCSI Bulk-Only Transport interface. " +
                        "UAS-only drives, USB hubs, docks and optical drives aren't supported.",
                )
            val connection = try {
                usbManager.openDevice(device)
            } catch (e: SecurityException) {
                throw UsbPermissionMissingException()
            } ?: throw UsbPermissionMissingException()

            if (!connection.claimInterface(endpoints.usbInterface, true)) {
                runCatching { connection.close() }
                throw UsbMassStorageException(
                    "Couldn't claim the USB drive. Close other apps using it, then reconnect and try again.",
                )
            }

            val blockDevice = MassStorageBlockDevice(
                connection = connection,
                usbInterface = endpoints.usbInterface,
                transport = BulkOnlyTransport(
                    connection = connection,
                    inEndpoint = endpoints.inEndpoint,
                    outEndpoint = endpoints.outEndpoint,
                    interfaceId = endpoints.usbInterface.id,
                    lun = 0,
                ),
            )
            try {
                blockDevice.initialize()
            } catch (e: Exception) {
                runCatching { blockDevice.close() }
                throw e
            }
            return blockDevice
        }
    }
}

/**
 * USB Bulk-Only Transport: one CBW, an optional data phase, then one CSW. Every bulk transfer is
 * chunked to stay within conservative Android USBFS transfer sizes and loops on partial results.
 */
private class BulkOnlyTransport(
    private val connection: UsbDeviceConnection,
    private val inEndpoint: UsbEndpoint,
    private val outEndpoint: UsbEndpoint,
    private val interfaceId: Int,
    private val lun: Int,
) {
    private var nextTag = 1
    private val cswBytes = ByteArray(ScsiBotProtocol.CSW_LENGTH)
    private val usbChunkSize = 16 * 1024

    fun execute(
        cdb: ByteArray,
        dataOut: ByteArray? = null,
        dataOutOffset: Int = 0,
        dataOutLength: Int = 0,
        dataIn: ByteArray? = null,
        dataInOffset: Int = 0,
        dataInLength: Int = 0,
    ): Csw {
        require(dataOut == null || dataIn == null) { "Bidirectional transfers aren't supported" }
        val outLength = if (dataOut != null) dataOutLength else 0
        val inLength = if (dataIn != null) dataInLength else 0
        val directionIn = inLength > 0
        val tag = nextTag++
        if (nextTag == Int.MAX_VALUE) nextTag = 1

        val cbw = ScsiBotProtocol.buildCbw(
            tag = tag,
            dataTransferLength = maxOf(inLength, outLength),
            dataIn = directionIn,
            lun = lun,
            cdb = cdb,
        )
        bulkOut(cbw, 0, cbw.size, COMMAND_TIMEOUT_MS, "command block")
        if (dataOut != null && outLength > 0) {
            bulkOut(dataOut, dataOutOffset, outLength, DATA_TIMEOUT_MS, "data-out")
        }
        if (dataIn != null && inLength > 0) {
            bulkIn(dataIn, dataInOffset, inLength, DATA_TIMEOUT_MS, "data-in")
        }
        bulkIn(cswBytes, 0, cswBytes.size, COMMAND_TIMEOUT_MS, "command status")
        val csw = ScsiBotProtocol.parseCsw(cswBytes)
        if (!csw.signatureValid) {
            throw UsbBotTransportException("The drive's command status had an invalid signature.")
        }
        if (csw.tag != tag) {
            throw UsbBotTransportException("The drive's command status didn't match the request.")
        }
        return csw
    }

    /**
     * Bulk-Only Mass Storage Reset + clear endpoint halt, as described in BOT 1.0 section 5.3.4.
     * Some devices also need the HALTs cleared before the class reset; doing both ends is harmless.
     */
    fun resetRecovery() {
        clearHalt(outEndpoint)
        clearHalt(inEndpoint)
        connection.controlTransfer(
            REQUEST_TYPE_CLASS_INTERFACE_OUT,
            REQUEST_MASS_STORAGE_RESET,
            0,
            interfaceId,
            null,
            0,
            RESET_TIMEOUT_MS,
        )
        Thread.sleep(50)
        clearHalt(inEndpoint)
        clearHalt(outEndpoint)
    }

    private fun clearHalt(endpoint: UsbEndpoint) {
        connection.controlTransfer(
            REQUEST_TYPE_ENDPOINT_OUT,
            REQUEST_CLEAR_FEATURE,
            FEATURE_ENDPOINT_HALT,
            endpoint.address,
            null,
            0,
            RESET_TIMEOUT_MS,
        )
    }

    private fun bulkOut(data: ByteArray, offset: Int, length: Int, timeoutMs: Int, label: String) {
        var sent = 0
        while (sent < length) {
            val requested = minOf(usbChunkSize, length - sent)
            val count = connection.bulkTransfer(outEndpoint, data, offset + sent, requested, timeoutMs)
            if (count <= 0) {
                throw UsbBotTransportException("Sending the $label timed out or failed.")
            }
            sent += count
        }
    }

    private fun bulkIn(data: ByteArray, offset: Int, length: Int, timeoutMs: Int, label: String) {
        var received = 0
        while (received < length) {
            val requested = minOf(usbChunkSize, length - received)
            val count = connection.bulkTransfer(inEndpoint, data, offset + received, requested, timeoutMs)
            if (count <= 0) {
                throw UsbBotTransportException("Receiving the $label timed out or failed.")
            }
            received += count
        }
    }

    private companion object {
        const val COMMAND_TIMEOUT_MS = 5_000
        const val DATA_TIMEOUT_MS = 30_000
        const val RESET_TIMEOUT_MS = 2_000
        const val REQUEST_TYPE_CLASS_INTERFACE_OUT = 0x21
        const val REQUEST_MASS_STORAGE_RESET = 0xFF
        const val REQUEST_TYPE_ENDPOINT_OUT = 0x02
        const val REQUEST_CLEAR_FEATURE = 0x01
        const val FEATURE_ENDPOINT_HALT = 0
    }
}

