package com.powerboot.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.powerboot.app.core.FlashStage
import com.powerboot.app.core.Formatters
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
import com.powerboot.app.ui.theme.DangerDeep
import com.powerboot.app.ui.theme.DangerRed
import com.powerboot.app.ui.theme.DeepBlue
import com.powerboot.app.ui.theme.ElectricBlue
import com.powerboot.app.ui.theme.IceBlue
import com.powerboot.app.ui.theme.InfoDeep
import com.powerboot.app.ui.theme.Ink900
import com.powerboot.app.ui.theme.NavyCard
import com.powerboot.app.ui.theme.NavyHighest
import com.powerboot.app.ui.theme.NavyRaised
import com.powerboot.app.ui.theme.OutlineBlue
import com.powerboot.app.ui.theme.OutlineSoft
import com.powerboot.app.ui.theme.SuccessDeep
import com.powerboot.app.ui.theme.SuccessGreen
import com.powerboot.app.ui.theme.TextMuted
import com.powerboot.app.ui.theme.TextPrimary
import com.powerboot.app.ui.theme.TextSecondary
import com.powerboot.app.ui.theme.WarningAmber
import com.powerboot.app.ui.theme.WarningDeep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun FlashProgressScreen(
    operation: FlashOperationUi.Running,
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
                    text = if (operation.isCancelling) "STOPPING SAFELY" else stageLabel(operation.stage),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.7.sp),
                    color = if (operation.isCancelling) WarningAmber else ElectricBlue,
                )
                Spacer(Modifier.height(9.dp))
                Text(
                    text = if (operation.isCancelling) "Finishing the current transfer" else operation.stage.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "${operation.imageName}  →  ${operation.driveName}",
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
                        stageDetail(operation)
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
                    MetricDivider()
                    MetricCell(
                        label = "Elapsed",
                        value = Formatters.duration(operation.elapsedMillis),
                        modifier = Modifier.weight(1f),
                        align = TextAlign.Center,
                    )
                    MetricDivider()
                    MetricCell(
                        label = "Remaining",
                        value = when {
                            operation.stage == FlashStage.FINALIZING -> "Almost done"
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
                StageTimeline(operation)
            }
            Spacer(Modifier.height(14.dp))
            NoticeBox(
                text = "Keep PowerBoot open and the cable connected. Removing the drive now can leave it incomplete and unable to boot.",
                tone = NoticeTone.WARNING,
                title = "Leave the drive plugged in",
            )
            Spacer(Modifier.height(16.dp))
            QuietActionButton(
                text = if (operation.isCancelling) "Stopping safely…" else "Stop flashing",
                icon = Icons.Rounded.StopCircle,
                onClick = { showStopDialog = true },
                enabled = !operation.isCancelling,
                tint = DangerRed,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Stopping leaves the drive incomplete. You'll need to flash it again.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showStopDialog && !operation.isCancelling) {
        StopOperationDialog(
            title = "Stop flashing?",
            message = "The drive may be left incomplete and unable to boot. If you stop, reconnect it and flash again to get a clean result.",
            stopLabel = "Stop anyway",
            keepLabel = "Keep flashing",
            onDismiss = { showStopDialog = false },
            onConfirm = {
                showStopDialog = false
                onRequestStop()
            },
        )
    }
}

@Composable
private fun MetricDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(36.dp)
            .background(OutlineSoft.copy(alpha = 0.8f)),
    )
}

@Composable
internal fun OperationProgressRing(
    fraction: Float,
    isCancelling: Boolean,
    size: Dp,
) {
    val clampedFraction = fraction.coerceIn(0f, 1f)
    val accent = if (isCancelling) WarningAmber else ElectricBlue
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val side = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val tickInner = side * 0.457f

            for (i in 0 until 72) {
                val angle = (i * 5.0 - 90.0) * PI / 180.0
                val major = i % 6 == 0
                val length = if (major) side * 0.032f else side * 0.018f
                val active = i / 72f <= clampedFraction
                val color = when {
                    active -> accent.copy(alpha = if (major) 0.85f else 0.45f)
                    else -> OutlineBlue.copy(alpha = 0.45f)
                }
                val start = Offset(
                    center.x + cos(angle).toFloat() * tickInner,
                    center.y + sin(angle).toFloat() * tickInner,
                )
                val end = Offset(
                    center.x + cos(angle).toFloat() * (tickInner + length),
                    center.y + sin(angle).toFloat() * (tickInner + length),
                )
                drawLine(
                    color = color,
                    start = start,
                    end = end,
                    strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            val arcRadius = side * 0.365f
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
            val stroke = 12.dp.toPx()
            drawCircle(
                color = NavyHighest,
                radius = arcRadius,
                center = center,
                style = Stroke(width = stroke),
            )
            if (clampedFraction > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(accent, BrightCyan, ElectricBlue, accent),
                        center = center,
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * clampedFraction,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = Formatters.percent(clampedFraction),
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 50.sp,
                    lineHeight = 54.sp,
                    letterSpacing = (-2.2).sp,
                ),
                color = TextPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (isCancelling) "STOPPING" else "OVERALL",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                color = TextMuted,
            )
        }
    }
}

private fun stageLabel(stage: FlashStage): String = when (stage) {
    FlashStage.PREPARING -> "PREPARING DRIVE"
    FlashStage.WRITING -> "WRITING IMAGE"
    FlashStage.CLEARING_TAIL -> "CLEARING TAIL"
    FlashStage.VERIFYING -> "VERIFYING READBACK"
    FlashStage.FINALIZING -> "FINALIZING"
}

private fun stageDetail(operation: FlashOperationUi.Running): String = when (operation.stage) {
    FlashStage.PREPARING -> "Opening the USB mass-storage interface and checking the drive's capacity."
    FlashStage.WRITING -> "${Formatters.bytes(operation.stageDoneBytes)} of ${Formatters.bytes(operation.stageTotalBytes)} written"
    FlashStage.CLEARING_TAIL -> "Zeroing ${Formatters.bytes(operation.stageTotalBytes)} at the end of the drive"
    FlashStage.VERIFYING -> "${Formatters.bytes(operation.stageDoneBytes)} of ${Formatters.bytes(operation.stageTotalBytes)} read back and matched"
    FlashStage.FINALIZING -> "Flushing the drive's write cache and closing the session."
}

@Composable
private fun StageTimeline(operation: FlashOperationUi.Running) {
    val stages = buildList {
        add(FlashStage.PREPARING)
        add(FlashStage.WRITING)
        if (operation.clearTailSignatures) add(FlashStage.CLEARING_TAIL)
        if (operation.verifyAfterWrite) add(FlashStage.VERIFYING)
        add(FlashStage.FINALIZING)
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        stages.forEach { stage ->
            val complete = stage.ordinal < operation.stage.ordinal
            val active = stage == operation.stage
            val rowColor = if (active) ElectricBlue.copy(alpha = 0.10f) else Color.Transparent
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(rowColor)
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
                    active -> ActiveStageIndicator()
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
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 9.sp),
                        color = if (operation.isCancelling) WarningAmber else ElectricBlue,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ActiveStageIndicator(
    modifier: Modifier = Modifier,
    color: Color = ElectricBlue,
) {
    Canvas(modifier = modifier.size(18.dp)) {
        val stroke = 2.dp.toPx()
        val radius = size.minDimension / 2f - stroke / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = color.copy(alpha = 0.22f),
            radius = radius,
            center = center,
            style = Stroke(width = stroke),
        )
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 245f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
internal fun StopOperationDialog(
    title: String,
    message: String,
    stopLabel: String,
    keepLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(26.dp),
            color = Ink900,
            contentColor = TextPrimary,
            border = BorderStroke(1.dp, OutlineBlue),
            shadowElevation = 18.dp,
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                IconBadge(
                    icon = Icons.Rounded.ErrorOutline,
                    tint = WarningAmber,
                    background = WarningDeep,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuietActionButton(
                        text = stopLabel,
                        onClick = onConfirm,
                        tint = DangerRed,
                        modifier = Modifier.weight(1f),
                    )
                    GradientActionButton(
                        text = keepLabel,
                        onClick = onDismiss,
                        icon = Icons.Rounded.Bolt,
                        trailingIcon = null,
                        modifier = Modifier.weight(1.25f),
                    )
                }
            }
        }
    }
}

@Composable
fun FlashResultScreen(
    operation: FlashOperationUi,
    onPrimary: () -> Unit,
    onViewActivity: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val success = operation as? FlashOperationUi.Succeeded
    val failure = operation as? FlashOperationUi.Failed
    if (success == null && failure == null) return

    val accent = when {
        success != null -> SuccessGreen
        failure?.cancelledByUser == true -> WarningAmber
        else -> DangerRed
    }
    val label = when {
        success != null -> "FLASH COMPLETE"
        failure?.cancelledByUser == true -> "FLASH STOPPED"
        else -> "FLASH NOT COMPLETE"
    }
    val title = success?.let { "Boot drive ready." } ?: failure!!.title
    val description = when {
        success != null && success.verified ->
            "Every byte was written, read back from the drive and verified."
        success != null -> "The image was written, but readback verification was turned off."
        else -> failure!!.message
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 620.dp)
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
                SuccessSummary(success)
            } else if (failure != null) {
                FailureSummary(failure)
            }
            Spacer(Modifier.height(19.dp))
            if (success != null) {
                GradientActionButton(
                    text = "Flash another",
                    icon = Icons.Rounded.Bolt,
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
                    "You can unplug the drive now. If Android doesn't remount it, reconnect it or reboot your phone."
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
private fun SuccessSummary(success: FlashOperationUi.Succeeded) {
    Panel(padding = 17.dp) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "FLASH SUMMARY",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                )
                IconBadge(
                    icon = Icons.Rounded.Verified,
                    tint = if (success.verified) SuccessGreen else WarningAmber,
                    background = if (success.verified) SuccessDeep else WarningDeep,
                    size = 34.dp,
                    iconSize = 17.dp,
                )
            }
            Spacer(Modifier.height(11.dp))
            ResultRow(
                label = "Image",
                title = success.imageName,
                subtitle = Formatters.bytes(success.imageBytes),
            )
            ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
            ResultRow(
                label = "Target drive",
                title = success.driveName,
                subtitle = "${Formatters.bytes(success.driveCapacityBytes)} capacity",
            )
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
                    label = "Tail cleared",
                    value = if (success.tailClearedBytes > 0L) {
                        Formatters.bytes(success.tailClearedBytes)
                    } else {
                        "None"
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(15.dp),
                color = InfoDeep.copy(alpha = 0.78f),
                contentColor = IceBlue,
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.24f)),
            ) {
                Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (success.verified) "SHA-256 · READBACK VERIFIED" else "SHA-256 · NOT READ BACK",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp, fontSize = 10.sp),
                            color = if (success.verified) SuccessGreen else WarningAmber,
                            modifier = Modifier.weight(1f),
                        )
                        if (success.imageSha256 != null) {
                            Text(
                                text = "MATCHES CHECKSUM",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp, fontSize = 9.sp),
                                color = SuccessGreen,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SelectionContainer {
                        Text(
                            text = success.readbackSha256.chunked(16).joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            ),
                            color = IceBlue,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FailureSummary(failure: FlashOperationUi.Failed) {
    Panel(padding = 17.dp) {
        Column {
            Text(
                text = "WHAT HAPPENED",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = TextMuted,
            )
            Spacer(Modifier.height(11.dp))
            ResultRow(
                label = "Image",
                title = failure.imageName,
                subtitle = "The selected boot image",
            )
            ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
            ResultRow(
                label = "Target drive",
                title = failure.driveName,
                subtitle = "The drive PowerBoot was writing to",
            )
            if (!failure.technicalDetail.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                NoticeBox(
                    text = failure.technicalDetail,
                    tone = if (failure.cancelledByUser) NoticeTone.WARNING else NoticeTone.ERROR,
                    title = "Details from the flash engine",
                )
            }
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
private fun ResultRow(label: String, title: String, subtitle: String) {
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
