/*
 * Adapted from Ventoid (https://github.com/GPLaider/Ventoid), GPL-3.0-only,
 * Copyright (C) Ventoid contributors. Modified for PowerBoot (2026).
 * See THIRD_PARTY_NOTICES.md.
 */
package com.powerboot.app.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Builds the exFAT structures for Ventoy's data partition without a filesystem
 * library or root access. Layout: main boot region (12 sectors), backup boot region
 * (12 sectors), FAT at sector 24, then the cluster heap holding allocation bitmap,
 * upcase table and root directory. Cluster chains are intentionally left unused
 * for a freshly formatted, empty volume.
 */
object VentoyExFatFormatter {
    const val VOLUME_LABEL = "Ventoy"
    const val SECTOR_SIZE = 512
    const val FAT_OFFSET_SECTORS = 24
    private const val NUMBER_OF_FATS = 1
    private const val ROOT_DIR_CLUSTER = 2
    private const val END_OF_CHAIN = 0xFFFFFFFF.toInt()

    data class VolumeLayout(
        val fatLengthSectors: Int,
        val clusterHeapOffsetSectors: Long,
        val clusterCount: Long,
        val bitmapLengthBytes: Long,
        val bitmapClusterCount: Int,
        val bitmapFirstCluster: Int,
        val upcaseLengthBytes: Long,
        val upcaseClusterCount: Int,
        val upcaseFirstCluster: Int,
        val rootDirFirstCluster: Int,
    )

    /** Ventoy uses 32 KiB clusters below 32 GB and 128 KiB clusters from 32 GB upward. */
    fun sectorsPerCluster(partitionSectors: Long): Int {
        val partitionBytes = partitionSectors * SECTOR_SIZE
        return if (partitionBytes < 32L * 1024 * 1024 * 1024) 64 else 256
    }

    fun computeVolumeLayout(volumeLengthSectors: Long, sectorsPerCluster: Int): VolumeLayout {
        require(volumeLengthSectors >= 256) { "Ventoy data partition is too small for exFAT" }
        require(sectorsPerCluster == 64 || sectorsPerCluster == 256) {
            "Unsupported exFAT cluster size: $sectorsPerCluster sectors"
        }

        var fatLengthSectors = 1
        var clusterHeapOffset = FAT_OFFSET_SECTORS.toLong() + fatLengthSectors * NUMBER_OF_FATS
        var clusterCount = ((volumeLengthSectors - clusterHeapOffset) / sectorsPerCluster).coerceAtLeast(2L)

        fatLengthSectors = (((clusterCount + 2L) * 4L + SECTOR_SIZE - 1L) / SECTOR_SIZE).toInt()
        clusterHeapOffset = FAT_OFFSET_SECTORS.toLong() + fatLengthSectors * NUMBER_OF_FATS
        clusterCount = ((volumeLengthSectors - clusterHeapOffset) / sectorsPerCluster).coerceAtLeast(2L)

        val clusterSizeBytes = sectorsPerCluster.toLong() * SECTOR_SIZE
        val bitmapLengthBytes = ((clusterCount + 7L) / 8L).coerceAtLeast(1L)
        val bitmapClusterCount = ((bitmapLengthBytes + clusterSizeBytes - 1L) / clusterSizeBytes).toInt()
        val bitmapFirstCluster = ROOT_DIR_CLUSTER
        val upcaseLengthBytes = 65_536L * 2L
        val upcaseClusterCount = ((upcaseLengthBytes + clusterSizeBytes - 1L) / clusterSizeBytes).toInt()
        val upcaseFirstCluster = bitmapFirstCluster + bitmapClusterCount
        val rootDirFirstCluster = upcaseFirstCluster + upcaseClusterCount
        require(rootDirFirstCluster <= clusterCount + 1L) {
            "Ventoy data partition is too small for exFAT metadata"
        }

        return VolumeLayout(
            fatLengthSectors = fatLengthSectors,
            clusterHeapOffsetSectors = clusterHeapOffset,
            clusterCount = clusterCount,
            bitmapLengthBytes = bitmapLengthBytes,
            bitmapClusterCount = bitmapClusterCount,
            bitmapFirstCluster = bitmapFirstCluster,
            upcaseLengthBytes = upcaseLengthBytes,
            upcaseClusterCount = upcaseClusterCount,
            upcaseFirstCluster = upcaseFirstCluster,
            rootDirFirstCluster = rootDirFirstCluster,
        )
    }

    fun buildBootSector(
        partitionStartSector: Long,
        volumeLengthSectors: Long,
        sectorsPerCluster: Int,
        fatLengthSectors: Int,
        clusterHeapOffsetSectors: Long,
        rootDirFirstCluster: Int,
    ): ByteArray {
        val clusterCount = (volumeLengthSectors - clusterHeapOffsetSectors) / sectorsPerCluster
        val boot = ByteArray(SECTOR_SIZE)
        val le = ByteBuffer.wrap(boot).order(ByteOrder.LITTLE_ENDIAN)
        boot[0] = 0xEB.toByte()
        boot[1] = 0x76.toByte()
        boot[2] = 0x90.toByte()
        "EXFAT   ".toByteArray(Charsets.US_ASCII).copyInto(boot, 3)
        le.putLong(64, partitionStartSector)
        le.putLong(72, volumeLengthSectors)
        le.putInt(80, FAT_OFFSET_SECTORS)
        le.putInt(84, fatLengthSectors)
        le.putInt(88, clusterHeapOffsetSectors.toInt())
        le.putInt(92, clusterCount.toInt())
        le.putInt(96, rootDirFirstCluster)
        le.putInt(100, 0x12345678)
        le.putShort(104, 0x0100)
        le.putShort(106, 0)
        boot[108] = 9
        boot[109] = when (sectorsPerCluster) {
            64 -> 6
            256 -> 8
            else -> error("Unsupported cluster size")
        }
        boot[110] = NUMBER_OF_FATS.toByte()
        boot[111] = 0x80.toByte()
        boot[112] = 0xFF.toByte()
        boot[510] = 0x55.toByte()
        boot[511] = 0xAA.toByte()
        return boot
    }

    fun buildExtendedBootSectors(): ByteArray {
        val extended = ByteArray(8 * SECTOR_SIZE)
        val signature = byteArrayOf(0x00, 0x00, 0x55, 0xAA.toByte())
        for (index in 0 until 8) {
            signature.copyInto(extended, (index + 1) * SECTOR_SIZE - 4)
        }
        return extended
    }

    fun bootChecksum(sectors0to10: ByteArray): Int {
        require(sectors0to10.size >= 11 * SECTOR_SIZE)
        var sum = 0
        for (index in 0 until 11 * SECTOR_SIZE) {
            if (index == 106 || index == 107 || index == 112) continue
            sum = (((sum and 1) shl 31) or (sum ushr 1)) + (sectors0to10[index].toInt() and 0xFF)
        }
        return sum
    }

    fun buildChecksumSector(mainBootRegion0to10: ByteArray): ByteArray {
        val checksum = bootChecksum(mainBootRegion0to10)
        val sector = ByteArray(SECTOR_SIZE)
        val le = ByteBuffer.wrap(sector).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 0
        while (offset < SECTOR_SIZE) {
            le.putInt(offset, checksum)
            offset += 4
        }
        return sector
    }

    fun buildMainBootRegion(
        partitionStartSector: Long,
        volumeLengthSectors: Long,
        sectorsPerCluster: Int,
        fatLengthSectors: Int,
        clusterHeapOffsetSectors: Long,
    ): ByteArray {
        val layout = computeVolumeLayout(volumeLengthSectors, sectorsPerCluster)
        val region0to10 = ByteArray(11 * SECTOR_SIZE)
        buildBootSector(
            partitionStartSector = partitionStartSector,
            volumeLengthSectors = volumeLengthSectors,
            sectorsPerCluster = sectorsPerCluster,
            fatLengthSectors = fatLengthSectors,
            clusterHeapOffsetSectors = clusterHeapOffsetSectors,
            rootDirFirstCluster = layout.rootDirFirstCluster,
        ).copyInto(region0to10, 0)
        buildExtendedBootSectors().copyInto(region0to10, SECTOR_SIZE)
        // The OEM parameters sector (sector 9) and reserved sector (sector 10) stay zeroed.
        val checksum = buildChecksumSector(region0to10)
        val main = ByteArray(12 * SECTOR_SIZE)
        region0to10.copyInto(main, 0)
        checksum.copyInto(main, 11 * SECTOR_SIZE)
        return main
    }

    fun buildBackupBootRegion(mainBootRegion: ByteArray): ByteArray = mainBootRegion.copyOf()

    fun buildFatRange(
        volumeLayout: VolumeLayout,
        startSector: Int,
        sectorCount: Int,
        rootClusterCount: Int = 1,
    ): ByteArray {
        require(startSector >= 0 && sectorCount > 0) { "Invalid FAT range" }
        require(startSector + sectorCount <= volumeLayout.fatLengthSectors) { "FAT range past end" }
        require(rootClusterCount >= 1) { "Root directory needs at least one cluster" }
        val bytes = ByteArray(sectorCount * SECTOR_SIZE)
        val le = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val firstIndex = startSector * (SECTOR_SIZE / 4)
        val indexCount = sectorCount * (SECTOR_SIZE / 4)
        for (offset in 0 until indexCount) {
            val value = fatEntryValue(firstIndex + offset, volumeLayout, rootClusterCount)
            if (value != 0) le.putInt(offset * 4, value)
        }
        return bytes
    }

    private fun fatEntryValue(clusterIndex: Int, volumeLayout: VolumeLayout, rootClusterCount: Int): Int {
        if (clusterIndex == 0) return 0xFFFFFFF8.toInt()
        if (clusterIndex == 1) return END_OF_CHAIN
        val bitmapLast = volumeLayout.bitmapFirstCluster + volumeLayout.bitmapClusterCount - 1
        if (clusterIndex in volumeLayout.bitmapFirstCluster..bitmapLast) {
            return if (clusterIndex == bitmapLast) END_OF_CHAIN else clusterIndex + 1
        }
        val upcaseLast = volumeLayout.upcaseFirstCluster + volumeLayout.upcaseClusterCount - 1
        if (clusterIndex in volumeLayout.upcaseFirstCluster..upcaseLast) {
            return if (clusterIndex == upcaseLast) END_OF_CHAIN else clusterIndex + 1
        }
        val rootLast = volumeLayout.rootDirFirstCluster + rootClusterCount - 1
        if (clusterIndex in volumeLayout.rootDirFirstCluster..rootLast) {
            return if (clusterIndex == rootLast) END_OF_CHAIN else clusterIndex + 1
        }
        return 0
    }

    private fun tableChecksum(table: ByteArray): Int {
        var sum = 0
        for (byte in table) {
            sum = (((sum and 1) shl 31) or (sum ushr 1)) + (byte.toInt() and 0xFF)
        }
        return sum
    }

    /** Upcase mapping used by both the exFAT upcase table and file-name hashing. */
    fun upcaseCodeUnit(codePoint: Int): Int {
        val mapped = codePoint.toChar().toString().uppercase(Locale.ROOT)
        return if (mapped.length == 1) mapped[0].code else codePoint
    }

    fun buildUpcaseTableData(): ByteArray {
        val table = ByteArray(65_536 * 2)
        val le = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
        for (codePoint in 0..0xFFFF) {
            le.putShort(codePoint * 2, upcaseCodeUnit(codePoint).toShort())
        }
        return table
    }

    fun buildAllocationBitmap(
        sectorsPerCluster: Int,
        volumeLayout: VolumeLayout,
        usedClusterCount: Int = 1 + volumeLayout.bitmapClusterCount + volumeLayout.upcaseClusterCount,
    ): ByteArray {
        val clusterBytes = sectorsPerCluster * SECTOR_SIZE
        val bitmap = ByteArray(clusterBytes * volumeLayout.bitmapClusterCount)
        require(usedClusterCount in 1..volumeLayout.clusterCount.toInt()) {
            "Used cluster count $usedClusterCount is outside the volume"
        }
        for (bitIndex in 0 until usedClusterCount) {
            val byteIndex = bitIndex / 8
            val bitOffset = bitIndex % 8
            bitmap[byteIndex] = (bitmap[byteIndex].toInt() or (1 shl bitOffset)).toByte()
        }
        return bitmap
    }

    fun buildUpcaseTable(sectorsPerCluster: Int, clusterCount: Int): ByteArray {
        val clusterBytes = sectorsPerCluster * SECTOR_SIZE
        val table = ByteArray(clusterBytes * clusterCount)
        buildUpcaseTableData().copyInto(table, 0)
        return table
    }

    fun buildRootDirectoryCluster(sectorsPerCluster: Int, volumeLayout: VolumeLayout): ByteArray {
        val clusterBytes = sectorsPerCluster * SECTOR_SIZE
        val root = ByteArray(clusterBytes)
        val le = ByteBuffer.wrap(root).order(ByteOrder.LITTLE_ENDIAN)
        val upcaseChecksum = tableChecksum(buildUpcaseTableData())

        // Allocation bitmap directory entry (0x81).
        root[0] = 0x81.toByte()
        le.putInt(20, volumeLayout.bitmapFirstCluster)
        le.putLong(24, volumeLayout.bitmapLengthBytes)

        // Upcase table directory entry (0x82).
        root[32] = 0x82.toByte()
        le.putInt(36, upcaseChecksum)
        le.putInt(52, volumeLayout.upcaseFirstCluster)
        le.putLong(56, volumeLayout.upcaseLengthBytes)

        // Volume label directory entry (0x83): label length 6, UTF-16LE "Ventoy".
        root[64] = 0x83.toByte()
        root[65] = VOLUME_LABEL.length.toByte()
        val labelBytes = VOLUME_LABEL.toByteArray(Charsets.UTF_16LE)
        labelBytes.copyInto(root, 66, 0, minOf(22, labelBytes.size))
        return root
    }
}
