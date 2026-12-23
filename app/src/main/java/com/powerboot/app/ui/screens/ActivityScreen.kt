package com.powerboot.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.powerboot.app.ui.LogEntry
import com.powerboot.app.ui.LogLevel
import com.powerboot.app.ui.components.BrandHeader
import com.powerboot.app.ui.components.IconBadge
import com.powerboot.app.ui.components.Panel
import com.powerboot.app.ui.components.QuietActionButton
import com.powerboot.app.ui.theme.DangerDeep
import com.powerboot.app.ui.theme.DangerRed
import com.powerboot.app.ui.theme.ElectricBlue
import com.powerboot.app.ui.theme.InfoDeep
import com.powerboot.app.ui.theme.NavyCard
import com.powerboot.app.ui.theme.NavyRaised
import com.powerboot.app.ui.theme.OutlineSoft
import com.powerboot.app.ui.theme.SuccessDeep
import com.powerboot.app.ui.theme.SuccessGreen
import com.powerboot.app.ui.theme.TextMuted
import com.powerboot.app.ui.theme.TextPrimary
import com.powerboot.app.ui.theme.TextSecondary
import com.powerboot.app.ui.theme.WarningAmber
import com.powerboot.app.ui.theme.WarningDeep
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ActivityScreen(
    logs: List<LogEntry>,
    onSaveLog: () -> Unit,
    onClearLogs: () -> Unit,
) {
    val timeFormatter = remember {
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US).withZone(ZoneId.systemDefault())
    }
    val newestFirst = remember(logs) { logs.asReversed() }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 700.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") { BrandHeader() }
            item(key = "title") {
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = "Activity log",
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "Timestamped events from this session, newest first. Nothing leaves your phone unless you save it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
            item(key = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuietActionButton(
                        text = "Save log",
                        icon = Icons.Rounded.Download,
                        onClick = onSaveLog,
                        enabled = logs.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    QuietActionButton(
                        text = "Clear",
                        icon = Icons.Rounded.DeleteOutline,
                        onClick = onClearLogs,
                        enabled = logs.isNotEmpty(),
                        tint = TextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (logs.isEmpty()) {
                item(key = "empty") {
                    Panel(padding = 24.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.History,
                                tint = ElectricBlue,
                                background = InfoDeep,
                                size = 52.dp,
                                iconSize = 25.dp,
                            )
                            Spacer(Modifier.height(13.dp))
                            Text(
                                text = "Nothing logged yet",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = "Drive scans, image checks, flash progress and errors will appear here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = newestFirst,
                    key = { it.id },
                ) { entry ->
                    LogRow(entry = entry, time = timeFormatter.format(Instant.ofEpochMilli(entry.timestampMillis)))
                }
                item(key = "log-footer") {
                    Text(
                        text = "This session keeps up to 600 entries in memory. Save the log to keep a copy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry, time: String) {
    val accent = when (entry.level) {
        LogLevel.INFO -> ElectricBlue
        LogLevel.SUCCESS -> SuccessGreen
        LogLevel.WARN -> WarningAmber
        LogLevel.ERROR -> DangerRed
    }
    val background = when (entry.level) {
        LogLevel.INFO -> NavyCard
        LogLevel.SUCCESS -> SuccessDeep.copy(alpha = 0.6f)
        LogLevel.WARN -> WarningDeep.copy(alpha = 0.6f)
        LogLevel.ERROR -> DangerDeep.copy(alpha = 0.55f)
    }
    val levelLabel = when (entry.level) {
        LogLevel.INFO -> "INFO"
        LogLevel.SUCCESS -> "OK"
        LogLevel.WARN -> "WARN"
        LogLevel.ERROR -> "ERROR"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = background.copy(alpha = 0.72f),
        contentColor = TextPrimary,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.20f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = time,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = TextMuted,
                modifier = Modifier
                    .width(58.dp)
                    .padding(top = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = levelLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 0.9.sp,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = accent,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = entry.message,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    ),
                    color = TextPrimary.copy(alpha = 0.92f),
                )
            }
        }
    }
}

