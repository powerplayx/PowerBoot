package com.powerboot.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.powerboot.app.core.Formatters
import com.powerboot.app.core.VentoyStage
import com.powerboot.app.data.VentoyAssets
import com.powerboot.app.ui.FlashOperationUi
import com.powerboot.app.ui.components.BrandHeader
import com.powerboot.app.ui.components.GradientActionButton
import com.powerboot.app.ui.components.HeroStatusOrb
import com.powerboot.app.ui.components.IconBadge
import com.powerboot.app.ui.components.MetricCell
import com.powerboot.app.ui.components.NoticeBox
import com.powerboot.app.ui.components.NoticeTone
import com.powerboot.app.ui.components.Panel
import com.powerboot.app.ui.components.QuietActionButton
import com.powerboot.app.ui.components.ThinDivider
import com.powerboot.app.ui.theme.BrightCyan
import com.powerboot.app.ui.theme.DangerRed
import com.powerboot.app.ui.theme.ElectricBlue
import com.powerboot.app.ui.theme.IceBlue
import com.powerboot.app.ui.theme.InfoDeep
import com.powerboot.app.ui.theme.NavyRaised
import com.powerboot.app.ui.theme.OutlineBlue
import com.powerboot.app.ui.theme.OutlineSoft
import com.powerboot.app.ui.theme.SuccessGreen
import com.powerboot.app.ui.theme.TextMuted
import com.powerboot.app.ui.theme.TextPrimary
import com.powerboot.app.ui.theme.TextSecondary
import com.powerboot.app.ui.theme.WarningAmber
import com.powerboot.app.ui.theme.WarningDeep

private fun ventoyStagesFor(operation: FlashOperationUi.RunningVentoy): List<VentoyStage> = buildList {
    add(VentoyStage.PREPARING)
    add(VentoyStage.PARTITION_TABLE)
    add(VentoyStage.BOOTLOADER)
    add(VentoyStage.DATA_PARTITION)
    add(VentoyStage.EFI_PARTITION)
    if (operation.isoCount > 0) add(VentoyStage.COPYING_ISOS)
    add(VentoyStage.VERIFY)
}

@Composable
fun VentoyProgressScreen(
    operation: FlashOperationUi.RunningVentoy,
    onRequestStop: () -> Unit,
) {
    var showStopDialog by remember { mutableStateOf(false) }
    BackHandler {
        if (!operation.isCancelling) showStopDialog = true
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 28.dp),
        ) {
            BrandHeader()
            Spacer(Modifier.height(28.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                OperationProgressRing(
                    fraction = operation.overallFraction,
                    isCancelling = operation.isCancelling,
                    size = 238.dp,
                )
                Spacer(Modifier.height(25.dp))
                Text(
                    text = if (operation.isCancelling) "STOPPING SAFELY" else ventoyStageLabel(operation.stage),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.7.sp),
                    color = if (operation.isCancelling) WarningAmber else BrightCyan,
                )
                Spacer(Modifier.height(9.dp))
                Text(
                    text = if (operation.isCancelling) "Finishing the current write" else operation.stage.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "Ventoy ${VentoyAssets.VERSION}  ·  ${operation.partitionStyle.title}  ·  ${operation.driveName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    text = if (operation.isCancelling) {
                        "PowerBoot will sync and release the drive before stopping."
                    } else {
                        ventoyStageDetail(operation)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(24.dp))
            Panel(padding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricCell(
                        label = "Speed",
                        value = if (operation.speedBytesPerSecond > 0L) {
                            Formatters.speed(operation.speedBytesPerSecond)
                        } else {
                            "—"
                        },
                        modifier = Modifier.weight(1f),
                        valueColor = BrightCyan,
                        align = TextAlign.Center,
                    )
                    VentoyMetricDivider()
                    MetricCell(
                        label = "Elapsed",
                        value = Formatters.duration(operation.elapsedMillis),
                        modifier = Modifier.weight(1f),
                        align = TextAlign.Center,
                    )
                    VentoyMetricDivider()
                    MetricCell(
                        label = "Remaining",
                        value = when {
                            operation.stage == VentoyStage.VERIFY || operation.overallFraction >= 1f -> "Almost done"
                            operation.etaSeconds == null -> "Calculating…"
                            else -> Formatters.eta(operation.etaSeconds)
                        },
                        modifier = Modifier.weight(1f),
                        align = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Panel(padding = 12.dp) {
                VentoyStageTimeline(operation)
            }
            Spacer(Modifier.height(14.dp))
            NoticeBox(
                text = if (operation.stage == VentoyStage.COPYING_ISOS) {
                    "Keep PowerBoot open and the cable connected. Interrupting the ISO copy can leave incomplete files on the drive that may fail to boot."
                } else {
                    "Keep PowerBoot open and the cable connected. Ventoy is rewriting the partition table and boot sectors; interrupting it can leave the drive incomplete."
                },
                tone = NoticeTone.WARNING,
                title = "Leave the drive plugged in",
            )
            Spacer(Modifier.height(16.dp))
            QuietActionButton(
                text = if (operation.isCancelling) "Stopping safely…" else "Stop install",
                icon = Icons.Rounded.StopCircle,
                onClick = { showStopDialog = true },
                enabled = !operation.isCancelling,
                tint = DangerRed,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Stopping leaves the drive partially written. You'll need to install Ventoy again.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showStopDialog && !operation.isCancelling) {
        StopOperationDialog(
            title = "Stop Ventoy install?",
            message = "The drive may be left partially overwritten and unable to boot. Reconnect it and run the Ventoy install again before using it.",
            stopLabel = "Stop anyway",
            keepLabel = "Keep installing",
            onDismiss = { showStopDialog = false },
            onConfirm = {
                showStopDialog = false
                onRequestStop()
            },
        )
    }
}

@Composable
private fun VentoyMetricDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(36.dp)
            .background(OutlineSoft.copy(alpha = 0.8f)),
    )
}

private fun ventoyStageLabel(stage: VentoyStage): String = when (stage) {
    VentoyStage.PREPARING -> "PREPARING VENTOY FILES"
    VentoyStage.PARTITION_TABLE -> "PARTITION TABLE"
    VentoyStage.BOOTLOADER -> "BOOTLOADER"
    VentoyStage.DATA_PARTITION -> "EXFAT DATA PARTITION"
    VentoyStage.EFI_PARTITION -> "VTOYEFI BOOT FILES"
    VentoyStage.COPYING_ISOS -> "COPYING ISO FILES"
    VentoyStage.VERIFY -> "VERIFYING"
}

private fun ventoyStageDetail(operation: FlashOperationUi.RunningVentoy): String = when (operation.stage) {
    VentoyStage.PREPARING -> "Loading and checking the bundled Ventoy files (SHA-256)."
    VentoyStage.PARTITION_TABLE -> "Writing the ${operation.partitionStyle.title} partition table and boot code."
    VentoyStage.BOOTLOADER -> "${Formatters.bytes(operation.stageDoneBytes)} of ${Formatters.bytes(operation.stageTotalBytes)} written"
    VentoyStage.DATA_PARTITION ->
        "Creating exFAT structures · ${Formatters.bytes(operation.stageDoneBytes)} of ${Formatters.bytes(operation.stageTotalBytes)}"
    VentoyStage.EFI_PARTITION -> "${Formatters.bytes(operation.stageDoneBytes)} of ${Formatters.bytes(operation.stageTotalBytes)} written"
    VentoyStage.COPYING_ISOS -> {
        val name = operation.isoName
        if (name != null && operation.isoIndex > 0) {
            "Copying $name (${operation.isoIndex} of ${operation.isoCount}) · " +
                "${Formatters.bytes(operation.stageDoneBytes)} of ${Formatters.bytes(operation.stageTotalBytes)}"
        } else {
            "Writing ISO files into the exFAT data partition · " +
                "${Formatters.bytes(operation.stageDoneBytes)} of ${Formatters.bytes(operation.stageTotalBytes)}"
        }
    }
    VentoyStage.VERIFY -> if (operation.isoCount > 0) {
        "Checking sampled sectors of the partition table, bootloader, EFI image and copied ISO files."
    } else {
        "Checking sampled sectors of the partition table, bootloader and EFI image."
    }
}

@Composable
private fun VentoyStageTimeline(operation: FlashOperationUi.RunningVentoy) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ventoyStagesFor(operation).forEach { stage ->
            val complete = stage.ordinal < operation.stage.ordinal
            val active = stage == operation.stage
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) ElectricBlue.copy(alpha = 0.10f) else Color.Transparent)
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    complete -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Completed",
                        tint = SuccessGreen,
                        modifier = Modifier.size(20.dp),
                    )

                    active -> ActiveStageIndicator(
                        color = if (operation.isCancelling) WarningAmber else ElectricBlue,
                    )

                    else -> Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, OutlineBlue, CircleShape),
                    )
                }
                Spacer(Modifier.width(11.dp))
                Text(
                    text = stage.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 14.sp,
                    ),
                    color = when {
                        active -> TextPrimary
                        complete -> TextSecondary
                        else -> TextMuted
                    },
                    modifier = Modifier.weight(1f),
                )
                if (active) {
                    Text(
                        text = if (operation.isCancelling) "STOPPING" else "IN PROGRESS",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp, fontSize = 9.sp),
                        color = if (operation.isCancelling) WarningAmber else BrightCyan,
                    )
                }
            }
        }
    }
}

@Composable
fun VentoyResultScreen(
    operation: FlashOperationUi,
    onPrimary: () -> Unit,
    onViewActivity: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val success = operation as? FlashOperationUi.SucceededVentoy
    val failure = operation as? FlashOperationUi.FailedVentoy
    if (success == null && failure == null) return

    val accent = when {
        success != null -> SuccessGreen
        failure?.cancelledByUser == true -> WarningAmber
        else -> DangerRed
    }
    val label = when {
        success != null -> "VENTOY DRIVE READY"
        failure?.cancelledByUser == true -> "VENTOY INSTALL STOPPED"
        else -> "VENTOY INSTALL NOT COMPLETE"
    }
    val copiedIsoCount = success?.copiedIsoFiles?.size ?: 0
    val title = when {
        failure != null -> failure.title
        copiedIsoCount > 0 -> "Multi-ISO drive ready."
        else -> "Ventoy drive ready."
    }
    val description = when {
        failure != null -> failure.message
        copiedIsoCount > 0 -> "Ventoy ${success!!.ventoyVersion} is installed and $copiedIsoCount ISO file(s) were copied " +
            "straight into the Ventoy partition. Unplug the drive and boot your PC."
        else -> "Ventoy ${success!!.ventoyVersion} is installed. Add ISO files to the Ventoy partition later, " +
            "then choose one from the boot menu."
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 30.dp),
        ) {
            BrandHeader()
            Spacer(Modifier.height(26.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                    HeroStatusOrb(icon = Icons.Rounded.CheckCircle, tint = accent, size = 132.dp)
                    Icon(
                        imageVector = if (success != null) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(52.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.7.sp),
                    color = accent,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(9.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(23.dp))
            if (success != null) {
                VentoySuccessSummary(success)
            } else if (failure != null) {
                VentoyFailureSummary(failure)
            }
            Spacer(Modifier.height(19.dp))
            if (success != null) {
                GradientActionButton(
                    text = "Done",
                    icon = Icons.Rounded.CheckCircle,
                    trailingIcon = null,
                    onClick = onPrimary,
                )
            } else {
                GradientActionButton(
                    text = "Back to setup",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    trailingIcon = null,
                    onClick = onPrimary,
                )
            }
            Spacer(Modifier.height(10.dp))
            QuietActionButton(
                text = "View activity log",
                icon = Icons.Rounded.History,
                onClick = onViewActivity,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (success != null) {
                    "The ISO files live on the Ventoy partition independently of PowerBoot. Keep them there and just boot from the drive."
                } else {
                    "Nothing else on the phone was changed. You can reconnect the drive and start over at any time."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun VentoySuccessSummary(success: FlashOperationUi.SucceededVentoy) {
    Panel(padding = 17.dp) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "INSTALL SUMMARY",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                )
                IconBadge(
                    icon = Icons.Rounded.Verified,
                    tint = SuccessGreen,
                    background = InfoDeep,
                    size = 34.dp,
                    iconSize = 17.dp,
                )
            }
            Spacer(Modifier.height(11.dp))
            VentoyResultRow(
                label = "Target drive",
                title = success.driveName,
                subtitle = "${Formatters.bytes(success.driveCapacityBytes)} capacity",
            )
            ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
            VentoyResultRow(
                label = "Layout",
                title = "${success.partitionStyle.title} · exFAT data partition",
                subtitle = "${Formatters.bytes(success.dataPartitionBytes)} Ventoy data  ·  ${Formatters.bytes(success.efiPartitionBytes)} VTOYEFI",
            )
            ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
            VentoyResultRow(
                label = "Ventoy",
                title = "Ventoy ${success.ventoyVersion}",
                subtitle = "Official bundled boot files · Secure Boot chain included",
            )
            if (success.copiedIsoFiles.isNotEmpty()) {
                ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                val totalIsoBytes = success.copiedIsoFiles.sumOf { it.sizeBytes }
                VentoyResultRow(
                    label = "ISO files",
                    title = "${success.copiedIsoFiles.size} copied to the Ventoy partition",
                    subtitle = "${Formatters.bytes(totalIsoBytes)} total · ready to pick in Ventoy's boot menu",
                )
                Spacer(Modifier.height(9.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NavyRaised.copy(alpha = 0.55f),
                    contentColor = TextPrimary,
                    border = BorderStroke(1.dp, OutlineSoft.copy(alpha = 0.75f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 11.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        success.copiedIsoFiles.forEach { iso ->
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = BrightCyan,
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = iso.name,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = Formatters.bytes(iso.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                MetricCell(
                    label = "Duration",
                    value = Formatters.duration(success.durationMillis),
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "Avg. speed",
                    value = if (success.averageBytesPerSecond > 0L) {
                        Formatters.speed(success.averageBytesPerSecond)
                    } else {
                        "—"
                    },
                    modifier = Modifier.weight(1.15f),
                )
                MetricCell(
                    label = "Data partition",
                    value = Formatters.bytes(success.dataPartitionBytes),
                    modifier = Modifier.weight(1.1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(15.dp),
                color = InfoDeep.copy(alpha = 0.78f),
                contentColor = IceBlue,
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.24f)),
            ) {
                Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp)) {
                    Text(
                        text = "NEXT STEPS",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp, fontSize = 10.sp),
                        color = BrightCyan,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (success.copiedIsoFiles.isNotEmpty()) {
                        VentoyNextStep(1, "Unplug the drive and connect it to the PC you want to boot.")
                        Spacer(Modifier.height(8.dp))
                        VentoyNextStep(2, "Boot from this USB drive, then choose any of the copied ISO files from Ventoy's menu.")
                        Spacer(Modifier.height(8.dp))
                        VentoyNextStep(3, "To add more ISOs later, reconnect the drive to a PC and copy them into the Ventoy partition.")
                    } else {
                        VentoyNextStep(1, "Unplug and reconnect the drive so Android mounts the new Ventoy exFAT partition.")
                        Spacer(Modifier.height(8.dp))
                        VentoyNextStep(2, "Copy your ISO files onto that partition using Files or a PC. Multiple files and folders are fine.")
                        Spacer(Modifier.height(8.dp))
                        VentoyNextStep(3, "Boot the PC from this USB drive, then pick an ISO from Ventoy's menu.")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            NoticeBox(
                text = "On a Secure Boot PC, the first Ventoy boot may ask you to enroll Ventoy's key in MOK Manager. You can also disable Secure Boot in the firmware or choose another PC to finish that step.",
                tone = NoticeTone.WARNING,
                title = "Secure Boot may need a one-time setup",
            )
        }
    }
}

@Composable
private fun VentoyNextStep(number: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(ElectricBlue.copy(alpha = 0.18f))
                .border(1.dp, ElectricBlue.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = BrightCyan,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = IceBlue,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun VentoyFailureSummary(failure: FlashOperationUi.FailedVentoy) {
    Panel(padding = 17.dp) {
        Column {
            Text(
                text = "WHAT HAPPENED",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = TextMuted,
            )
            Spacer(Modifier.height(11.dp))
            VentoyResultRow(
                label = "Target drive",
                title = failure.driveName,
                subtitle = "The drive PowerBoot was preparing",
            )
            ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
            VentoyResultRow(
                label = "Requested layout",
                title = "${failure.partitionStyle.title} · Ventoy ${VentoyAssets.VERSION}",
                subtitle = "exFAT data partition + 32.0 MB VTOYEFI",
            )
            if (!failure.technicalDetail.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                NoticeBox(
                    text = failure.technicalDetail,
                    tone = if (failure.cancelledByUser) NoticeTone.WARNING else NoticeTone.ERROR,
                    title = "Details from the Ventoy engine",
                )
            }
            Spacer(Modifier.height(12.dp))
            NoticeBox(
                text = "The drive may be partially overwritten. Reconnect it and run the Ventoy install again before booting from it.",
                tone = NoticeTone.WARNING,
                title = "The drive isn't ready yet",
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Full timestamps and the SCSI error, if any, are in the activity log.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun VentoyResultRow(label: String, title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 10.sp),
            color = TextMuted,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
    }
}
