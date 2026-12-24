package com.powerboot.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.powerboot.app.core.Formatters
import com.powerboot.app.core.NetworkBootServer
import com.powerboot.app.data.PhoneUsbSupport
import com.powerboot.app.ui.DirectBootFileUi
import com.powerboot.app.ui.FlashOperationUi
import com.powerboot.app.ui.PhoneUsbCheckUi
import com.powerboot.app.ui.PowerBootUiState
import com.powerboot.app.ui.canStartFlash
import com.powerboot.app.ui.components.AccentPill
import com.powerboot.app.ui.components.BrandHeader
import com.powerboot.app.ui.components.GradientActionButton
import com.powerboot.app.ui.components.HeroStatusOrb
import com.powerboot.app.ui.components.IconBadge
import com.powerboot.app.ui.components.NoticeBox
import com.powerboot.app.ui.components.NoticeTone
import com.powerboot.app.ui.components.Panel
import com.powerboot.app.ui.components.QuietActionButton
import com.powerboot.app.ui.components.StepHeader
import com.powerboot.app.ui.components.ThinDivider
import com.powerboot.app.ui.directBootBlocker
import com.powerboot.app.ui.theme.BrightCyan
import com.powerboot.app.ui.theme.DangerDeep
import com.powerboot.app.ui.theme.DangerRed
import com.powerboot.app.ui.theme.ElectricBlue
import com.powerboot.app.ui.theme.IceBlue
import com.powerboot.app.ui.theme.InfoDeep
import com.powerboot.app.ui.theme.NavyRaised
import com.powerboot.app.ui.theme.OutlineSoft
import com.powerboot.app.ui.theme.SuccessDeep
import com.powerboot.app.ui.theme.SuccessGreen
import com.powerboot.app.ui.theme.TextMuted
import com.powerboot.app.ui.theme.TextPrimary
import com.powerboot.app.ui.theme.TextSecondary
import com.powerboot.app.ui.theme.WarningAmber
import com.powerboot.app.ui.theme.WarningDeep

@Composable
fun PhoneUsbSetupSection(
    state: PowerBootUiState,
    onPickFile: () -> Unit,
    onClearFile: () -> Unit,
    onCheckSupport: () -> Unit,
    onStart: () -> Unit,
) {
    val check = state.phoneUsbCheck
    val supported = (check as? PhoneUsbCheckUi.Done)?.support as? PhoneUsbSupport.Supported
    val blocker = directBootBlocker(state)
    val file = state.directBootFile
    Column {
        StepHeader(
            number = "01",
            title = "Phone USB drive",
            subtitle = "Expose an ISO or IMG stored on this phone as a virtual USB CD-ROM or disk for a PC. Experimental and root-only.",
        )
        Spacer(Modifier.height(12.dp))
        Panel(padding = 16.dp) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = Icons.Rounded.Usb,
                        tint = WarningAmber,
                        background = WarningDeep,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phone USB drive", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text("ROOT REQUIRED  ·  EXPERIMENTAL", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 10.sp), color = WarningAmber)
                    }
                }
                Spacer(Modifier.height(14.dp))
                when (check) {
                    PhoneUsbCheckUi.Unknown -> {
                        NoticeBox(
                            text = "A stock Android phone cannot expose a file as USB storage. This mode uses root to attach your ISO or IMG to Android's USB gadget. PowerBoot never roots the phone itself.",
                            tone = NoticeTone.WARNING,
                            title = "Root access is required",
                        )
                        Spacer(Modifier.height(12.dp))
                        QuietActionButton(
                            text = "Check root & USB support",
                            icon = Icons.Rounded.Shield,
                            onClick = onCheckSupport,
                            modifier = Modifier.fillMaxWidth(),
                            tint = WarningAmber,
                        )
                    }

                    PhoneUsbCheckUi.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = BrightCyan, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Checking for root and USB gadget support…", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }

                    is PhoneUsbCheckUi.Done -> when (val support = check.support) {
                        is PhoneUsbSupport.Unsupported -> {
                            NoticeBox(
                                text = support.reason,
                                tone = NoticeTone.ERROR,
                                title = "Phone USB drive isn't available on this phone",
                            )
                            if (!support.detail.isNullOrBlank()) {
                                Spacer(Modifier.height(9.dp))
                                Text(support.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Spacer(Modifier.height(12.dp))
                            QuietActionButton(
                                text = "Check again",
                                icon = Icons.Rounded.Refresh,
                                onClick = onCheckSupport,
                                modifier = Modifier.fillMaxWidth(),
                                tint = TextSecondary,
                            )
                        }

                        is PhoneUsbSupport.Supported -> {
                            NoticeBox(
                                text = "Root and USB gadget mass storage are available on ${support.capabilities.udc}. FunctionFS: ${if (support.capabilities.hasFunctionFs) "detected" else "not detected"}.",
                                tone = NoticeTone.SUCCESS,
                                title = "Device check passed",
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "ISO OR IMG FILE",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                                    color = TextMuted,
                                    modifier = Modifier.weight(1f),
                                )
                                if (file != null) {
                                    QuietActionButton(
                                        text = "Change",
                                        icon = Icons.Rounded.FolderOpen,
                                        onClick = onPickFile,
                                        tint = BrightCyan,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            if (file == null) {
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
                                            "Choose one file. ISO files appear as a read-only USB CD-ROM; IMG files appear as a read-only USB disk. The PC sees the phone, not your Android storage.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(9.dp))
                                QuietActionButton(
                                    text = "Choose ISO or IMG",
                                    icon = Icons.Rounded.FolderOpen,
                                    onClick = onPickFile,
                                    modifier = Modifier.fillMaxWidth(),
                                    tint = BrightCyan,
                                )
                            } else {
                                DirectBootFileRow(file = file, onClear = onClearFile)
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    if (file.isIso) {
                                        "Will be exposed as a read-only USB CD-ROM — the best choice for ISO installers."
                                    } else {
                                        "Will be exposed as a read-only USB disk — best for raw or hybrid IMG files with a bootable partition."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            NoticeBox(
                                text = "Keep PowerBoot open and the screen on. Connect the phone to the PC with a USB data cable (not an OTG adapter). Normal MTP/ADB may disconnect. Stop the virtual drive in the app afterwards; if anything looks wrong, a reboot restores normal USB. This root path is experimental and not verified on every ROM.",
                                tone = NoticeTone.WARNING,
                                title = "Before you start",
                            )
                            if (state.isLoadingDirectBootFile) {
                                Spacer(Modifier.height(10.dp))
                                Text("Reading the selected file…", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
        if (supported != null) {
            Spacer(Modifier.height(14.dp))
            if (blocker != null) {
                DirectBootBlockerHint(blocker)
                Spacer(Modifier.height(10.dp))
            }
            GradientActionButton(
                text = if (state.isStartingDirectBoot) "Starting phone USB drive…" else "Start phone USB drive",
                icon = Icons.Rounded.Usb,
                onClick = onStart,
                enabled = state.canStartFlash,
            )
            Spacer(Modifier.height(11.dp))
            Text(
                "Read-only media: the PC can boot from the file but cannot write to your ISO/IMG. Normal USB functions return when you stop the mode.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
fun NetworkBootSetupSection(
    state: PowerBootUiState,
    onPickFile: () -> Unit,
    onClearFile: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onStart: () -> Unit,
) {
    val blocker = directBootBlocker(state)
    val file = state.directBootFile
    val addresses = state.networkAddresses
    Column {
        StepHeader(
            number = "01",
            title = "Network boot",
            subtitle = "Serve an ISO or IMG over Wi-Fi to a UEFI PC using HTTP Boot and iPXE. No root; experimental and firmware-dependent.",
        )
        Spacer(Modifier.height(12.dp))
        Panel(padding = 16.dp) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = Icons.Rounded.Share,
                        tint = SuccessGreen,
                        background = SuccessDeep,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Network boot server", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text("NO ROOT  ·  UEFI HTTP BOOT  ·  EXPERIMENTAL", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp, fontSize = 9.sp), color = SuccessGreen)
                    }
                }
                Spacer(Modifier.height(15.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ISO OR IMG TO SERVE",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                        color = TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    if (file != null) {
                        QuietActionButton(
                            text = "Change",
                            icon = Icons.Rounded.FolderOpen,
                            onClick = onPickFile,
                            tint = BrightCyan,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (file == null) {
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
                                "Choose one .iso or .img file to serve. The file stays on the phone; the PC downloads only the parts iPXE asks for.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                    QuietActionButton(
                        text = "Choose ISO or IMG",
                        icon = Icons.Rounded.FolderOpen,
                        onClick = onPickFile,
                        modifier = Modifier.fillMaxWidth(),
                        tint = BrightCyan,
                    )
                } else {
                    DirectBootFileRow(file = file, onClear = onClearFile)
                    Spacer(Modifier.height(7.dp))
                    Text(
                        if (file.isIso) "Serving as an iPXE HTTP SAN target. ISO installers that contain a UEFI-bootable partition or hybrid layout have the best chance." else "Serving as an iPXE HTTP SAN target. Best for raw or hybrid IMG files with a UEFI-bootable partition.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Spacer(Modifier.height(15.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "PHONE NETWORK ADDRESS",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                        color = TextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    QuietActionButton(
                        text = "Refresh",
                        icon = Icons.Rounded.Refresh,
                        onClick = onRefreshNetwork,
                        tint = BrightCyan,
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (addresses.isEmpty()) {
                    NoticeBox(
                        text = "No Wi-Fi or hotspot IPv4 address was found. Connect the phone to the same Wi-Fi network as the PC, or turn on the phone's Wi-Fi hotspot, then tap Refresh.",
                        tone = NoticeTone.WARNING,
                        title = "No network address yet",
                    )
                } else {
                    Text(
                        text = addresses.joinToString("   ·   "),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                        color = BrightCyan,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "PowerBoot will show the exact boot URLs after starting the server on port ${NetworkBootServer.DEFAULT_PORT} (or a free port).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(13.dp))
                NoticeBox(
                    text = "UEFI PCs only; legacy BIOS PXE is not included. This mode works best with a UEFI-bootable IMG or hybrid ISO. Optical-only ISOs and many Windows ISOs may fail. Secure Boot may refuse the chosen image's own bootloader — disable Secure Boot on the PC if needed. It also needs a firmware HTTP Boot / Network Boot menu that lets you enter a URL.",
                    tone = NoticeTone.WARNING,
                    title = "Experimental — know the limits",
                )
                Spacer(Modifier.height(11.dp))
                NoticeBox(
                    text = "No USB cable or root needed. The PC and phone must be on the same Wi-Fi network, or the PC can connect to the phone's hotspot. Keep PowerBoot open while the PC boots; stop the server in PowerBoot afterwards.",
                    tone = NoticeTone.INFO,
                    title = "How it works",
                )
                if (state.isLoadingDirectBootFile) {
                    Spacer(Modifier.height(10.dp))
                    Text("Reading the selected file…", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (blocker != null) {
            DirectBootBlockerHint(blocker)
            Spacer(Modifier.height(10.dp))
        }
        GradientActionButton(
            text = if (state.isStartingDirectBoot) "Starting network boot…" else "Start network boot server",
            icon = Icons.Rounded.Share,
            onClick = onStart,
            enabled = state.canStartFlash,
        )
        Spacer(Modifier.height(11.dp))
        Text(
            "The app opens a local HTTP server on this Wi-Fi network. It does not contact the internet or send your file anywhere else.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
}

@Composable
private fun DirectBootBlockerHint(text: String) {
    Row(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(15.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextSecondary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DirectBootFileRow(file: DirectBootFileUi, onClear: () -> Unit) {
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
                    text = file.name,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    "${Formatters.bytes(file.sizeBytes)}  ·  ${if (file.isIso) "ISO" else "IMG"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove ${file.name}",
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun PhoneUsbActiveScreen(
    operation: FlashOperationUi.ActivePhoneUsb,
    onStop: () -> Unit,
) {
    BackHandler(onBack = onStop)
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
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                    HeroStatusOrb(icon = Icons.Rounded.Usb, tint = WarningAmber, size = 132.dp)
                    Icon(Icons.Rounded.Usb, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(52.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text("PHONE USB DRIVE ACTIVE", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.7.sp), color = WarningAmber)
                Spacer(Modifier.height(8.dp))
                Text("Your phone is a USB drive.", style = MaterialTheme.typography.headlineLarge, color = TextPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(9.dp))
                Text(
                    "${operation.fileName} is exposed as a read-only ${if (operation.cdrom) "USB CD-ROM" else "USB disk"}. Connect the phone to the PC with a USB data cable and pick it in the PC boot menu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(22.dp))
            Panel(padding = 17.dp) {
                Column {
                    DirectBootSummaryRow("File", operation.fileName, Formatters.bytes(operation.fileSizeBytes))
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    DirectBootSummaryRow("Exposed as", if (operation.cdrom) "Read-only USB CD-ROM" else "Read-only USB disk", "PowerBoot virtual media")
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    DirectBootSummaryRow("USB gadget", operation.udc, operation.gadgetPath)
                    Spacer(Modifier.height(14.dp))
                    NoticeBox(
                        text = "Keep PowerBoot open and the screen on. Android's MTP/ADB may disconnect. Connect the phone to the PC with a USB data cable (not an OTG adapter). The PC boots or reads only; it cannot write to your ISO/IMG. Stop this mode when finished — if USB looks wrong, a reboot restores normal functions.",
                        tone = NoticeTone.WARNING,
                        title = "Experimental root mode",
                    )
                    Spacer(Modifier.height(13.dp))
                    DirectBootNextStep(1, "Connect the phone to the PC with a USB data cable.")
                    Spacer(Modifier.height(8.dp))
                    DirectBootNextStep(2, "Open the PC boot menu and choose the phone's USB CD-ROM or USB disk.")
                    Spacer(Modifier.height(8.dp))
                    DirectBootNextStep(3, "After booting, return to PowerBoot and stop the phone USB drive.")
                }
            }
            Spacer(Modifier.height(19.dp))
            GradientActionButton(
                text = "Stop phone USB drive",
                icon = Icons.Rounded.StopCircle,
                trailingIcon = null,
                onClick = onStop,
                danger = true,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "This mode doesn't erase or modify anything on your phone. It serves the selected file read-only to the USB host.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun NetworkBootActiveScreen(
    operation: FlashOperationUi.ActiveNetworkBoot,
    onStop: () -> Unit,
) {
    BackHandler(onBack = onStop)
    val primary = operation.addresses.firstOrNull() ?: "127.0.0.1"
    val baseUrl = "http://$primary:${operation.port}"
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
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                    HeroStatusOrb(icon = Icons.Rounded.Wifi, tint = SuccessGreen, size = 132.dp)
                    Icon(Icons.Rounded.Wifi, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(52.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text("NETWORK BOOT SERVER RUNNING", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.7.sp), color = SuccessGreen)
                Spacer(Modifier.height(8.dp))
                Text("Connect your PC over Wi-Fi.", style = MaterialTheme.typography.headlineLarge, color = TextPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(9.dp))
                Text(
                    "PowerBoot is serving ${operation.fileName} (${Formatters.bytes(operation.fileSizeBytes)}) over your local network. There is no USB cable to connect.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(22.dp))
            Panel(padding = 17.dp) {
                Column {
                    DirectBootSummaryRow("File", operation.fileName, Formatters.bytes(operation.fileSizeBytes))
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    DirectBootSummaryRow("Server address", baseUrl, if (operation.addresses.size > 1) "Other phone addresses: ${operation.addresses.drop(1).joinToString(", ")}" else "Phone and PC must be on the same Wi-Fi or hotspot")
                    Spacer(Modifier.height(14.dp))
                    Text("BOOT URLS — ENTER ONE IN THE PC'S UEFI HTTP BOOT MENU", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 10.sp), color = BrightCyan)
                    Spacer(Modifier.height(9.dp))
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            NetworkBootServer.BOOT_ENTRYPOINTS.forEach { (label, path) ->
                                Column {
                                    Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp), color = TextPrimary)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "$baseUrl$path",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp),
                                        color = IceBlue,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    NoticeBox(
                        text = "1. Connect the PC and phone to the same Wi-Fi network, or connect the PC to this phone's hotspot.\n2. On the PC, open the UEFI boot menu and choose HTTP Boot or Network Boot.\n3. Enter the URL for the PC's architecture (x86-64 is usual). iPXE loads automatically and tries to SAN-boot the selected file.\n4. Keep PowerBoot open and the phone awake while the PC boots.",
                        tone = NoticeTone.INFO,
                        title = "On the PC",
                    )
                    Spacer(Modifier.height(12.dp))
                    NoticeBox(
                        text = "Experimental, UEFI only (no legacy BIOS PXE). Works best with a UEFI-bootable IMG or a hybrid ISO; optical-only ISOs and many Windows ISOs may fail to boot. Secure Boot may refuse the image's own bootloader even if the signed iPXE loads — disable Secure Boot on the PC if needed. Only use this server on a network you trust.",
                        tone = NoticeTone.WARNING,
                        title = "Compatibility limits",
                    )
                }
            }
            Spacer(Modifier.height(19.dp))
            GradientActionButton(
                text = "Stop network boot server",
                icon = Icons.Rounded.StopCircle,
                trailingIcon = null,
                onClick = onStop,
                danger = true,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "The server runs only while this screen is active. It serves the selected file and the iPXE boot files; it makes no internet requests.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DirectBootSummaryRow(label: String, title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 10.sp), color = TextMuted)
        Spacer(Modifier.height(3.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

@Composable
private fun DirectBootNextStep(number: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(ElectricBlue.copy(alpha = 0.18f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp), color = BrightCyan)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp), color = IceBlue, modifier = Modifier.weight(1f))
    }
}
