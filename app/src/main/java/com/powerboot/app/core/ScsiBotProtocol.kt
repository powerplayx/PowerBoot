package com.powerboot.app.core

/**
 * USB Mass Storage Bulk-Only Transport framing (CBW = 31 bytes, CSW = 13 bytes), all fields
 * little-endian. Reference: USB Mass Storage Class Bulk-Only Transport 1.0, section 5.
 */
object ScsiBotProtocol {
    const val CBW_SIGNATURE: Long = 0x43425355L // "USBC"
    const val CSW_SIGNATURE: Long = 0x53425355L // "USBS"
    const val CBW_LENGTH = 31
    const val CSW_LENGTH = 13
    const val FLAG_DATA_IN = 0x80
    const val STATUS_PASSED = 0
    const val STATUS_FAILED = 1
    const val STATUS_PHASE_ERROR = 2

    fun buildCbw(
        tag: Int,
        dataTransferLength: Int,
        dataIn: Boolean,
        lun: Int = 0,
        cdb: ByteArray,
    ): ByteArray {
        require(dataTransferLength >= 0) { "Data transfer length can't be negative" }
        require(lun in 0..15) { "LUN must fit in four bits" }
        require(cdb.size in 1..16) { "CDB length must be between 1 and 16 bytes" }
        val cbw = ByteArray(CBW_LENGTH)
        putLittleEndian(cbw, 0, CBW_SIGNATURE, 4)
        putLittleEndian(cbw, 4, tag.toLong() and 0xFFFFFFFFL, 4)
        putLittleEndian(cbw, 8, dataTransferLength.toLong() and 0xFFFFFFFFL, 4)
        cbw[12] = if (dataIn) FLAG_DATA_IN.toByte() else 0
        cbw[13] = lun.toByte()
        cbw[14] = cdb.size.toByte()
        cdb.copyInto(cbw, 15)
        return cbw
    }

    fun parseCsw(data: ByteArray): Csw {
        require(data.size == CSW_LENGTH) { "CSW must be exactly $CSW_LENGTH bytes, got ${data.size}" }
        return Csw(
            signature = readLittleEndian(data, 0, 4),
            tag = readLittleEndian(data, 4, 4).toInt(),
            residue = readLittleEndian(data, 8, 4).toInt(),
            status = data[12].toInt() and 0xFF,
        )
    }

    private fun putLittleEndian(target: ByteArray, offset: Int, value: Long, length: Int) {
        for (i in 0 until length) {
            target[offset + i] = ((value ushr (i * 8)) and 0xFFL).toByte()
        }
    }

    private fun readLittleEndian(data: ByteArray, offset: Int, length: Int): Long {
        var value = 0L
        for (i in 0 until length) {
            value = value or ((data[offset + i].toLong() and 0xFFL) shl (i * 8))
        }
        return value
    }
}

data class Csw(
    val signature: Long,
    val tag: Int,
    val residue: Int,
    val status: Int,
) {
    val signatureValid: Boolean get() = signature == ScsiBotProtocol.CSW_SIGNATURE
    val passed: Boolean get() = status == ScsiBotProtocol.STATUS_PASSED
}

