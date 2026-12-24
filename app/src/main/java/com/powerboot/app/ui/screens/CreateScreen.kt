package com.powerboot.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.powerboot.app.core.FindingSeverity
import com.powerboot.app.core.Formatters
import com.powerboot.app.core.ImageKind
import com.powerboot.app.core.VentoyFit
import com.powerboot.app.core.VentoyCopyFit
import com.powerboot.app.core.VentoyInstaller
import com.powerboot.app.core.VentoyLayout
import com.powerboot.app.core.VentoyPartitionStyle
import com.powerboot.app.data.VentoyAssets
import com.powerboot.app.ui.BootImageUi
import com.powerboot.app.ui.ChecksumUi
import com.powerboot.app.ui.DriveUi
import com.powerboot.app.ui.FlashMode
import com.powerboot.app.ui.PowerBootUiState
import com.powerboot.app.ui.VentoyIsoUi
import com.powerboot.app.ui.canStartFlash
import com.powerboot.app.ui.components.AccentPill
import com.powerboot.app.ui.components.BrandHeader
import com.powerboot.app.ui.components.GradientActionButton
import com.powerboot.app.ui.components.IconBadge
import com.powerboot.app.ui.components.NoticeBox
import com.powerboot.app.ui.components.NoticeTone
import com.powerboot.app.ui.components.Panel
import com.powerboot.app.ui.components.QuietActionButton
import com.powerboot.app.ui.components.SettingToggleRow
import com.powerboot.app.ui.components.StepHeader
import com.powerboot.app.ui.components.ThinDivider
import com.powerboot.app.ui.setupBlocker
import com.powerboot.app.ui.ventoyFit
import com.powerboot.app.ui.ventoyCopyFit
import com.powerboot.app.ui.isDirectFromPhone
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

@Composable
fun CreateScreen(
    state: PowerBootUiState,
    onPickImage: () -> Unit,
    onDriveClick: (Int) -> Unit,
    onScan: () -> Unit,
    onComputeChecksum: () -> Unit,
    onVerifyChange: (Boolean) -> Unit,
    onClearTailChange: (Boolean) -> Unit,
    onFlashClick: () -> Unit,
    onModeChange: (FlashMode) -> Unit = {},
    onVentoyStyleChange: (VentoyPartitionStyle) -> Unit = {},
    onAddVentoyIsos: () -> Unit = {},
    onRemoveVentoyIso: (String) -> Unit = {},
    onPickDirectBootFile: () -> Unit = {},
    onClearDirectBootFile: () -> Unit = {},
    onCheckPhoneUsbSupport: () -> Unit = {},
    onRefreshNetwork: () -> Unit = {},
    onStartDirectBoot: () -> Unit = {},
) {
    var confirmVisible by remember { mutableStateOf(false) }
    var confirmVentoyVisible by remember { mutableStateOf(false) }
    val drive = state.selectedDrive
    val image = state.image
    val fit = ventoyFit(state)

    LaunchedEffect(state.mode, state.selectedDriveId, fit) {
        if (state.mode != FlashMode.VENTOY || drive == null || fit !is VentoyFit.Ready) {
            confirmVentoyVisible = false
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 700.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item(key = "header") { BrandHeader() }
            item(key = "hero") { HeroIntro() }
            item(key = "mode") {
                ModeSection(
                    mode = state.mode,
                    onModeChange = onModeChange,
                )
            }
            if (state.mode.isDirectFromPhone) {
                if (state.mode == FlashMode.PHONE_USB) {
                    item(key = "phone_usb_setup") {
                        PhoneUsbSetupSection(
                            state = state,
                            onPickFile = onPickDirectBootFile,
                            onClearFile = onClearDirectBootFile,
                            onCheckSupport = onCheckPhoneUsbSupport,
                            onStart = onStartDirectBoot,
                        )
                    }
                } else {
                    item(key = "network_boot_setup") {
                        NetworkBootSetupSection(
                            state = state,
                            onPickFile = onPickDirectBootFile,
                            onClearFile = onClearDirectBootFile,
                            onRefreshNetwork = onRefreshNetwork,
                            onStart = onStartDirectBoot,
                        )
                    }
                }
            } else {
                item(key = "drive") {
                    DriveSection(
                        state = state,
                        onDriveClick = onDriveClick,
                        onScan = onScan,
                    )
                }
                if (state.mode == FlashMode.SINGLE_IMAGE) {
                    item(key = "image") {
                        ImageSection(
                            state = state,
                            onPickImage = onPickImage,
                            onComputeChecksum = onComputeChecksum,
                        )
                    }
                    item(key = "options") {
                        OptionsSection(
                            verifyAfterWrite = state.verifyAfterWrite,
                            clearTailSignatures = state.clearTailSignatures,
                            onVerifyChange = onVerifyChange,
                            onClearTailChange = onClearTailChange,
                        )
                    }
                    item(key = "action") {
                        FlashActionSection(
                            state = state,
                            onFlashClick = {
                                if (state.canStartFlash) confirmVisible = true else onFlashClick()
                            },
                        )
                    }
                } else {
                    item(key = "ventoy_setup") {
                        VentoySetupSection(
                            state = state,
                            onStyleChange = onVentoyStyleChange,
                            onAddIsos = onAddVentoyIsos,
                            onRemoveIso = onRemoveVentoyIso,
                            onInstallClick = {
                                if (state.canStartFlash) confirmVentoyVisible = true else onFlashClick()
                            },
                        )
                    }
                }
            }
            item(key = "footer") {
                Text(
                    text = "Rufus-inspired, independently built for Android  ·  GPL-3.0",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                )
            }
        }
    }

    if (confirmVisible && state.mode == FlashMode.SINGLE_IMAGE && drive != null && image != null) {
        ConfirmFlashDialog(
            drive = drive,
            image = image,
            verifyAfterWrite = state.verifyAfterWrite,
            clearTailSignatures = state.clearTailSignatures,
            onDismiss = { confirmVisible = false },
            onConfirm = {
                confirmVisible = false
                onFlashClick()
            },
        )
    }
    if (confirmVentoyVisible && state.mode == FlashMode.VENTOY && drive != null && fit is VentoyFit.Ready) {
        ConfirmVentoyDialog(
            drive = drive,
            style = state.ventoyStyle,
            layout = fit.layout,
            isos = state.ventoyIsos,
            onDismiss = { confirmVentoyVisible = false },
            onConfirm = {
                confirmVentoyVisible = false
                onFlashClick()
            },
        )
    }
}

@Composable
private fun HeroIntro() {
    Column(modifier = Modifier.padding(top = 2.dp)) {
        AccentPill(
            text = "RUFUS-INSPIRED  ·  ANDROID NATIVE",
            color = BrightCyan,
            icon = Icons.Rounded.Bolt,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = buildAnnotatedString {
                append("Make a drive\n")
                withStyle(SpanStyle(color = ElectricBlue)) { append("boot-ready.") }
            },
            style = MaterialTheme.typography.displaySmall,
            color = TextPrimary,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Write an ISO or IMG to a USB drive, set up a Ventoy multi-ISO drive, or try booting a PC straight from the phone. Phone USB drive needs root; Network boot needs an iPXE-capable UEFI PC.",
            style = MaterialTheme.typography.bodyLarge,
            color = TextSecondary,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentPill(
                text = "USB OTG",
                color = BrightCyan,
                icon = Icons.Rounded.Usb,
            )
            AccentPill(
                text = "Ventoy",
                color = ElectricBlue,
                icon = Icons.Rounded.Storage,
            )
            AccentPill(
                text = "SHA-256",
                color = SuccessGreen,
                icon = Icons.Rounded.Verified,
            )
        }
    }
}

@Composable
private fun ModeSection(
    mode: FlashMode,
    onModeChange: (FlashMode) -> Unit,
) {
    Column {
        Text(
            text = "CHOOSE A METHOD",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
            color = BrightCyan,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "One image, many ISOs, or your phone?",
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = "Choose a USB-drive method, or try the experimental direct-from-phone modes. Phone USB drive needs root; Network boot works without root on supported UEFI PCs.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(13.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                listOf(FlashMode.SINGLE_IMAGE, FlashMode.VENTOY),
                listOf(FlashMode.PHONE_USB, FlashMode.NETWORK_BOOT),
            ).forEach { rowModes ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowModes.forEach { candidate ->
                        ModeCard(
                            mode = candidate,
                            selected = candidate == mode,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            onClick = { onModeChange(candidate) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeCard(
    mode: FlashMode,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val accent = when (mode) {
        FlashMode.SINGLE_IMAGE -> ElectricBlue
        FlashMode.VENTOY -> BrightCyan
        FlashMode.PHONE_USB -> WarningAmber
        FlashMode.NETWORK_BOOT -> SuccessGreen
    }
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = modifier.selectable(
            selected = selected,
            role = Role.RadioButton,
            onClick = onClick,
        ),
        shape = shape,
        color = if (selected) NavyHighest.copy(alpha = 0.82f) else NavyCard,
        contentColor = TextPrimary,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) ElectricBlue.copy(alpha = 0.9f) else OutlineSoft,
        ),
    ) {
        Column(modifier = Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(
                    icon = when (mode) {
                        FlashMode.SINGLE_IMAGE -> Icons.Rounded.Bolt
                        FlashMode.VENTOY -> Icons.Rounded.Storage
                        FlashMode.PHONE_USB -> Icons.Rounded.Usb
                        FlashMode.NETWORK_BOOT -> Icons.Rounded.Share
                    },
                    tint = accent,
                    background = accent.copy(alpha = 0.12f),
                    size = 36.dp,
                    iconSize = 18.dp,
                )
                Spacer(Modifier.weight(1f))
                SelectionRadio(selected = selected)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = mode.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = mode.tagline,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    letterSpacing = 0.8.sp,
                    lineHeight = 12.sp,
                ),
                color = accent,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = mode.description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun VentoySetupSection(
    state: PowerBootUiState,
    onStyleChange: (VentoyPartitionStyle) -> Unit,
    onAddIsos: () -> Unit,
    onRemoveIso: (String) -> Unit,
    onInstallClick: () -> Unit,
) {
    val fit = ventoyFit(state)
    val copyFit = ventoyCopyFit(state)
    val isos = state.ventoyIsos
    val isoTotalBytes = isos.sumOf { it.sizeBytes }
    val blocker = setupBlocker(state)
    Column {
        StepHeader(
            number = "02",
            title = "Ventoy multi-ISO setup",
            subtitle = "Install Ventoy once and copy your selected ISO files straight into its data partition. Add more from a PC later.",
        )
        Spacer(Modifier.height(12.dp))
        Panel(padding = 16.dp) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = Icons.Rounded.Storage,
                        tint = BrightCyan,
                        background = InfoDeep,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ventoy ${VentoyAssets.VERSION}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Official bundled boot files · SHA-256 verified",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(15.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ISO FILES TO COPY",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                        color = TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    QuietActionButton(
                        text = if (isos.isEmpty()) "Add ISOs" else "Add more",
                        icon = Icons.Rounded.FolderOpen,
                        onClick = onAddIsos,
                        tint = BrightCyan,
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (isos.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NavyRaised.copy(alpha = 0.42f),
                        contentColor = TextSecondary,
                        border = BorderStroke(1.dp, OutlineSoft.copy(alpha = 0.72f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 11.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = BrightCyan,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(17.dp),
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = "No ISOs selected yet. Add .iso files and PowerBoot will copy them into the Ventoy partition after VTOYEFI is written — no need to find the partition on Android.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        isos.forEach { iso ->
                            VentoyIsoRow(iso = iso, onRemove = onRemoveIso)
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = "${isos.size} ISO file${if (isos.size == 1) "" else "s"} · ${Formatters.bytes(isoTotalBytes)}. " +
                            "PowerBoot copies ${if (isos.size == 1) "it" else "them"} after VTOYEFI is written.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Spacer(Modifier.height(15.dp))
                Text(
                    text = "PARTITION STYLE",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                    color = TextMuted,
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VentoyPartitionStyle.entries.forEach { style ->
                        VentoyStyleOption(
                            style = style,
                            selected = state.ventoyStyle == style,
                            onClick = { onStyleChange(style) },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                when (fit) {
                    null -> Text(
                        text = "Connect and select a drive to preview the Ventoy layout.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )

                    is VentoyFit.NotReady -> NoticeBox(
                        text = fit.reason,
                        tone = NoticeTone.ERROR,
                        title = "Can't use Ventoy with this drive",
                    )

                    is VentoyFit.Ready -> {
                        VentoyLayoutPreview(fit.layout, state.ventoyStyle, copyFit)
                        if (copyFit is VentoyCopyFit.NotReady) {
                            Spacer(Modifier.height(10.dp))
                            NoticeBox(
                                text = copyFit.reason,
                                tone = NoticeTone.ERROR,
                                title = "Selected ISO files don't fit",
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                NoticeBox(
                    text = if (isos.isEmpty()) {
                        "No ISO files are selected. Ventoy will still be installed, but its data partition will be empty. Add ISOs now, or copy them from a PC later after reconnecting the drive."
                    } else {
                        "Your selected ISO files are written directly into the Ventoy exFAT partition after VTOYEFI is created. You don't need to find or mount that partition on Android. Then unplug the drive and boot your PC."
                    },
                    tone = NoticeTone.INFO,
                    title = if (isos.isEmpty()) "Installing without ISO files" else "ISOs are copied for you",
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (blocker != null) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = blocker,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        GradientActionButton(
            text = if (isos.isEmpty()) {
                "Install Ventoy"
            } else {
                "Install Ventoy & copy ${isos.size} ISO${if (isos.size == 1) "" else "s"}"
            },
            icon = Icons.Rounded.Storage,
            onClick = onInstallClick,
            enabled = state.canStartFlash,
        )
        Spacer(Modifier.height(11.dp))
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(14.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = if (isos.isEmpty()) {
                    "Every partition and file on the selected drive will be erased. Keep the drive connected until the result screen appears."
                } else {
                    "Every partition and file on the selected drive will be erased, then your ${isos.size} selected ISO file${if (isos.size == 1) "" else "s"} will be copied. Keep the drive connected until the result screen appears."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun VentoyIsoRow(
    iso: VentoyIsoUi,
    onRemove: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = NavyRaised.copy(alpha = 0.55f),
        contentColor = TextPrimary,
        border = BorderStroke(1.dp, OutlineSoft.copy(alpha = 0.75f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, top = 8.dp, bottom = 8.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = BrightCyan,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = iso.name,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    ),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = Formatters.bytes(iso.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            IconButton(
                onClick = { onRemove(iso.uriString) },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove ${iso.name}",
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun VentoyStyleOption(
    style: VentoyPartitionStyle,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(17.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        shape = shape,
        color = if (selected) NavyHighest.copy(alpha = 0.78f) else NavyRaised.copy(alpha = 0.38f),
        contentColor = TextPrimary,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) ElectricBlue.copy(alpha = 0.86f) else OutlineSoft,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionRadio(selected = selected)
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = style.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                    )
                    if (style == VentoyPartitionStyle.MBR) {
                        Spacer(Modifier.width(7.dp))
                        AccentPill(text = "DEFAULT", color = TextSecondary, background = NavyRaised)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = style.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun VentoyLayoutPreview(layout: VentoyLayout, style: VentoyPartitionStyle, copyFit: VentoyCopyFit?) {
    val plan = (copyFit as? VentoyCopyFit.Ready)?.plan
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NavyRaised.copy(alpha = 0.55f),
        contentColor = TextSecondary,
        border = BorderStroke(1.dp, OutlineSoft.copy(alpha = 0.7f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            VentoyLayoutRow(
                label = "Ventoy data partition",
                value = "${Formatters.bytes(layout.part1SectorCount * VentoyInstaller.SECTOR_SIZE)}  ·  exFAT",
            )
            VentoyLayoutRow(
                label = "VTOYEFI boot partition",
                value = "${Formatters.bytes(layout.part2SectorCount * VentoyInstaller.SECTOR_SIZE)}  ·  Ventoy ${VentoyAssets.VERSION}",
            )
            VentoyLayoutRow(
                label = "Boot environment",
                value = "${style.title}  ·  Secure Boot chain included",
            )
            VentoyLayoutRow(
                label = "ISO files to copy",
                value = if (plan == null || plan.files.isEmpty()) {
                    "None selected"
                } else {
                    "${plan.files.size}  ·  ${Formatters.bytes(plan.isoBytesTotal)}"
                },
            )
            if (plan != null) {
                VentoyLayoutRow(
                    label = "Free after copying",
                    value = Formatters.bytes(plan.freeBytesAfterCopy),
                )
            }
        }
    }
}

@Composable
private fun VentoyLayoutRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = TextSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.35f),
        )
    }
}

@Composable
private fun DriveSection(
    state: PowerBootUiState,
    onDriveClick: (Int) -> Unit,
    onScan: () -> Unit,
) {
    Column {
        StepHeader(
            number = "01",
            title = "Target drive",
            subtitle = "Plug in a USB flash drive, card reader or SSD enclosure with an OTG adapter.",
        )
        Spacer(Modifier.height(12.dp))

        when {
            !state.usbHostSupported -> NoticeBox(
                text = "This phone or tablet doesn't support USB host (OTG) mode, so it can't talk to a USB drive. Try PowerBoot on a phone with an OTG-capable USB-C port.",
                tone = NoticeTone.ERROR,
                title = "USB host mode unavailable",
            )

            state.drives.isEmpty() -> EmptyDrivesPanel(
                isRefreshing = state.isRefreshingDrives,
                onScan = onScan,
            )

            else -> Column {
                Panel(padding = 11.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 2.dp, top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "COMPATIBLE DRIVES",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = TextMuted,
                                modifier = Modifier.weight(1f),
                            )
                            QuietActionButton(
                                text = if (state.isRefreshingDrives) "Scanning…" else "Scan again",
                                onClick = onScan,
                                enabled = !state.isRefreshingDrives,
                                icon = Icons.Rounded.Refresh,
                            )
                        }
                        state.drives.forEach { drive ->
                            DriveRow(
                                drive = drive,
                                selected = state.selectedDriveId == drive.deviceId,
                                enabled = !state.isRefreshingDrives && state.operation is com.powerboot.app.ui.FlashOperationUi.Idle,
                                onClick = { onDriveClick(drive.deviceId) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "UAS-only SSDs, USB hubs and docks aren't supported. Multi-slot readers expose only their first slot (LUN 0).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyDrivesPanel(
    isRefreshing: Boolean,
    onScan: () -> Unit,
) {
    DashedZone(
        onClick = if (isRefreshing) null else onScan,
        contentDescription = "Scan for USB drives",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconBadge(
                icon = Icons.Rounded.Usb,
                tint = BrightCyan,
                background = InfoDeep,
                size = 52.dp,
                iconSize = 26.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "No drive detected",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Plug a USB drive into your OTG adapter. PowerBoot will list it here so you can grant access and read its capacity.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            if (isRefreshing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = ElectricBlue,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Scanning…", style = MaterialTheme.typography.labelLarge, color = ElectricBlue)
                }
            } else {
                AccentPill(text = "TAP TO SCAN AGAIN", color = ElectricBlue, icon = Icons.Rounded.Refresh)
            }
        }
    }
}

@Composable
private fun DriveRow(
    drive: DriveUi,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(19.dp)
    val hasError = drive.hasPermission && drive.probe == null && !drive.isProbing && drive.probeError != null
    val accent = when {
        hasError -> DangerRed
        !drive.hasPermission -> WarningAmber
        selected -> ElectricBlue
        else -> BrightCyan
    }
    val capacityLine = when {
        drive.probe != null -> "${Formatters.bytes(drive.probe.capacityBytes)}  ·  ${drive.probe.blockSize}-byte sectors"
        drive.isProbing -> "Reading capacity…"
        !drive.hasPermission -> "USB access needed"
        hasError -> "Couldn't inspect drive"
        else -> "Tap to inspect"
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        shape = shape,
        color = if (selected) NavyHighest.copy(alpha = 0.82f) else NavyRaised.copy(alpha = 0.42f),
        contentColor = TextPrimary,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) ElectricBlue.copy(alpha = 0.85f) else OutlineSoft,
        ),
    ) {
        Column(modifier = Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(
                    icon = if (hasError) Icons.Rounded.ErrorOutline else Icons.Rounded.Usb,
                    tint = accent,
                    background = accent.copy(alpha = 0.12f),
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = drive.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = capacityLine,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (drive.probe != null) IceBlue else TextSecondary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = drive.secondaryLine,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.3.sp,
                            fontSize = 10.sp,
                        ),
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                when {
                    drive.isProbing -> CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = ElectricBlue,
                        strokeWidth = 2.dp,
                    )
                    !drive.hasPermission -> Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "USB access required",
                        tint = if (selected) ElectricBlue else TextMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    else -> SelectionRadio(selected = selected)
                }
            }
            if (!drive.hasPermission) {
                Spacer(Modifier.height(9.dp))
                Text(
                    text = "Tap to grant USB access",
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricBlue,
                    modifier = Modifier.padding(start = 56.dp),
                )
            }
            if (drive.hasPermission && drive.probeError != null && !drive.isProbing) {
                Spacer(Modifier.height(9.dp))
                Text(
                    text = drive.probeError,
                    style = MaterialTheme.typography.bodySmall,
                    color = DangerRed,
                    modifier = Modifier.padding(start = 56.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectionRadio(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) ElectricBlue.copy(alpha = 0.14f) else Color.Transparent)
            .then(
                Modifier.background(Color.Transparent),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val stroke = 1.8.dp.toPx()
            drawCircle(
                color = if (selected) ElectricBlue else OutlineBlue,
                radius = size.minDimension / 2f - stroke / 2f,
                style = Stroke(width = stroke),
            )
            if (selected) {
                drawCircle(color = ElectricBlue, radius = size.minDimension * 0.28f)
            }
        }
    }
}

@Composable
private fun ImageSection(
    state: PowerBootUiState,
    onPickImage: () -> Unit,
    onComputeChecksum: () -> Unit,
) {
    Column {
        StepHeader(
            number = "02",
            title = "Boot image",
            subtitle = "Choose a raw disk image or a hybrid ISO that is designed to be written byte-for-byte.",
        )
        Spacer(Modifier.height(12.dp))
        when {
            state.isLoadingImage -> Panel(padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = ElectricBlue,
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Inspecting image…", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Checking size, boot signature and ISO layout.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            state.image == null -> DashedZone(
                onClick = onPickImage,
                contentDescription = "Choose an ISO or IMG boot image",
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IconBadge(
                        icon = Icons.Rounded.FolderOpen,
                        tint = ElectricBlue,
                        background = InfoDeep,
                        size = 52.dp,
                        iconSize = 25.dp,
                    )
                    Spacer(Modifier.height(13.dp))
                    Text(
                        text = "Choose an ISO or IMG",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "Hybrid Linux ISOs and raw .img / .raw / .dd / .bin / .wic files work best. Nothing is uploaded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(15.dp))
                    AccentPill(text = "BROWSE FILES", color = ElectricBlue, icon = Icons.Rounded.FolderOpen)
                }
            }

            else -> ImageDetailsPanel(
                image = state.image,
                checksum = state.checksum,
                onPickImage = onPickImage,
                onComputeChecksum = onComputeChecksum,
            )
        }
    }
}

@Composable
private fun ImageDetailsPanel(
    image: BootImageUi,
    checksum: ChecksumUi,
    onPickImage: () -> Unit,
    onComputeChecksum: () -> Unit,
) {
    val analysis = image.analysis
    val canFlash = analysis.canFlash
    val statusColor = if (canFlash) SuccessGreen else DangerRed
    Panel(padding = 16.dp) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                IconBadge(
                    icon = Icons.Rounded.Description,
                    tint = if (canFlash) ElectricBlue else WarningAmber,
                    background = if (canFlash) InfoDeep else WarningDeep,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = image.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${Formatters.bytes(image.sizeBytes)}  ·  ${analysis.kind.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(9.dp))
                    AccentPill(
                        text = if (canFlash) "RAW-WRITABLE" else "BLOCKED",
                        color = statusColor,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = analysis.headline,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = if (canFlash) IceBlue else WarningAmber,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = analysis.summary,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            if (analysis.findings.isNotEmpty()) {
                Spacer(Modifier.height(11.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    analysis.findings.forEach { finding ->
                        NoticeBox(
                            text = finding.message,
                            tone = if (finding.severity == FindingSeverity.BLOCKER) NoticeTone.ERROR else NoticeTone.WARNING,
                        )
                    }
                }
            }
            if (analysis.details.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(15.dp),
                    color = NavyRaised.copy(alpha = 0.55f),
                    contentColor = TextSecondary,
                    border = BorderStroke(1.dp, OutlineSoft.copy(alpha = 0.7f)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        analysis.details.forEach { (label, value) ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = TextSecondary,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1.25f),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(13.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuietActionButton(
                    text = "Change",
                    icon = Icons.Rounded.FolderOpen,
                    onClick = onPickImage,
                    modifier = Modifier.weight(1f),
                )
                val checksumLabel = when (checksum) {
                    is ChecksumUi.Computing -> "Hashing…"
                    is ChecksumUi.Ready -> "Recheck"
                    is ChecksumUi.Failed -> "Retry"
                    ChecksumUi.None -> "SHA-256"
                }
                QuietActionButton(
                    text = checksumLabel,
                    icon = Icons.Rounded.Verified,
                    onClick = onComputeChecksum,
                    enabled = checksum !is ChecksumUi.Computing,
                    modifier = Modifier.weight(1f),
                    tint = SuccessGreen,
                )
            }
            when (checksum) {
                ChecksumUi.None -> Unit
                is ChecksumUi.Computing -> {
                    Spacer(Modifier.height(11.dp))
                    Text(
                        text = "Hashing image… ${Formatters.percent(checksum.progress)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(6.dp))
                    ProgressBar(fraction = checksum.progress)
                }

                is ChecksumUi.Ready -> {
                    Spacer(Modifier.height(11.dp))
                    Surface(
                        shape = RoundedCornerShape(15.dp),
                        color = InfoDeep.copy(alpha = 0.8f),
                        contentColor = IceBlue,
                        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.24f)),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "SHA-256",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SuccessGreen,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            SelectionContainer {
                                Text(
                                    text = checksum.sha256.chunked(16).joinToString("\n"),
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

                is ChecksumUi.Failed -> {
                    Spacer(Modifier.height(11.dp))
                    NoticeBox(
                        text = checksum.message,
                        tone = NoticeTone.ERROR,
                        title = "Checksum failed",
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = ElectricBlue,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(NavyHighest),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(color),
        )
    }
}

@Composable
private fun OptionsSection(
    verifyAfterWrite: Boolean,
    clearTailSignatures: Boolean,
    onVerifyChange: (Boolean) -> Unit,
    onClearTailChange: (Boolean) -> Unit,
) {
    Column {
        StepHeader(
            number = "03",
            title = "Flash options",
            subtitle = "A few choices to make the result safer. The defaults suit most drives.",
        )
        Spacer(Modifier.height(12.dp))
        Panel(padding = 14.dp) {
            Column {
                SettingToggleRow(
                    title = "Verify after writing",
                    description = "Read every byte back from the drive and compare it with the image.",
                    checked = verifyAfterWrite,
                    onCheckedChange = onVerifyChange,
                    icon = Icons.Rounded.Verified,
                )
                ThinDivider(modifier = Modifier.padding(vertical = 9.dp))
                SettingToggleRow(
                    title = "Clear tail boot signatures",
                    description = "Zero the last 1 MiB when the image doesn't fill the drive, removing stale backup headers.",
                    checked = clearTailSignatures,
                    onCheckedChange = onClearTailChange,
                    icon = Icons.Rounded.Shield,
                )
            }
        }
    }
}

@Composable
private fun FlashActionSection(
    state: PowerBootUiState,
    onFlashClick: () -> Unit,
) {
    val canFlash = state.canStartFlash
    val blocker = setupBlocker(state)
    Column {
        if (blocker != null) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = blocker,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        GradientActionButton(
            text = "Flash drive",
            icon = Icons.Rounded.Bolt,
            onClick = onFlashClick,
            enabled = canFlash,
        )
        Spacer(Modifier.height(11.dp))
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(14.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = "Everything on the selected drive will be permanently erased. Keep the drive connected until the result screen appears.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun DashedZone(
    onClick: (() -> Unit)?,
    contentDescription: String,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NavyRaised.copy(alpha = 0.34f))
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val inset = 0.75.dp.toPx()
            drawRoundRect(
                color = ElectricBlue.copy(alpha = 0.38f),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                style = Stroke(
                    width = 1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        intervals = floatArrayOf(12.dp.toPx(), 9.dp.toPx()),
                        phase = 0f,
                    ),
                ),
            )
        }
        content()
    }
}

@Composable
private fun ConfirmFlashDialog(
    drive: DriveUi,
    image: BootImageUi,
    verifyAfterWrite: Boolean,
    clearTailSignatures: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    var confirmed by remember { mutableStateOf(false) }
    val capacity = drive.capacityBytes ?: 0L

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 500.dp),
            shape = RoundedCornerShape(28.dp),
            color = Ink900,
            contentColor = TextPrimary,
            border = BorderStroke(1.dp, OutlineBlue.copy(alpha = 0.9f)),
            shadowElevation = 18.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = Icons.Rounded.ErrorOutline,
                        tint = WarningAmber,
                        background = WarningDeep,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "ERASE THIS DRIVE?",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.3.sp),
                            color = WarningAmber,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Confirm destructive flash",
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "This replaces the partition table and every file on the selected USB drive. It cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = NavyCard,
                    contentColor = TextPrimary,
                    border = BorderStroke(1.dp, OutlineSoft),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                    ) {
                        ConfirmRow(
                            label = "Target",
                            title = drive.displayName,
                            subtitle = Formatters.bytes(capacity),
                        )
                        ThinDivider(modifier = Modifier.padding(vertical = 10.dp))
                        ConfirmRow(
                            label = "Image",
                            title = image.name,
                            subtitle = "${Formatters.bytes(image.sizeBytes)}  ·  ${image.analysis.kind.label}",
                        )
                        ThinDivider(modifier = Modifier.padding(vertical = 10.dp))
                        ConfirmRow(
                            label = "Options",
                            title = if (verifyAfterWrite) "Verify readback" else "No readback verification",
                            subtitle = if (clearTailSignatures) "Clear tail signatures" else "Keep tail untouched",
                        )
                    }
                }
                Spacer(Modifier.height(13.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Checkbox) { confirmed = !confirmed }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(
                        checked = confirmed,
                        onCheckedChange = { confirmed = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ElectricBlue,
                            checkmarkColor = Color(0xFF031426),
                            uncheckedColor = TextSecondary,
                        ),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "I understand that all data on this drive will be permanently erased.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 11.dp),
                    )
                }
                Spacer(Modifier.height(15.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuietActionButton(
                        text = "Cancel",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        tint = TextSecondary,
                    )
                    GradientActionButton(
                        text = "Erase & flash",
                        onClick = onConfirm,
                        modifier = Modifier.weight(1.35f),
                        enabled = confirmed,
                        icon = Icons.Rounded.Bolt,
                        trailingIcon = null,
                        danger = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Keep the cable connected until the result appears.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmVentoyDialog(
    drive: DriveUi,
    style: VentoyPartitionStyle,
    layout: VentoyLayout,
    isos: List<VentoyIsoUi>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    var confirmed by remember { mutableStateOf(false) }
    val capacity = drive.capacityBytes ?: 0L
    val dataBytes = layout.part1SectorCount * VentoyInstaller.SECTOR_SIZE
    val efiBytes = layout.part2SectorCount * VentoyInstaller.SECTOR_SIZE
    val isoTotalBytes = isos.sumOf { it.sizeBytes }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 500.dp),
            shape = RoundedCornerShape(28.dp),
            color = Ink900,
            contentColor = TextPrimary,
            border = BorderStroke(1.dp, OutlineBlue.copy(alpha = 0.9f)),
            shadowElevation = 18.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = Icons.Rounded.ErrorOutline,
                        tint = WarningAmber,
                        background = WarningDeep,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "ERASE & INSTALL VENTOY?",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                            color = WarningAmber,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Confirm multi-ISO setup",
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "This replaces the partition table and every file on the selected USB drive. It cannot be undone." +
                        if (isos.isEmpty()) {
                            ""
                        } else {
                            " Then your ${isos.size} selected ISO file${if (isos.size == 1) "" else "s"} will be copied into the new Ventoy partition."
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = NavyCard,
                    contentColor = TextPrimary,
                    border = BorderStroke(1.dp, OutlineSoft),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                    ) {
                        ConfirmRow(
                            label = "Target",
                            title = drive.displayName,
                            subtitle = Formatters.bytes(capacity),
                        )
                        ThinDivider(modifier = Modifier.padding(vertical = 10.dp))
                        ConfirmRow(
                            label = "Layout",
                            title = "${style.title} · exFAT data partition",
                            subtitle = "Ventoy data ${Formatters.bytes(dataBytes)}  ·  VTOYEFI ${Formatters.bytes(efiBytes)}",
                        )
                        ThinDivider(modifier = Modifier.padding(vertical = 10.dp))
                        ConfirmRow(
                            label = "Boot files",
                            title = "Ventoy ${VentoyAssets.VERSION} · official bundled files",
                            subtitle = "SHA-256 checked before writing",
                        )
                        ThinDivider(modifier = Modifier.padding(vertical = 10.dp))
                        ConfirmRow(
                            label = "ISO files",
                            title = if (isos.isEmpty()) {
                                "None selected — the Ventoy partition will be empty"
                            } else {
                                "${isos.size} ISO file${if (isos.size == 1) "" else "s"} · ${Formatters.bytes(isoTotalBytes)}"
                            },
                            subtitle = if (isos.isEmpty()) {
                                "You can add them later from a PC"
                            } else {
                                isos.take(3).joinToString(" · ") { it.name } +
                                    if (isos.size > 3) " · +${isos.size - 3} more" else ""
                            },
                        )
                        ThinDivider(modifier = Modifier.padding(vertical = 10.dp))
                        ConfirmRow(
                            label = if (isos.isEmpty()) "Next step" else "After install",
                            title = if (isos.isEmpty()) {
                                "Copy ISO files after reconnecting"
                            } else {
                                "Unplug the drive and boot your PC"
                            },
                            subtitle = if (isos.isEmpty()) {
                                "Then choose one from Ventoy's boot menu."
                            } else {
                                "Choose any of the copied ISO files from Ventoy's menu."
                            },
                        )
                    }
                }
                Spacer(Modifier.height(13.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Checkbox) { confirmed = !confirmed }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(
                        checked = confirmed,
                        onCheckedChange = { confirmed = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ElectricBlue,
                            checkmarkColor = Color(0xFF031426),
                            uncheckedColor = TextSecondary,
                        ),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "I understand that all data on this drive will be permanently erased.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 11.dp),
                    )
                }
                Spacer(Modifier.height(15.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuietActionButton(
                        text = "Cancel",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        tint = TextSecondary,
                    )
                    GradientActionButton(
                        text = "Erase & install",
                        onClick = onConfirm,
                        modifier = Modifier.weight(1.45f),
                        enabled = confirmed,
                        icon = Icons.Rounded.Storage,
                        trailingIcon = null,
                        danger = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Keep the cable connected until Ventoy is installed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmRow(label: String, title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 10.sp),
            color = TextMuted,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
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
