/*
 * Ventoy installation logic derived from the official Ventoy 1.1.19 installer
 * (https://github.com/ventoy/Ventoy, GPL-3.0) and informed by Ventoid
 * (https://github.com/GPLaider/Ventoid, GPL-3.0-only, Copyright (C) Ventoid contributors).
 * Adapted for PowerBoot in 2026. See THIRD_PARTY_NOTICES.md.
 */
package com.powerboot.app.core

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.CRC32

enum class VentoyPartitionStyle(val title: String, val summary: String) {
    MBR(
        "MBR",
        "Best compatibility with BIOS and older UEFI systems. Works on drives up to 2 TB.",
    ),
    GPT(
        "GPT",
        "For modern UEFI systems and drives larger than 2 TB.",
    ),
}

enum class VentoyStage(val title: String) {
    PREPARING("Preparing Ventoy files"),
    PARTITION_TABLE("Writing partition table"),
    BOOTLOADER("Installing Ventoy bootloader"),
    DATA_PARTITION("Formatting exFAT data partition"),
    EFI_PARTITION("Writing VTOYEFI boot files"),
    COPYING_ISOS("Copying ISO files"),
    VERIFY("Verifying written sectors"),
}

data class VentoyProgress(
    val stage: VentoyStage,
    val stageDoneBytes: Long,
    val stageTotalBytes: Long,
    val overallFraction: Float,
    val speedBytesPerSecond: Long,
    val etaSeconds: Long?,
    val currentFileName: String? = null,
    val fileIndex: Int = 0,
    val fileCount: Int = 0,
)

data class VentoyLayout(
    val part1StartSector: Long,
    val part1EndSector: Long,
    val part2StartSector: Long,
    val part2EndSector: Long,
    val part1SectorCount: Long,
    val part2SectorCount: Long,
)

data class VentoyInstallResult(
    val style: VentoyPartitionStyle,
    val layout: VentoyLayout,
    val dataPartitionBytes: Long,
    val efiPartitionBytes: Long,
    val durationMillis: Long,
    val averageBytesPerSecond: Long,
    val totalBytesWritten: Long,
    val copiedIsoFiles: List<CopiedIsoInfo> = emptyList(),
)

/** A selected ISO. [openSource] is called on the installer thread and must return a fresh stream. */
class VentoyIsoSource(
    val name: String,
    val sizeBytes: Long,
    val openSource: () -> InputStream,
)

data class CopiedIsoInfo(
    val name: String,
    val sizeBytes: Long,
)

sealed interface VentoyFit {
    data class Ready(val layout: VentoyLayout) : VentoyFit
    data class NotReady(val reason: String) : VentoyFit
}

/**
 * Installs Ventoy 1.1.19 (MBR or GPT) onto a raw 512-byte-sector block device.
 * Pure Kotlin and synchronous: the view model runs it on Dispatchers.IO and unit tests
 * run it against an in-memory block device.
 */
class VentoyInstaller(
    private val nanoClock: () -> Long = System::nanoTime,
    private val progressIntervalNanos: Long = 100_000_000L,
    private val random: SecureRandom = SecureRandom(),
) {
    fun install(
        device: BlockDevice,
        bootImg: ByteArray,
        coreImg: ByteArray,
        ventoyDiskImg: ByteArray,
        style: VentoyPartitionStyle,
        isoSources: List<VentoyIsoSource> = emptyList(),
        isCancelled: () -> Boolean = { false },
        onProgress: (VentoyProgress) -> Unit = {},
    ): VentoyInstallResult {
        val fit = fit(device.capacityBytes, device.blockSize, style)
        if (fit is VentoyFit.NotReady) throw FlashException(fit.reason)
        val layout = (fit as VentoyFit.Ready).layout
        val diskSectors = device.capacityBytes / SECTOR_SIZE
        val useGpt = style == VentoyPartitionStyle.GPT

        val coreOffsetSector = if (useGpt) CORE_OFFSET_GPT_SECTOR else CORE_OFFSET_MBR_SECTOR
        val coreSectors = if (useGpt) CORE_SECTORS_GPT else CORE_SECTORS_MBR
        val coreBytes = (coreSectors * SECTOR_SIZE).toInt()
        requirePayloadSizes(bootImg, coreImg, ventoyDiskImg, coreBytes)

        val copyFit = VentoyExFatPlanner.plan(
            layout,
            isoSources.map { IsoFileSpec(it.name, it.sizeBytes) },
        )
        if (copyFit is VentoyCopyFit.NotReady) throw FlashException(copyFit.reason)
        val exfatPlan = (copyFit as VentoyCopyFit.Ready).plan
        val spc = exfatPlan.sectorsPerCluster
        val exfat = exfatPlan.volume
        val exfatPlannedBytes = VentoyExFatPlanner.exfatMetadataBytes(exfatPlan)
        val plannedBytes = 512L + (if (useGpt) 34L * SECTOR_SIZE else 0L) + coreBytes + exfatPlannedBytes +
            EFI_PARTITION_BYTES + exfatPlan.isoBytesTotal
        val hasIsos = exfatPlan.files.isNotEmpty()
        val stageWeights = mapOf(
            VentoyStage.PARTITION_TABLE to 0.02f,
            VentoyStage.BOOTLOADER to 0.08f,
            VentoyStage.DATA_PARTITION to 0.10f,
            VentoyStage.EFI_PARTITION to if (hasIsos) 0.26f else 0.76f,
            VentoyStage.COPYING_ISOS to if (hasIsos) 0.50f else 0f,
            VentoyStage.VERIFY to 0.04f,
        )
        val stageStarts = HashMap<VentoyStage, Float>()
        var cumulativeWeight = 0f
        for (stage in listOf(
            VentoyStage.PARTITION_TABLE,
            VentoyStage.BOOTLOADER,
            VentoyStage.DATA_PARTITION,
            VentoyStage.EFI_PARTITION,
            VentoyStage.COPYING_ISOS,
            VentoyStage.VERIFY,
        )) {
            stageStarts[stage] = cumulativeWeight
            cumulativeWeight += stageWeights.getValue(stage)
        }
        check(kotlin.math.abs(cumulativeWeight - 1f) < 0.0001f) { "Ventoy stage weights must add up to 100%" }

        val startedAt = nanoClock()
        var lastReportAt = startedAt - progressIntervalNanos
        var processedBytes = 0L

        fun report(
            stage: VentoyStage,
            stageDone: Long,
            stageTotal: Long,
            stageFraction: Float,
            force: Boolean = false,
            currentFile: String? = null,
            fileIndex: Int = 0,
            fileCount: Int = 0,
        ) {
            val now = nanoClock()
            if (!force && now - lastReportAt < progressIntervalNanos) return
            lastReportAt = now
            val elapsedNanos = (now - startedAt).coerceAtLeast(1L)
            val speed = (processedBytes.toDouble() / (elapsedNanos / 1_000_000_000.0)).toLong()
            val overall = ((stageStarts[stage] ?: 0f) + (stageWeights[stage] ?: 0f) * stageFraction.coerceIn(0f, 1f))
                .coerceIn(0f, 1f)
            val etaSeconds = when {
                stage == VentoyStage.VERIFY || overall >= 1f -> 0L
                speed > 0L -> {
                    val remainingBytes = (plannedBytes.toDouble() * (1.0 - overall.toDouble())).toLong().coerceAtLeast(0L)
                    (remainingBytes + speed - 1L) / speed
                }
                else -> null
            }
            onProgress(
                VentoyProgress(
                    stage = stage,
                    stageDoneBytes = stageDone.coerceIn(0L, stageTotal),
                    stageTotalBytes = stageTotal,
                    overallFraction = overall,
                    speedBytesPerSecond = speed,
                    etaSeconds = etaSeconds,
                    currentFileName = currentFile,
                    fileIndex = fileIndex,
                    fileCount = fileCount,
                ),
            )
        }

        try {
            // 1. Partition table and boot code in the first 1 MiB.
            report(VentoyStage.PARTITION_TABLE, 0L, 1L, 0f, force = true)
            ensureNotCancelled(isCancelled)
            val bootCode = createBootCode(bootImg, useGpt)
            if (useGpt) {
                val gpt = buildGpt(layout, diskSectors, bootCode)
                writeAll(device, 0L, gpt.protectiveMbr)
                processedBytes += gpt.protectiveMbr.size
                writeAll(device, SECTOR_SIZE.toLong(), gpt.primaryHeader)
                processedBytes += gpt.primaryHeader.size
                writeAll(device, 2L * SECTOR_SIZE, gpt.primaryEntries)
                processedBytes += gpt.primaryEntries.size
                writeAll(device, (diskSectors - 33L) * SECTOR_SIZE, gpt.backupEntries)
                processedBytes += gpt.backupEntries.size
                writeAll(device, (diskSectors - 1L) * SECTOR_SIZE, gpt.backupHeader)
                processedBytes += gpt.backupHeader.size
                verifyBootSector(device, 0L, expectGptProtective = true)
                verifyBootSector(device, 1L, expectGptHeader = true)
                verifyBootSector(device, diskSectors - 1L, expectGptHeader = true)
            } else {
                val mbr = buildMbr(layout, bootCode)
                writeAll(device, 0L, mbr)
                processedBytes += mbr.size
                verifyBootSector(device, 0L, expectGptProtective = false)
            }
            report(VentoyStage.PARTITION_TABLE, 1L, 1L, 1f, force = true)

            // 2. GRUB core.img (1,048,064 bytes in the upstream 1.1.19 package).
            ensureNotCancelled(isCancelled)
            val coreTotal = coreBytes.toLong()
            report(VentoyStage.BOOTLOADER, 0L, coreTotal, 0f, force = true)
            val coreToWrite = if (useGpt) patchGrubCoreBlockList(coreImg, coreOffsetSector) else coreImg
            writeAll(device, coreOffsetSector * SECTOR_SIZE, coreToWrite, 0, coreBytes)
            processedBytes += coreBytes
            report(VentoyStage.BOOTLOADER, coreTotal, coreTotal, 1f, force = true)

            // 3. exFAT data partition metadata.
            ensureNotCancelled(isCancelled)
            var lastDataProgress = 0L
            formatDataPartition(device, layout, exfatPlan, exfatPlannedBytes, isCancelled) { done ->
                processedBytes += done - lastDataProgress
                lastDataProgress = done
                report(
                    VentoyStage.DATA_PARTITION,
                    done,
                    exfatPlannedBytes,
                    done.toFloat() / exfatPlannedBytes.toFloat(),
                )
            }
            report(VentoyStage.DATA_PARTITION, exfatPlannedBytes, exfatPlannedBytes, 1f, force = true)
            processedBytes += (exfatPlannedBytes - lastDataProgress).coerceAtLeast(0L)
            lastDataProgress = exfatPlannedBytes

            // 4. The unmodified 32 MiB Ventoy VTOYEFI partition image.
            report(VentoyStage.EFI_PARTITION, 0L, EFI_PARTITION_BYTES, 0f, force = true)
            var efiDone = 0L
            val efiStartByte = layout.part2StartSector * SECTOR_SIZE
            while (efiDone < EFI_PARTITION_BYTES) {
                ensureNotCancelled(isCancelled)
                val count = minOf(EFI_WRITE_CHUNK, (EFI_PARTITION_BYTES - efiDone).toInt())
                device.write(efiStartByte + efiDone, ventoyDiskImg, efiDone.toInt(), count)
                efiDone += count
                processedBytes += count
                report(
                    VentoyStage.EFI_PARTITION,
                    efiDone,
                    EFI_PARTITION_BYTES,
                    efiDone.toFloat() / EFI_PARTITION_BYTES.toFloat(),
                )
            }
            report(VentoyStage.EFI_PARTITION, EFI_PARTITION_BYTES, EFI_PARTITION_BYTES, 1f, force = true)

            // 5. Copy the selected ISO files directly into the exFAT data partition. Their
            // directory entries, allocation bitmap bits and root-directory FAT chain were
            // written in step 3; file data is not written until VTOYEFI is complete.
            val copiedIsoFiles = ArrayList<CopiedIsoInfo>(exfatPlan.files.size)
            val isoRuntime = ArrayList<IsoRuntimeSample>(exfatPlan.files.size)
            if (hasIsos) {
                report(
                    VentoyStage.COPYING_ISOS, 0L, exfatPlan.isoBytesTotal, 0f, force = true,
                    currentFile = exfatPlan.files.first().name, fileIndex = 1, fileCount = exfatPlan.files.size,
                )
                var isoCopiedBytes = 0L
                for ((index, planned) in exfatPlan.files.withIndex()) {
                    ensureNotCancelled(isCancelled)
                    val source = isoSources[index]
                    val sampleLength = minOf(SECTOR_SIZE.toLong(), planned.sizeBytes).toInt()
                    val firstSample = ByteArray(SECTOR_SIZE)
                    val dataByteOffset = clusterDataByteOffset(layout, exfatPlan, planned.firstCluster)
                    var fileDone = 0L
                    val stream = try {
                        source.openSource()
                    } catch (e: IOException) {
                        throw FlashException("Couldn't open ${planned.name}: ${e.message ?: "read error"}", e)
                    }
                    stream.use { input ->
                        val buffer = ByteArray(COPY_CHUNK_BYTES)
                        while (fileDone < planned.sizeBytes) {
                            ensureNotCancelled(isCancelled)
                            val want = minOf(buffer.size.toLong(), planned.sizeBytes - fileDone).toInt()
                            var filled = 0
                            while (filled < want) {
                                val read = try {
                                    input.read(buffer, filled, want - filled)
                                } catch (e: IOException) {
                                    throw FlashException("Couldn't read ${planned.name}: ${e.message ?: "read error"}", e)
                                }
                                if (read < 0) break
                                filled += read
                            }
                            if (filled < want) {
                                throw FlashException(
                                    "${planned.name} ended early while copying. The file may have changed; select it again.",
                                )
                            }
                            if (fileDone == 0L) buffer.copyInto(firstSample, 0, 0, minOf(sampleLength, filled))
                            val writeLength = ((filled + SECTOR_SIZE - 1) / SECTOR_SIZE) * SECTOR_SIZE
                            if (writeLength > filled) buffer.fill(0, filled, writeLength)
                            device.write(dataByteOffset + fileDone, buffer, 0, writeLength)
                            fileDone += filled
                            isoCopiedBytes += filled
                            processedBytes += filled
                            report(
                                VentoyStage.COPYING_ISOS, isoCopiedBytes, exfatPlan.isoBytesTotal,
                                isoCopiedBytes.toFloat() / exfatPlan.isoBytesTotal.toFloat(),
                                currentFile = planned.name, fileIndex = index + 1, fileCount = exfatPlan.files.size,
                            )
                        }
                        val extra = try {
                            input.read()
                        } catch (e: IOException) {
                            throw FlashException("Couldn't read ${planned.name}: ${e.message ?: "read error"}", e)
                        }
                        if (extra >= 0) {
                            throw FlashException("${planned.name} grew while copying. Select the file again.")
                        }
                    }
                    copiedIsoFiles += CopiedIsoInfo(planned.name, planned.sizeBytes)
                    isoRuntime += IsoRuntimeSample(planned, dataByteOffset, firstSample, sampleLength)
                    report(
                        VentoyStage.COPYING_ISOS, isoCopiedBytes, exfatPlan.isoBytesTotal,
                        isoCopiedBytes.toFloat() / exfatPlan.isoBytesTotal.toFloat(), force = true,
                        currentFile = planned.name, fileIndex = index + 1, fileCount = exfatPlan.files.size,
                    )
                }
            }

            // 6. Make writes durable and verify samples from every written region.
            ensureNotCancelled(isCancelled)
            device.flush()
            val verifyTotal = 7L + isoRuntime.size * 2L
            var verified = 0L
            report(VentoyStage.VERIFY, 0L, verifyTotal, 0f, force = true)
            verifyBootSector(device, 0L, expectGptProtective = useGpt, expectMbrLayout = !useGpt)
            verified++
            if (useGpt) {
                verifyBootSector(device, 1L, expectGptHeader = true)
                verified++
                verifyBootSector(device, diskSectors - 1L, expectGptHeader = true)
                verified++
            } else {
                verified++ // MBR has no backup header.
                verified++
            }
            verifySample(device, (coreOffsetSector * SECTOR_SIZE), coreToWrite, 0, "core.img start")
            verified++
            verifySample(device, (coreOffsetSector + coreSectors - 1L) * SECTOR_SIZE, coreToWrite, coreBytes - SECTOR_SIZE, "core.img end")
            verified++
            val exfatBoot = readSector(device, layout.part1StartSector * SECTOR_SIZE)
            if (!exfatBoot.copyOfRange(3, 11).contentEquals("EXFAT   ".toByteArray(StandardCharsets.US_ASCII)) ||
                exfatBoot[510] != 0x55.toByte() || exfatBoot[511] != 0xAA.toByte()
            ) {
                throw FlashException("Ventoy verification failed: the exFAT boot sector was not retained.")
            }
            verified++
            verifySample(device, layout.part2StartSector * SECTOR_SIZE, ventoyDiskImg, 0, "VTOYEFI start")
            verifySample(
                device,
                (layout.part2StartSector + EFI_PARTITION_SECTORS / 2L) * SECTOR_SIZE,
                ventoyDiskImg,
                (EFI_PARTITION_BYTES / 2L).toInt(),
                "VTOYEFI middle",
            )
            verifySample(
                device,
                (layout.part2EndSector) * SECTOR_SIZE,
                ventoyDiskImg,
                (EFI_PARTITION_BYTES - SECTOR_SIZE).toInt(),
                "VTOYEFI end",
            )
            verified++ // The three VTOYEFI samples form the final verification group.
            val rootDirectoryByteOffset = exfatClusterByteOffset(layout, exfatPlan, exfat.rootDirFirstCluster.toLong())
            for (sample in isoRuntime) {
                ensureNotCancelled(isCancelled)
                verifyBytesAt(
                    device,
                    rootDirectoryByteOffset + sample.planned.rootSlot.toLong() * 32L,
                    sample.planned.entrySet,
                    "ISO directory entry for ${sample.planned.name}",
                )
                verified++
                verifyBytesAt(
                    device,
                    sample.dataByteOffset,
                    sample.firstSample,
                    "copied data for ${sample.planned.name}",
                    sample.sampleLength,
                )
                verified++
                report(
                    VentoyStage.VERIFY, verified, verifyTotal, verified.toFloat() / verifyTotal.toFloat(),
                )
            }
            ensureNotCancelled(isCancelled)
            device.flush()
            report(VentoyStage.VERIFY, verifyTotal, verifyTotal, 1f, force = true)

            val durationMillis = ((nanoClock() - startedAt).coerceAtLeast(0L)) / 1_000_000L
            val averageSpeed = if (durationMillis > 0L) (processedBytes * 1000L) / durationMillis else 0L
            return VentoyInstallResult(
                style = style,
                layout = layout,
                dataPartitionBytes = layout.part1SectorCount * SECTOR_SIZE,
                efiPartitionBytes = EFI_PARTITION_BYTES,
                durationMillis = durationMillis,
                averageBytesPerSecond = averageSpeed,
                totalBytesWritten = processedBytes,
                copiedIsoFiles = copiedIsoFiles,
            )
        } catch (e: FlashCancelledException) {
            runCatching { device.flush() }
            throw e
        }
    }

    private data class IsoRuntimeSample(
        val planned: PlannedIsoFile,
        val dataByteOffset: Long,
        val firstSample: ByteArray,
        val sampleLength: Int,
    )

    private fun requirePayloadSizes(bootImg: ByteArray, coreImg: ByteArray, ventoyDiskImg: ByteArray, coreBytes: Int) {
        if (bootImg.size < MBR_BOOT_CODE_BYTES) throw FlashException("The bundled Ventoy boot image is invalid.")
        if (coreImg.size < coreBytes) throw FlashException("The bundled Ventoy core image is invalid.")
        if (ventoyDiskImg.size != EFI_PARTITION_BYTES.toInt()) {
            throw FlashException("The bundled Ventoy EFI image must be exactly 32 MiB.")
        }
    }

    private fun ensureNotCancelled(isCancelled: () -> Boolean) {
        if (isCancelled()) throw FlashCancelledException()
    }

    private fun formatDataPartition(
        device: BlockDevice,
        layout: VentoyLayout,
        plan: VentoyExFatPlan,
        plannedBytes: Long,
        isCancelled: () -> Boolean,
        onBytes: (Long) -> Unit,
    ) {
        val part1Start = layout.part1StartSector
        val spc = plan.sectorsPerCluster
        val exfat = plan.volume
        var done = 0L
        fun wrote(count: Int, data: ByteArray, sectorOffset: Long) {
            writeAll(device, (part1Start + sectorOffset) * SECTOR_SIZE, data)
            done += count
            onBytes(done)
        }

        val mainBoot = VentoyExFatFormatter.buildMainBootRegion(
            partitionStartSector = part1Start,
            volumeLengthSectors = layout.part1SectorCount,
            sectorsPerCluster = spc,
            fatLengthSectors = exfat.fatLengthSectors,
            clusterHeapOffsetSectors = exfat.clusterHeapOffsetSectors,
        )
        ensureNotCancelled(isCancelled)
        wrote(mainBoot.size, mainBoot, 0L)
        val bootSector = readSector(device, part1Start * SECTOR_SIZE)
        if (!bootSector.copyOfRange(3, 11).contentEquals("EXFAT   ".toByteArray(StandardCharsets.US_ASCII)) ||
            bootSector[510] != 0x55.toByte() || bootSector[511] != 0xAA.toByte()
        ) {
            throw FlashException("The exFAT boot sector didn't persist on the drive. Check the USB connection.")
        }

        val backupBoot = VentoyExFatFormatter.buildBackupBootRegion(mainBoot)
        ensureNotCancelled(isCancelled)
        wrote(backupBoot.size, backupBoot, 12L)

        var fatSector = 0
        while (fatSector < exfat.fatLengthSectors) {
            ensureNotCancelled(isCancelled)
            val count = minOf(2048, exfat.fatLengthSectors - fatSector)
            val fatChunk = VentoyExFatFormatter.buildFatRange(
                exfat, fatSector, count, rootClusterCount = plan.rootClusterCount,
            )
            wrote(fatChunk.size, fatChunk, VentoyExFatFormatter.FAT_OFFSET_SECTORS.toLong() + fatSector)
            fatSector += count
        }

        val bitmapOffset = exfat.clusterHeapOffsetSectors + (exfat.bitmapFirstCluster - 2L) * spc
        val bitmap = VentoyExFatFormatter.buildAllocationBitmap(spc, exfat, plan.usedClusterCount)
        ensureNotCancelled(isCancelled)
        wrote(bitmap.size, bitmap, bitmapOffset)

        val upcaseOffset = exfat.clusterHeapOffsetSectors + (exfat.upcaseFirstCluster - 2L) * spc
        val upcase = VentoyExFatFormatter.buildUpcaseTable(spc, exfat.upcaseClusterCount)
        ensureNotCancelled(isCancelled)
        wrote(upcase.size, upcase, upcaseOffset)

        val rootOffset = exfat.clusterHeapOffsetSectors + (exfat.rootDirFirstCluster - 2L) * spc
        val root = VentoyExFatPlanner.buildRootDirectory(plan)
        ensureNotCancelled(isCancelled)
        wrote(root.size, root, rootOffset)
        check(done == plannedBytes) { "exFAT progress mismatch: $done != $plannedBytes" }
    }

    private fun exfatClusterByteOffset(layout: VentoyLayout, plan: VentoyExFatPlan, cluster: Long): Long {
        require(cluster >= 2L) { "Invalid exFAT cluster $cluster" }
        val clusterOffsetSectors = plan.volume.clusterHeapOffsetSectors + (cluster - 2L) * plan.sectorsPerCluster
        return (layout.part1StartSector + clusterOffsetSectors) * SECTOR_SIZE
    }

    private fun clusterDataByteOffset(layout: VentoyLayout, plan: VentoyExFatPlan, firstCluster: Int): Long =
        exfatClusterByteOffset(layout, plan, firstCluster.toLong())

    private fun createBootCode(bootImg: ByteArray, useGpt: Boolean): ByteArray {
        val code = bootImg.copyOf(MBR_BOOT_CODE_BYTES)
        if (useGpt) writeLeLong(code, BOOT_IMG_KERNEL_SECTOR_OFFSET, CORE_OFFSET_GPT_SECTOR)
        // Upstream Ventoy replaces these fields with fresh random disk identifiers after
        // copying boot.img, so every prepared drive gets a distinct identity.
        val uuid = ByteArray(16).also(random::nextBytes)
        uuid.copyInto(code, 384)
        val signature = ByteArray(4).also(random::nextBytes)
        signature.copyInto(code, 440)
        return code
    }

    private fun buildMbr(layout: VentoyLayout, bootCode: ByteArray): ByteArray {
        val mbr = ByteArray(SECTOR_SIZE)
        bootCode.copyInto(mbr, 0, 0, MBR_BOOT_CODE_BYTES)
        writeMbrPartitionEntry(mbr, 446, active = 0x80, type = 0x07, startLba = layout.part1StartSector, sectorCount = layout.part1SectorCount)
        writeMbrPartitionEntry(mbr, 462, active = 0x00, type = 0xEF, startLba = layout.part2StartSector, sectorCount = layout.part2SectorCount)
        mbr[510] = 0x55
        mbr[511] = 0xAA.toByte()
        return mbr
    }

    private fun buildProtectiveMbr(diskSectors: Long, bootCode: ByteArray): ByteArray {
        val mbr = ByteArray(SECTOR_SIZE)
        bootCode.copyInto(mbr, 0, 0, MBR_BOOT_CODE_BYTES)
        val offset = 446
        mbr[offset] = 0
        mbr[offset + 1] = 0
        mbr[offset + 2] = 0x02
        mbr[offset + 3] = 0
        mbr[offset + 4] = 0xEE.toByte()
        mbr[offset + 5] = 0xFF.toByte()
        mbr[offset + 6] = 0xFF.toByte()
        mbr[offset + 7] = 0xFF.toByte()
        writeLeInt(mbr, offset + 8, 1)
        writeLeInt(mbr, offset + 12, minOf(diskSectors - 1L, 0xFFFF_FFFFL).toInt())
        mbr[510] = 0x55
        mbr[511] = 0xAA.toByte()
        return mbr
    }

    private fun writeMbrPartitionEntry(
        mbr: ByteArray,
        offset: Int,
        active: Int,
        type: Int,
        startLba: Long,
        sectorCount: Long,
    ) {
        val maxMbrLba = 0xFFFF_FFFFL
        val endLba = startLba + sectorCount - 1L
        require(startLba >= 0L && sectorCount > 0L && startLba <= maxMbrLba && sectorCount <= maxMbrLba && endLba <= maxMbrLba) {
            "MBR supports only 32-bit LBA; use GPT for large drives"
        }
        var heads = 255
        val sectorsPerTrack = 63
        val startCyl = (startLba / sectorsPerTrack / heads).toInt()
        val startHead = ((startLba / sectorsPerTrack) % heads).toInt()
        val startSector = (startLba % sectorsPerTrack).toInt() + 1
        val endCyl = (endLba / sectorsPerTrack / heads).toInt()
        val endHead = ((endLba / sectorsPerTrack) % heads).toInt()
        val endSector = (endLba % sectorsPerTrack).toInt() + 1
        mbr[offset] = active.toByte()
        mbr[offset + 1] = startHead.toByte()
        mbr[offset + 2] = (startSector or ((startCyl shr 8) shl 6)).toByte()
        mbr[offset + 3] = (startCyl and 0xFF).toByte()
        mbr[offset + 4] = type.toByte()
        mbr[offset + 5] = endHead.toByte()
        mbr[offset + 6] = (endSector or ((endCyl shr 8) shl 6)).toByte()
        mbr[offset + 7] = (endCyl and 0xFF).toByte()
        writeLeInt(mbr, offset + 8, startLba.toInt())
        writeLeInt(mbr, offset + 12, sectorCount.toInt())
    }

    private data class GptStructures(
        val protectiveMbr: ByteArray,
        val primaryHeader: ByteArray,
        val primaryEntries: ByteArray,
        val backupEntries: ByteArray,
        val backupHeader: ByteArray,
    )

    private fun buildGpt(layout: VentoyLayout, diskSectors: Long, bootCode: ByteArray): GptStructures {
        require(diskSectors > 128L) { "Disk too small for GPT" }
        val basicDataGuid = UUID.fromString("EBD0A0A2-B9E5-4433-87C0-68B6B72699C7")
        val entries = ByteArray(128 * 128)
        writeGptPartitionEntry(
            entries, 0, basicDataGuid, UUID(random.nextLong(), random.nextLong()),
            layout.part1StartSector, layout.part1EndSector, 0L, VentoyExFatFormatter.VOLUME_LABEL,
        )
        writeGptPartitionEntry(
            entries, 1, basicDataGuid, UUID(random.nextLong(), random.nextLong()),
            layout.part2StartSector, layout.part2EndSector, Long.MIN_VALUE, "VTOYEFI",
        )
        val entriesCrc = crc32(entries)
        val diskGuid = UUID(random.nextLong(), random.nextLong())
        val primaryHeader = buildGptHeader(
            currentLba = 1L,
            backupLba = diskSectors - 1L,
            firstUsableLba = 34L,
            lastUsableLba = diskSectors - 34L,
            diskGuid = diskGuid,
            partitionEntryLba = 2L,
            partitionEntryArrayCrc32 = entriesCrc,
        )
        val backupHeader = buildGptHeader(
            currentLba = diskSectors - 1L,
            backupLba = 1L,
            firstUsableLba = 34L,
            lastUsableLba = diskSectors - 34L,
            diskGuid = diskGuid,
            partitionEntryLba = diskSectors - 33L,
            partitionEntryArrayCrc32 = entriesCrc,
        )
        return GptStructures(
            protectiveMbr = buildProtectiveMbr(diskSectors, bootCode),
            primaryHeader = primaryHeader,
            primaryEntries = entries,
            backupEntries = entries.copyOf(),
            backupHeader = backupHeader,
        )
    }

    private fun buildGptHeader(
        currentLba: Long,
        backupLba: Long,
        firstUsableLba: Long,
        lastUsableLba: Long,
        diskGuid: UUID,
        partitionEntryLba: Long,
        partitionEntryArrayCrc32: Long,
    ): ByteArray {
        val header = ByteArray(SECTOR_SIZE)
        val le = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        "EFI PART".toByteArray(StandardCharsets.US_ASCII).copyInto(header, 0)
        le.putInt(8, 0x00010000)
        le.putInt(12, 92)
        le.putLong(24, currentLba)
        le.putLong(32, backupLba)
        le.putLong(40, firstUsableLba)
        le.putLong(48, lastUsableLba)
        putGuidLe(le, 56, diskGuid)
        le.putLong(72, partitionEntryLba)
        le.putInt(80, 128)
        le.putInt(84, 128)
        le.putInt(88, partitionEntryArrayCrc32.toInt())
        le.putInt(16, crc32(header, 0, 92).toInt())
        return header
    }

    private fun writeGptPartitionEntry(
        entries: ByteArray,
        index: Int,
        typeGuid: UUID,
        uniqueGuid: UUID,
        firstLba: Long,
        lastLba: Long,
        attributes: Long,
        name: String,
    ) {
        val offset = index * 128
        val le = ByteBuffer.wrap(entries).order(ByteOrder.LITTLE_ENDIAN)
        putGuidLe(le, offset, typeGuid)
        putGuidLe(le, offset + 16, uniqueGuid)
        le.putLong(offset + 32, firstLba)
        le.putLong(offset + 40, lastLba)
        le.putLong(offset + 48, attributes)
        val nameBytes = name.toByteArray(StandardCharsets.UTF_16LE)
        nameBytes.copyInto(entries, offset + 56, 0, minOf(nameBytes.size, 72))
    }

    private fun putGuidLe(buffer: ByteBuffer, offset: Int, guid: UUID) {
        buffer.putInt(offset, (guid.mostSignificantBits ushr 32).toInt())
        buffer.putShort(offset + 4, (guid.mostSignificantBits ushr 16).toShort())
        buffer.putShort(offset + 6, guid.mostSignificantBits.toShort())
        val least = guid.leastSignificantBits
        for (index in 0 until 8) {
            buffer.put(offset + 8 + index, (least ushr (56 - index * 8)).toByte())
        }
    }

    private fun patchGrubCoreBlockList(coreImg: ByteArray, coreOffset: Long): ByteArray {
        val patched = coreImg.copyOf()
        writeLeLong(patched, CORE_IMG_BLOCKLIST_OFFSET, coreOffset + 1L)
        return patched
    }

    private fun writeAll(device: BlockDevice, byteOffset: Long, data: ByteArray, dataOffset: Int = 0, length: Int = data.size) {
        require(byteOffset >= 0L && byteOffset % SECTOR_SIZE == 0L) { "Unaligned Ventoy write: $byteOffset" }
        require(dataOffset >= 0 && length > 0 && length % SECTOR_SIZE == 0 && dataOffset + length <= data.size) {
            "Invalid Ventoy write length: $length"
        }
        var sent = 0
        while (sent < length) {
            val count = minOf(WRITE_CHUNK_BYTES, length - sent)
            device.write(byteOffset + sent, data, dataOffset + sent, count)
            sent += count
        }
    }

    private fun readSector(device: BlockDevice, byteOffset: Long): ByteArray {
        val buffer = ByteArray(SECTOR_SIZE)
        device.read(byteOffset, buffer)
        return buffer
    }

    private fun verifyBootSector(
        device: BlockDevice,
        lba: Long,
        expectGptProtective: Boolean = false,
        expectGptHeader: Boolean = false,
        expectMbrLayout: Boolean = false,
    ) {
        val sector = readSector(device, lba * SECTOR_SIZE)
        if (expectGptHeader) {
            if (!sector.copyOfRange(0, 8).contentEquals("EFI PART".toByteArray(StandardCharsets.US_ASCII))) {
                throw FlashException("Ventoy verification failed: GPT header missing at LBA $lba.")
            }
            return
        }
        if (sector[510] != 0x55.toByte() || sector[511] != 0xAA.toByte()) {
            throw FlashException("Ventoy verification failed: boot signature missing at LBA $lba.")
        }
        if (expectGptProtective) {
            if (sector[450].toInt() and 0xFF != 0xEE) {
                throw FlashException("Ventoy verification failed: protective MBR is missing.")
            }
        }
        if (expectMbrLayout) {
            val part1Type = sector[450].toInt() and 0xFF
            val part2Type = sector[466].toInt() and 0xFF
            if (part1Type != 0x07 || part2Type != 0xEF) {
                throw FlashException("Ventoy verification failed: the MBR partition table didn't persist.")
            }
        }
    }

    private fun verifySample(
        device: BlockDevice,
        byteOffset: Long,
        source: ByteArray,
        sourceOffset: Int,
        label: String,
    ) {
        val actual = readSector(device, byteOffset)
        for (index in 0 until SECTOR_SIZE) {
            if (actual[index] != source[sourceOffset + index]) {
                throw FlashException("Ventoy verification failed: $label does not match what was written.")
            }
        }
    }

    private fun verifyBytesAt(
        device: BlockDevice,
        byteOffset: Long,
        expected: ByteArray,
        label: String,
        expectedLength: Int = expected.size,
    ) {
        val alignedStart = byteOffset - (byteOffset % SECTOR_SIZE)
        val prefix = (byteOffset - alignedStart).toInt()
        val needed = prefix + expectedLength
        val buffer = ByteArray(((needed + SECTOR_SIZE - 1) / SECTOR_SIZE) * SECTOR_SIZE)
        device.read(alignedStart, buffer)
        for (index in 0 until expectedLength) {
            if (buffer[prefix + index] != expected[index]) {
                throw FlashException("Ventoy verification failed: $label does not match what was written.")
            }
        }
    }

    private fun writeLeInt(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeLeLong(target: ByteArray, offset: Int, value: Long) {
        for (index in 0 until 8) target[offset + index] = ((value ushr (index * 8)) and 0xFF).toByte()
    }

    private fun crc32(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): Long {
        val crc = CRC32()
        crc.update(bytes, offset, length)
        return crc.value
    }

    companion object {
        const val SECTOR_SIZE = 512
        const val DATA_START_SECTOR = 2048L
        const val ALIGNMENT_SECTORS = 8L
        const val EFI_PARTITION_SECTORS = 65_536L
        const val EFI_PARTITION_BYTES = EFI_PARTITION_SECTORS * SECTOR_SIZE
        const val CORE_SECTORS_MBR = 2047
        const val CORE_SECTORS_GPT = 2014
        const val CORE_OFFSET_MBR_SECTOR = 1L
        const val CORE_OFFSET_GPT_SECTOR = 34L
        const val MBR_BOOT_CODE_BYTES = 446
        private const val BOOT_IMG_KERNEL_SECTOR_OFFSET = 0x5C
        private const val CORE_IMG_BLOCKLIST_OFFSET = 0x1F4
        private const val WRITE_CHUNK_BYTES = 128 * 1024
        private const val EFI_WRITE_CHUNK = 128 * 1024
        private const val COPY_CHUNK_BYTES = 512 * 1024

        fun computeLayout(
            diskSectors: Long,
            style: VentoyPartitionStyle,
            reserveSectors: Long = 0L,
        ): VentoyLayout {
            require(reserveSectors >= 0L) { "Reserved space cannot be negative" }
            require(style == VentoyPartitionStyle.GPT || diskSectors <= 0xFFFF_FFFFL) {
                "MBR cannot address more than 2 TB; use GPT."
            }
            val useGpt = style == VentoyPartitionStyle.GPT
            val gptOverhead = if (useGpt) 34L else 0L
            val usableEndExclusive = diskSectors - reserveSectors - gptOverhead
            require(diskSectors > DATA_START_SECTOR + EFI_PARTITION_SECTORS + gptOverhead) {
                "Disk is too small for Ventoy"
            }
            require(usableEndExclusive > DATA_START_SECTOR + EFI_PARTITION_SECTORS) {
                "Reserved space leaves no room for Ventoy"
            }
            var part1End = usableEndExclusive - EFI_PARTITION_SECTORS - 1L
            var part2Start = part1End + 1L
            val misalignment = (part2Start % ALIGNMENT_SECTORS).toInt()
            if (misalignment != 0) {
                part1End -= misalignment
                part2Start = part1End + 1L
            }
            require(part1End >= DATA_START_SECTOR) { "Disk is too small for the Ventoy data partition" }
            val part2End = part2Start + EFI_PARTITION_SECTORS - 1L
            val part1Count = part1End - DATA_START_SECTOR + 1L
            val spc = VentoyExFatFormatter.sectorsPerCluster(part1Count)
            VentoyExFatFormatter.computeVolumeLayout(part1Count, spc)
            return VentoyLayout(
                part1StartSector = DATA_START_SECTOR,
                part1EndSector = part1End,
                part2StartSector = part2Start,
                part2EndSector = part2End,
                part1SectorCount = part1Count,
                part2SectorCount = EFI_PARTITION_SECTORS,
            )
        }

        fun fit(capacityBytes: Long, blockSize: Int, style: VentoyPartitionStyle): VentoyFit {
            if (blockSize != SECTOR_SIZE) {
                return VentoyFit.NotReady(
                    "Ventoy mode needs a 512-byte-sector drive; this drive reports $blockSize-byte sectors.",
                )
            }
            if (capacityBytes <= 0L) return VentoyFit.NotReady("The drive reported no usable storage capacity.")
            val diskSectors = capacityBytes / SECTOR_SIZE
            if (style == VentoyPartitionStyle.MBR && diskSectors > 0xFFFF_FFFFL) {
                return VentoyFit.NotReady("Drives over 2 TB need the GPT layout in Ventoy mode.")
            }
            val layout = runCatching { computeLayout(diskSectors, style, 0L) }.getOrNull()
                ?: return VentoyFit.NotReady("This drive is too small for Ventoy. Use a drive of at least 64 MB.")
            return VentoyFit.Ready(layout)
        }

    }
}
