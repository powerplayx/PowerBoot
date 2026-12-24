package com.powerboot.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.powerboot.app.ui.theme.BrightCyan
import com.powerboot.app.ui.theme.DangerDeep
import com.powerboot.app.ui.theme.DangerRed
import com.powerboot.app.ui.theme.DeepBlue
import com.powerboot.app.ui.theme.ElectricBlue
import com.powerboot.app.ui.theme.GlowBlue
import com.powerboot.app.ui.theme.IceBlue
import com.powerboot.app.ui.theme.InfoDeep
import com.powerboot.app.ui.theme.Ink900
import com.powerboot.app.ui.theme.Ink950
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

enum class NoticeTone { INFO, WARNING, ERROR, SUCCESS }

@Composable
fun PowerLogo(
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val side = this.size.minDimension
        val radius = side * 0.29f
        val rect = Rect(0f, 0f, side, side)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF62BCFF), ElectricBlue, DeepBlue),
                start = Offset(0f, 0f),
                end = Offset(side, side),
            ),
            topLeft = rect.topLeft,
            size = rect.size,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
        )
        // Inner glass ring
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset(side * 0.07f, side * 0.07f),
            size = androidx.compose.ui.geometry.Size(side * 0.86f, side * 0.86f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius * 0.8f, radius * 0.8f),
            style = Stroke(width = side * 0.035f),
        )
        // The brand mark is a tilted USB flash drive: white connector, dark body and a cyan LED.
        val unit = side / 108f
        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun span(width: Float, height: Float) =
            androidx.compose.ui.geometry.Size(width * unit, height * unit)
        fun corner(radius: Float) =
            androidx.compose.ui.geometry.CornerRadius(radius * unit, radius * unit)
        rotate(degrees = -30f, pivot = Offset(side / 2f, side / 2f)) {
            drawRoundRect(
                color = Color(0xFFF0F8FF),
                topLeft = at(46f, 21f),
                size = span(16f, 16f),
                cornerRadius = corner(2.5f),
            )
            drawRoundRect(
                color = Color(0xFF164A8A),
                topLeft = at(49f, 25.5f),
                size = span(4f, 5.5f),
                cornerRadius = corner(1.5f),
            )
            drawRoundRect(
                color = Color(0xFF164A8A),
                topLeft = at(56f, 25.5f),
                size = span(4f, 5.5f),
                cornerRadius = corner(1.5f),
            )
            drawRoundRect(
                color = Color(0xFFB8DBFF),
                topLeft = at(42f, 34f),
                size = span(24f, 8f),
                cornerRadius = corner(2f),
            )
            drawRoundRect(
                color = Color(0xFF04203E),
                topLeft = at(38f, 40f),
                size = span(32f, 48f),
                cornerRadius = corner(8f),
            )
            drawRoundRect(
                color = Color(0xFF1C6AD1),
                topLeft = at(40f, 41.5f),
                size = span(28f, 6.5f),
                cornerRadius = corner(3.5f),
            )
            drawRoundRect(
                color = Color(0xFF62D3FF),
                topLeft = at(46f, 61f),
                size = span(16f, 7f),
                cornerRadius = corner(3.5f),
            )
            drawRoundRect(
                color = Color(0xFFE9FBFF),
                topLeft = at(50f, 63.5f),
                size = span(8f, 2f),
                cornerRadius = corner(1f),
            )
            drawRoundRect(
                color = Color(0xFF0A3564),
                topLeft = at(46f, 78f),
                size = span(16f, 2.8f),
                cornerRadius = corner(1.4f),
            )
        }
    }
}

@Composable
fun BrandHeader(
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PowerLogo()
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "PowerBoot",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
            Text(
                text = "BOOTABLE USB CREATOR",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                color = ElectricBlue,
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun StepHeader(
    number: String,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(InfoDeep)
                .border(1.dp, ElectricBlue.copy(alpha = 0.35f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = ElectricBlue,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    color: Color = NavyCard,
    borderColor: Color = OutlineSoft,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = color,
        contentColor = TextPrimary,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(modifier = Modifier.padding(padding)) {
            content()
        }
    }
}

@Composable
fun AccentPill(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = ElectricBlue,
    background: Color = color.copy(alpha = 0.12f),
    icon: ImageVector? = null,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = background,
        contentColor = color,
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = color)
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = ElectricBlue,
    background: Color = tint.copy(alpha = 0.12f),
    size: Dp = 42.dp,
    iconSize: Dp = 21.dp,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.31f))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun NoticeBox(
    text: String,
    tone: NoticeTone,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val (tint, background) = when (tone) {
        NoticeTone.INFO -> ElectricBlue to InfoDeep
        NoticeTone.WARNING -> WarningAmber to WarningDeep
        NoticeTone.ERROR -> DangerRed to DangerDeep
        NoticeTone.SUCCESS -> SuccessGreen to SuccessDeep
    }
    val icon = when (tone) {
        NoticeTone.INFO -> Icons.Rounded.Info
        NoticeTone.WARNING -> Icons.Rounded.ErrorOutline
        NoticeTone.ERROR -> Icons.Rounded.ErrorOutline
        NoticeTone.SUCCESS -> Icons.Rounded.CheckCircle
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = background.copy(alpha = 0.82f),
        contentColor = TextPrimary,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.26f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = tint,
                    )
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary.copy(alpha = 0.9f),
                )
            }
        }
    }
}

@Composable
fun GradientActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector = Icons.Rounded.Bolt,
    trailingIcon: ImageVector? = Icons.AutoMirrored.Rounded.ArrowForward,
    danger: Boolean = false,
) {
    val shape = RoundedCornerShape(18.dp)
    val colors = when {
        danger && enabled -> listOf(Color(0xFFFF8A8F), DangerRed, Color(0xFFE04E63))
        else -> listOf(Color(0xFF6BC4FF), ElectricBlue, DeepBlue)
    }
    val background: Brush = if (enabled) {
        Brush.horizontalGradient(colors)
    } else {
        SolidColor(NavyRaised)
    }
    val contentColor = when {
        !enabled -> TextMuted
        danger -> Color(0xFF2B0509)
        else -> Color(0xFF031426)
    }
    val borderColor = when {
        !enabled -> OutlineSoft
        danger -> Color(0xFFFFB1B6).copy(alpha = 0.45f)
        else -> Color(0xFFB9E4FF).copy(alpha = 0.55f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                ),
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            if (trailingIcon != null) {
                Icon(trailingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(21.dp))
            }
        }
    }
}

@Composable
fun QuietActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tint: Color = ElectricBlue,
) {
    val shape = RoundedCornerShape(15.dp)
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (enabled) tint.copy(alpha = 0.085f) else NavyRaised.copy(alpha = 0.5f),
        contentColor = if (enabled) tint else TextMuted,
        border = BorderStroke(1.dp, if (enabled) tint.copy(alpha = 0.25f) else OutlineSoft),
    ) {
        Row(
            modifier = Modifier
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp), tint = if (enabled) tint else TextMuted)
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) tint else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SettingToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(
            icon = icon,
            tint = if (checked) ElectricBlue else TextMuted,
            background = if (checked) InfoDeep else NavyRaised,
            size = 40.dp,
            iconSize = 19.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) TextPrimary else TextMuted,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF031426),
                checkedTrackColor = ElectricBlue,
                checkedBorderColor = ElectricBlue,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = NavyHighest,
                uncheckedBorderColor = OutlineBlue,
                disabledCheckedTrackColor = OutlineBlue,
                disabledUncheckedTrackColor = NavyCard,
            ),
        )
    }
}

@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(OutlineSoft.copy(alpha = 0.75f)),
    )
}

@Composable
fun MetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary,
    align: TextAlign = TextAlign.Start,
) {
    Column(modifier = modifier, horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 10.sp),
            color = TextMuted,
            textAlign = align,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            ),
            color = valueColor,
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawRect(color = Ink950)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x66316DD0), Color(0x221B4382), Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.02f),
                radius = size.width * 0.95f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x33126E9E), Color.Transparent),
                center = Offset(size.width * 0.05f, size.height * 0.72f),
                radius = size.width * 0.75f,
            ),
        )
    }
}

@Composable
fun HeroStatusOrb(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val side = this.size.minDimension
        val center = Offset(side / 2f, side / 2f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tint.copy(alpha = 0.28f), tint.copy(alpha = 0.06f), Color.Transparent),
                center = center,
                radius = side * 0.52f,
            ),
            radius = side * 0.52f,
            center = center,
        )
        drawCircle(
            color = NavyRaised,
            radius = side * 0.36f,
            center = center,
        )
        drawCircle(
            brush = Brush.linearGradient(listOf(tint.copy(alpha = 0.9f), tint.copy(alpha = 0.35f))),
            radius = side * 0.36f,
            center = center,
            style = Stroke(width = side * 0.025f, cap = StrokeCap.Round),
        )
        drawCircle(
            color = tint.copy(alpha = 0.12f),
            radius = side * 0.27f,
            center = center,
        )
    }
}
