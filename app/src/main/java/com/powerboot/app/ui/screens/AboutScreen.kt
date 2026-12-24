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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.powerboot.app.ui.components.AccentPill
import com.powerboot.app.ui.components.BrandHeader
import com.powerboot.app.ui.components.IconBadge
import com.powerboot.app.ui.components.NoticeBox
import com.powerboot.app.ui.components.NoticeTone
import com.powerboot.app.ui.components.Panel
import com.powerboot.app.ui.components.PowerLogo
import com.powerboot.app.ui.components.QuietActionButton
import com.powerboot.app.ui.components.ThinDivider
import com.powerboot.app.ui.theme.BrightCyan
import com.powerboot.app.ui.theme.DangerRed
import com.powerboot.app.ui.theme.ElectricBlue
import com.powerboot.app.ui.theme.IceBlue
import com.powerboot.app.ui.theme.InfoDeep
import com.powerboot.app.ui.theme.Ink900
import com.powerboot.app.ui.theme.OutlineBlue
import com.powerboot.app.ui.theme.OutlineSoft
import com.powerboot.app.ui.theme.SuccessGreen
import com.powerboot.app.ui.theme.TextMuted
import com.powerboot.app.ui.theme.TextPrimary
import com.powerboot.app.ui.theme.TextSecondary
import com.powerboot.app.ui.theme.WarningAmber
import com.powerboot.app.ui.theme.WarningDeep

@Composable
fun AboutScreen() {
    val uriHandler = LocalUriHandler.current
    var showLicense by remember { mutableStateOf(false) }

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
            item(key = "intro") {
                Column {
                    Text(
                        text = "About PowerBoot",
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "An independent Android take on the Rufus workflow — rebuilt in Kotlin with a dark, blue-first interface.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                    )
                }
            }
            item(key = "identity") {
                Panel(padding = 18.dp) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PowerLogo(size = 58.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "PowerBoot",
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Version 1.3.0  ·  Android 8.0+",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                Spacer(Modifier.height(7.dp))
                                AccentPill(text = "GPL-3.0", color = SuccessGreen)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Four ways to boot: one raw image, a Ventoy multi-ISO drive, or experimental direct-from-phone USB and network modes. No ads, no telemetry and no outbound internet. The INTERNET permission is used only for the local network boot server you start.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = IceBlue,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AccentPill(text = "KOTLIN", color = BrightCyan, icon = Icons.Rounded.Bolt)
                            AccentPill(text = "JETPACK COMPOSE", color = ElectricBlue, icon = Icons.Rounded.Verified)
                        }
                    }
                }
            }
            item(key = "does") {
                AboutSection(title = "What it does") {
                    FeatureRow(
                        icon = Icons.Rounded.Usb,
                        title = "Inspect USB drives",
                        description = "Finds SCSI Bulk-Only mass-storage devices and reads their capacity with INQUIRY and READ CAPACITY(10/16).",
                    )
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    FeatureRow(
                        icon = Icons.Rounded.Bolt,
                        title = "Flash raw & hybrid images",
                        description = "Single-image mode streams a selected image straight from Android's file picker and writes it byte-for-byte with SCSI WRITE(10/16).",
                    )
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    FeatureRow(
                        icon = Icons.Rounded.Storage,
                        title = "Prepare Ventoy multi-ISO drives",
                        description = "Ventoy 1.1.19 mode writes the official boot chain and a 32 MB VTOYEFI partition, creates an exFAT data partition, then copies your selected ISO files directly into it — no need to mount the second partition on Android.",
                    )
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    FeatureRow(
                        icon = Icons.Rounded.Usb,
                        title = "Phone USB drive — root only, experimental",
                        description = "On a rooted phone whose kernel supports USB gadget mass storage, exposes one ISO as a read-only USB CD-ROM or one IMG as a read-only USB disk. A stock phone can't use this mode.",
                    )
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    FeatureRow(
                        icon = Icons.Rounded.Share,
                        title = "Network boot — experimental",
                        description = "Serves one ISO or IMG plus iPXE 2.0.0 over the local Wi-Fi/hotspot to a UEFI PC with HTTP Boot. No root or USB cable; limited to supported firmware and bootable images.",
                    )
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    FeatureRow(
                        icon = Icons.Rounded.Verified,
                        title = "Verify the result",
                        description = "Single-image mode reads every byte back with READ(10/16), compares it with the source and computes SHA-256. Ventoy and direct-boot modes verify samples.",
                    )
                    ThinDivider(modifier = Modifier.padding(vertical = 11.dp))
                    FeatureRow(
                        icon = Icons.Rounded.Security,
                        title = "Clear stale tail signatures",
                        description = "Optionally zeros the last 1 MiB to remove leftover backup headers when the image doesn't fill the drive.",
                    )
                }
            }
            item(key = "limits") {
                Column {
                    AboutSectionTitle("What isn't included")
                    Spacer(Modifier.height(10.dp))
                    Panel(padding = 17.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LimitRow("No general-purpose formatting — exFAT is created only as part of the Ventoy data partition")
                            LimitRow("No general ISO bootloader installation — beyond Ventoy 1.1.19; single-image mode still doesn't extract ISOs or build Windows installers")
                            LimitRow("No compressed images (.zip, .gz, .xz) or DMG/VHD conversion")
                            LimitRow("Ventoy mode is a fresh install only — no in-place update or repair. To add more ISOs later, copy them from a PC into the Ventoy partition")
                            LimitRow("Phone USB drive needs root and kernel USB gadget mass storage — not usable on stock/unrooted phones; experimental and not verified on every ROM")
                            LimitRow("Network boot is experimental UEFI HTTP Boot/iPXE only — no legacy BIOS PXE; optical-only ISOs and many Windows ISOs may fail, and Secure Boot may refuse the image")
                            LimitRow("No UAS-only drives, USB hubs or docks, or optical drives")
                            LimitRow("No flashing while the phone is asleep or the app is swiped away")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    NoticeBox(
                        text = "Android doesn't expose desktop-style disk-management APIs. PowerBoot writes raw sectors directly for its USB-drive modes. Presenting the phone as USB storage needs root and kernel gadget support; network boot instead relies on a UEFI PC's HTTP Boot/iPXE support and is experimental.",
                        tone = NoticeTone.INFO,
                        title = "Why these limits?",
                    )
                }
            }
            item(key = "rufus") {
                AboutSection(title = "Rufus heritage") {
                    Text(
                        text = "PowerBoot is inspired by Rufus, the reliable USB formatting utility for Windows by Pete Batard and contributors. The workflow — pick a drive, pick an image, confirm, flash, verify — is deliberately familiar.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(11.dp))
                    Text(
                        text = "This is an independent Android project. It is not affiliated with or endorsed by the Rufus project, and it doesn't include Rufus code, icons or artwork.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary.copy(alpha = 0.9f),
                    )
                    Spacer(Modifier.height(14.dp))
                    QuietActionButton(
                        text = "Rufus on GitHub",
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = { runCatching { uriHandler.openUri("https://github.com/pbatard/rufus") } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    QuietActionButton(
                        text = "rufus.ie",
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = { runCatching { uriHandler.openUri("https://rufus.ie") } },
                        tint = BrightCyan,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item(key = "legal") {
                AboutSection(title = "Legal & licence") {
                    Text(
                        text = "PowerBoot 1.3.0 · Copyright © 2026 PowerBoot contributors.",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. It is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    QuietActionButton(
                        text = "View GPL-3.0 licence & notices",
                        icon = Icons.Rounded.Description,
                        onClick = { showLicense = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item(key = "footer") {
                Text(
                    text = "Built with Kotlin, Jetpack Compose and the USB host APIs that ship with Android.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showLicense) {
        LicenseDialog(onDismiss = { showLicense = false })
    }
}

@Composable
private fun AboutSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = TextPrimary,
    )
}

@Composable
private fun AboutSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        AboutSectionTitle(title)
        Spacer(Modifier.height(10.dp))
        Panel(padding = 17.dp) {
            Column { content() }
        }
    }
}

@Composable
private fun FeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
) {
    Row(verticalAlignment = Alignment.Top) {
        IconBadge(icon = icon, tint = ElectricBlue, background = InfoDeep, size = 38.dp, iconSize = 19.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Spacer(Modifier.height(3.dp))
            Text(text = description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}

@Composable
private fun LimitRow(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = WarningAmber,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LicenseDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val notices = remember {
        """
        PowerBoot — an independent Rufus-inspired Android utility
        Copyright © 2026 PowerBoot contributors

        This program is free software: you can redistribute it and/or modify it under the
        terms of the GNU General Public License as published by the Free Software Foundation,
        either version 3 of the License, or (at your option) any later version.

        This program is distributed in the hope that it will be useful, but WITHOUT ANY
        WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
        PARTICULAR PURPOSE. See the GNU General Public License below for more details.

        Third-party libraries:
        • AndroidX, Jetpack Compose and Kotlin are used under their respective open-source
          licences (Apache License 2.0 / Kotlin licence).
        • Ventoy 1.1.19 is bundled unmodified for the Ventoy multi-ISO mode, licensed GPL-3.0
          (https://github.com/ventoy/Ventoy). Its boot images remain the work of the Ventoy
          project and its contributors.
        • The exFAT layout builder and Ventoy install sequence were adapted from Ventoid
          (https://github.com/GPLaider/Ventoid), licensed GPL-3.0-only. See
          THIRD_PARTY_NOTICES.md in the source repository for details.
        • XZ for Java (org.tukaani:xz 1.10) is used to decompress the bundled Ventoy images.
          It is released into the public domain.
        • iPXE 2.0.0 UEFI boot binaries and Secure Boot shims are bundled unmodified for the
          experimental Network boot mode, licensed GPL-2.0-or-later (https://ipxe.org).
          PowerBoot is not affiliated with or endorsed by the iPXE project.
        • Rufus is a separate project by Pete Batard and contributors, licensed GPL-3.0.
          PowerBoot is not affiliated with or endorsed by that project and includes no Rufus
          source code, icons or artwork.

        --------------------------------------------------------------------------------


        """.trimIndent()
    }
    val licenseBody = remember {
        runCatching {
            context.assets.open("LICENSE.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse { "The full GPL-3.0 text could not be loaded. See https://www.gnu.org/licenses/gpl-3.0.txt" }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .widthIn(max = 620.dp)
                .heightIn(max = 700.dp),
            shape = RoundedCornerShape(26.dp),
            color = Ink900,
            contentColor = TextPrimary,
            border = BorderStroke(1.dp, OutlineBlue),
            shadowElevation = 18.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        icon = Icons.Rounded.Description,
                        tint = ElectricBlue,
                        background = InfoDeep,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Spacer(Modifier.width(11.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Licence & notices",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = "GNU General Public License v3.0",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    QuietActionButton(
                        text = "Close",
                        onClick = onDismiss,
                        tint = TextSecondary,
                    )
                }
                Spacer(Modifier.height(16.dp))
                ThinDivider()
                Spacer(Modifier.height(15.dp))
                Text(
                    text = notices,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = licenseBody,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    ),
                    color = TextSecondary,
                )
                Spacer(Modifier.height(16.dp))
                QuietActionButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
