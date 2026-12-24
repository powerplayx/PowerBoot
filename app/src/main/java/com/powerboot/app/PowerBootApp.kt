package com.powerboot.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.powerboot.app.ui.AppTab
import com.powerboot.app.ui.FlashOperationUi
import com.powerboot.app.ui.MainViewModel
import com.powerboot.app.ui.components.AmbientBackground
import com.powerboot.app.ui.components.ThinDivider
import com.powerboot.app.ui.screens.AboutScreen
import com.powerboot.app.ui.screens.ActivityScreen
import com.powerboot.app.ui.screens.CreateScreen
import com.powerboot.app.ui.screens.FlashProgressScreen
import com.powerboot.app.ui.screens.FlashResultScreen
import com.powerboot.app.ui.screens.VentoyProgressScreen
import com.powerboot.app.ui.screens.VentoyResultScreen
import com.powerboot.app.ui.screens.PhoneUsbActiveScreen
import com.powerboot.app.ui.screens.NetworkBootActiveScreen
import com.powerboot.app.ui.theme.BrightCyan
import com.powerboot.app.ui.theme.ElectricBlue
import com.powerboot.app.ui.theme.Ink900
import com.powerboot.app.ui.theme.NavyHighest
import com.powerboot.app.ui.theme.OutlineBlue
import com.powerboot.app.ui.theme.OutlineSoft
import com.powerboot.app.ui.theme.SuccessGreen
import com.powerboot.app.ui.theme.TextMuted
import com.powerboot.app.ui.theme.TextPrimary
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PowerBootApp(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onImageSelected(uri)
    }
    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addVentoyIsos(uris)
    }
    val directBootFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onDirectBootFileSelected(uri)
    }
    val logSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) viewModel.exportLog(uri)
    }
    val logNameFormatter = remember { DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US) }
    val saveLog: () -> Unit = {
        val stamp = LocalDateTime.now().format(logNameFormatter)
        logSaver.launch("PowerBoot-log-$stamp.txt")
    }

    BackHandler(enabled = state.operation is FlashOperationUi.Idle && state.tab != AppTab.CREATE) {
        viewModel.selectTab(AppTab.CREATE)
    }

    LaunchedEffect(state.message?.id) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            message = message.text,
            withDismissAction = true,
            duration = SnackbarDuration.Short,
        )
        viewModel.dismissMessage(message.id)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientBackground(modifier = Modifier.matchParentSize())
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = TextPrimary,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) { data ->
                    PowerSnackbar(message = data.visuals.message)
                }
            },
            bottomBar = {
                if (state.operation is FlashOperationUi.Idle) {
                    PowerBottomBar(
                        current = state.tab,
                        hasLogs = state.logs.isNotEmpty(),
                        onSelect = viewModel::selectTab,
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (val operation = state.operation) {
                    FlashOperationUi.Idle -> when (state.tab) {
                        AppTab.CREATE -> CreateScreen(
                            state = state,
                            onPickImage = { imagePicker.launch(arrayOf("*/*")) },
                            onDriveClick = viewModel::onDriveClicked,
                            onScan = viewModel::onScanClicked,
                            onComputeChecksum = viewModel::computeChecksum,
                            onVerifyChange = viewModel::setVerifyAfterWrite,
                            onClearTailChange = viewModel::setClearTailSignatures,
                            onFlashClick = viewModel::startFlash,
                            onModeChange = viewModel::setMode,
                            onVentoyStyleChange = viewModel::setVentoyStyle,
                            onAddVentoyIsos = { isoPicker.launch(arrayOf("*/*")) },
                            onRemoveVentoyIso = viewModel::removeVentoyIso,
                            onPickDirectBootFile = { directBootFilePicker.launch(arrayOf("*/*")) },
                            onClearDirectBootFile = viewModel::clearDirectBootFile,
                            onCheckPhoneUsbSupport = viewModel::checkPhoneUsbSupport,
                            onRefreshNetwork = viewModel::refreshNetworkAddresses,
                            onStartDirectBoot = viewModel::startDirectBoot,
                        )

                        AppTab.ACTIVITY -> ActivityScreen(
                            logs = state.logs,
                            onSaveLog = saveLog,
                            onClearLogs = viewModel::clearLogs,
                        )

                        AppTab.ABOUT -> AboutScreen()
                    }

                    is FlashOperationUi.Running -> FlashProgressScreen(
                        operation = operation,
                        onRequestStop = viewModel::requestStopFlash,
                    )

                    is FlashOperationUi.RunningVentoy -> VentoyProgressScreen(
                        operation = operation,
                        onRequestStop = viewModel::requestStopFlash,
                    )

                    is FlashOperationUi.Succeeded, is FlashOperationUi.Failed -> FlashResultScreen(
                        operation = operation,
                        onPrimary = viewModel::backToSetupFromResult,
                        onViewActivity = viewModel::showActivityFromResult,
                        onBack = viewModel::backToSetupFromResult,
                    )

                    is FlashOperationUi.SucceededVentoy, is FlashOperationUi.FailedVentoy -> VentoyResultScreen(
                        operation = operation,
                        onPrimary = viewModel::backToSetupFromResult,
                        onViewActivity = viewModel::showActivityFromResult,
                        onBack = viewModel::backToSetupFromResult,
                    )

                    is FlashOperationUi.ActivePhoneUsb -> PhoneUsbActiveScreen(
                        operation = operation,
                        onStop = viewModel::stopDirectBoot,
                    )

                    is FlashOperationUi.ActiveNetworkBoot -> NetworkBootActiveScreen(
                        operation = operation,
                        onStop = viewModel::stopDirectBoot,
                    )
                }
            }
        }
    }
}

@Composable
private fun PowerBottomBar(
    current: AppTab,
    hasLogs: Boolean,
    onSelect: (AppTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Ink900.copy(alpha = 0.985f)),
    ) {
        ThinDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == current
                val icon: ImageVector = when (tab) {
                    AppTab.CREATE -> Icons.Rounded.Bolt
                    AppTab.ACTIVITY -> Icons.Rounded.History
                    AppTab.ABOUT -> Icons.Rounded.Info
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tab_${tab.name.lowercase(Locale.US)}")
                        .clip(RoundedCornerShape(18.dp))
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(tab) },
                        )
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) ElectricBlue.copy(alpha = 0.14f) else Color.Transparent)
                            .padding(horizontal = 22.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (selected) ElectricBlue else TextMuted,
                            modifier = Modifier.size(22.dp),
                        )
                        if (tab == AppTab.ACTIVITY && hasLogs && !selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 0.dp, end = 4.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(SuccessGreen),
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 0.3.sp,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (selected) ElectricBlue else TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun PowerSnackbar(message: String) {
    Surface(
        shape = RoundedCornerShape(17.dp),
        color = NavyHighest,
        contentColor = TextPrimary,
        border = BorderStroke(1.dp, OutlineBlue.copy(alpha = 0.9f)),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = BrightCyan,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = TextPrimary,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
