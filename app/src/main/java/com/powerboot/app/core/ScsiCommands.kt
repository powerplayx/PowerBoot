package com.powerboot.app.core

import java.util.Locale

/**
 * SCSI command descriptor blocks (CDBs) and response parsers for the subset of the SCSI
 * transparent command set used by USB mass-storage drives.
 */
object ScsiCommands {
    const val OP_TEST_UNIT_READY: Int = 0x00
    const val OP_REQUEST_SENSE: Int = 0x03
    const val OP_INQUIRY: Int = 0x12
    const val OP_MODE_SENSE_6: Int = 0x1A
    const val OP_START_STOP_UNIT: Int = 0x1B
    const val OP_READ_CAPACITY_10: Int = 0x25
    const val OP_READ_10: Int = 0x28
    const val OP_WRITE_10: Int = 0x2A
    const val OP_SYNCHRONIZE_CACHE_10: Int = 0x35
    const val OP_READ_16: Int = 0x88
    const val OP_WRITE_16: Int = 0x8A
    const val OP_SERVICE_ACTION_IN_16: Int = 0x9E
    const val SERVICE_ACTION_READ_CAPACITY_16: Int = 0x10

    fun testUnitReady(): ByteArray = ByteArray(6)

    fun requestSense(allocationLength: Int = 18): ByteArray = ByteArray(6).apply {
        this[0] = OP_REQUEST_SENSE.toByte()
        this[4] = allocationLength.toByte()
    }

    fun inquiry(allocationLength: Int = 36): ByteArray = ByteArray(6).apply {
        this[0] = OP_INQUIRY.toByte()
        this[4] = allocationLength.toByte()
    }

    fun readCapacity10(): ByteArray = ByteArray(10).apply {
        this[0] = OP_READ_CAPACITY_10.toByte()
    }

    fun readCapacity16(): ByteArray = ByteArray(16).apply {
        this[0] = OP_SERVICE_ACTION_IN_16.toByte()
        this[1] = SERVICE_ACTION_READ_CAPACITY_16.toByte()
        putBigEndian(10, 32, 4)
    }

    fun modeSense6(pageCode: Int = 0x3F, allocationLength: Int = 192): ByteArray = ByteArray(6).apply {
        this[0] = OP_MODE_SENSE_6.toByte()
        this[2] = (pageCode and 0x3F).toByte()
        this[4] = allocationLength.coerceAtMost(255).toByte()
    }

    fun startStopUnit(start: Boolean = true): ByteArray = ByteArray(6).apply {
        this[0] = OP_START_STOP_UNIT.toByte()
        this[4] = if (start) 0x01 else 0x00
    }

    fun synchronizeCache10(): ByteArray = ByteArray(10).apply {
        this[0] = OP_SYNCHRONIZE_CACHE_10.toByte()
    }

    fun read10(lba: Long, blockCount: Int): ByteArray {
        require(blockCount in 1..0xFFFF) { "READ(10) block count out of range: $blockCount" }
        require(lba in 0L..0xFFFFFFFFL) { "READ(10) LBA out of range: $lba" }
        return ByteArray(10).apply {
            this[0] = OP_READ_10.toByte()
            putBigEndian(2, lba, 4)
            putBigEndian(7, blockCount.toLong(), 2)
        }
    }

    fun write10(lba: Long, blockCount: Int): ByteArray {
        require(blockCount in 1..0xFFFF) { "WRITE(10) block count out of range: $blockCount" }
        require(lba in 0L..0xFFFFFFFFL) { "WRITE(10) LBA out of range: $lba" }
        return ByteArray(10).apply {
            this[0] = OP_WRITE_10.toByte()
            putBigEndian(2, lba, 4)
            putBigEndian(7, blockCount.toLong(), 2)
        }
    }

    fun read16(lba: Long, blockCount: Int): ByteArray {
        require(blockCount > 0) { "READ(16) block count must be positive" }
        return ByteArray(16).apply {
            this[0] = OP_READ_16.toByte()
            putBigEndian(2, lba, 8)
            putBigEndian(10, blockCount.toLong(), 4)
        }
    }

    fun write16(lba: Long, blockCount: Int): ByteArray {
        require(blockCount > 0) { "WRITE(16) block count must be positive" }
        return ByteArray(16).apply {
            this[0] = OP_WRITE_16.toByte()
            putBigEndian(2, lba, 8)
            putBigEndian(10, blockCount.toLong(), 4)
        }
    }

    fun parseInquiry(data: ByteArray): InquiryInfo {
        require(data.size >= 36) { "INQUIRY response is too short (${data.size} bytes)" }
        return InquiryInfo(
            peripheralDeviceType = data[0].toInt() and 0x1F,
            removable = (data[1].toInt() and 0x80) != 0,
            vendor = asciiField(data, 8, 8),
            product = asciiField(data, 16, 16),
            revision = asciiField(data, 32, 4),
        )
    }

    fun parseReadCapacity10(data: ByteArray): CapacityInfo {
        require(data.size >= 8) { "READ CAPACITY(10) response is too short (${data.size} bytes)" }
        val lastLba = readBigEndian(data, 0, 4)
        val blockSize = readBigEndian(data, 4, 4)
        require(blockSize in 1L..1_048_576L) { "Unsupported logical block size: $blockSize" }
        if (lastLba == 0xFFFFFFFFL) {
            // The drive is larger than 2 TiB and must be queried with READ CAPACITY(16).
            return CapacityInfo(lastLba = -1L, blockSize = blockSize.toInt())
        }
        return CapacityInfo(lastLba = lastLba, blockSize = blockSize.toInt())
    }

    fun parseReadCapacity16(data: ByteArray): CapacityInfo {
        require(data.size >= 12) { "READ CAPACITY(16) response is too short (${data.size} bytes)" }
        val lastLba = readBigEndian(data, 0, 8)
        val blockSize = readBigEndian(data, 8, 4)
        require(blockSize in 1L..1_048_576L) { "Unsupported logical block size: $blockSize" }
        return CapacityInfo(lastLba = lastLba, blockSize = blockSize.toInt())
    }

    fun parseSense(data: ByteArray): SenseInfo {
        require(data.isNotEmpty()) { "REQUEST SENSE response is empty" }
        val responseCode = data[0].toInt() and 0x7F
        return if (responseCode == 0x72 && data.size >= 4) {
            SenseInfo(key = data[1].toInt() and 0x0F, asc = data[2].toInt() and 0xFF, ascq = data[3].toInt() and 0xFF)
        } else if (data.size >= 14) {
            SenseInfo(
                key = data[2].toInt() and 0x0F,
                asc = data[12].toInt() and 0xFF,
                ascq = data[13].toInt() and 0xFF,
            )
        } else {
            SenseInfo(key = 0, asc = 0, ascq = 0)
        }
    }

    /** Returns null when the response is too short to carry the device-specific parameter. */
    fun parseWriteProtectedFromModeSense(data: ByteArray): Boolean? {
        if (data.size < 3) return null
        return (data[2].toInt() and 0x80) != 0
    }

    private fun asciiField(data: ByteArray, start: Int, length: Int): String {
        val end = minOf(data.size, start + length)
        if (start >= end) return ""
        val chars = CharArray(end - start) { i ->
            val value = data[start + i].toInt() and 0xFF
            if (value in 0x20..0x7E) value.toChar() else ' '
        }
        return String(chars).trim()
    }
}

data class InquiryInfo(
    val peripheralDeviceType: Int,
    val removable: Boolean,
    val vendor: String,
    val product: String,
    val revision: String,
) {
    val displayName: String
        get() = product.ifBlank { vendor.ifBlank { "USB mass-storage device" } }
}

data class CapacityInfo(val lastLba: Long, val blockSize: Int) {
    val capacityBytes: Long
        get() = if (lastLba < 0L) -1L else (lastLba + 1L) * blockSize.toLong()
}

data class SenseInfo(val key: Int, val asc: Int, val ascq: Int) {
    val keyName: String
        get() = when (key) {
            0x0 -> "NO SENSE"
            0x1 -> "RECOVERED ERROR"
            0x2 -> "NOT READY"
            0x3 -> "MEDIUM ERROR"
            0x4 -> "HARDWARE ERROR"
            0x5 -> "ILLEGAL REQUEST"
            0x6 -> "UNIT ATTENTION"
            0x7 -> "DATA PROTECT"
            0x8 -> "BLANK CHECK"
            0xB -> "ABORTED COMMAND"
            else -> "SENSE KEY 0x${key.toString(16).uppercase(Locale.US)}"
        }

    val explanation: String
        get() = when (key to asc) {
            0x2 to 0x3A -> "No medium is present"
            0x2 to 0x04 -> "The drive is not ready yet"
            0x2 to 0x28 -> "The medium is becoming ready"
            0x6 to 0x28 -> "The medium may have changed"
            0x7 to 0x27 -> "The medium is write-protected"
            0x5 to 0x21 -> "Block address is out of range"
            0x5 to 0x24 -> "Invalid field in the SCSI command"
            0x5 to 0x25 -> "Unsupported logical unit"
            0x3 to 0x11 -> "Unrecovered read error"
            0x3 to 0x0C -> "Unrecovered write error"
            0x4 to 0x44 -> "Internal target failure"
            0xB to 0x00 -> "The command was aborted"
            else -> null
        }?.let { "$it (ASC/ASCQ 0x${asc.toString(16).padStart(2, '0')}/0x${ascq.toString(16).padStart(2, '0')})" }
            ?: "SCSI status 0x${asc.toString(16).padStart(2, '0')}/0x${ascq.toString(16).padStart(2, '0')}"

    fun describe(): String = "$keyName: $explanation"
}

internal fun ByteArray.putBigEndian(offset: Int, value: Long, length: Int) {
    for (i in 0 until length) {
        val shift = (length - 1 - i) * 8
        this[offset + i] = ((value ushr shift) and 0xFFL).toByte()
    }
}

internal fun readBigEndian(data: ByteArray, offset: Int, length: Int): Long {
    var value = 0L
    for (i in 0 until length) {
        value = (value shl 8) or (data[offset + i].toLong() and 0xFFL)
    }
    return value
}

