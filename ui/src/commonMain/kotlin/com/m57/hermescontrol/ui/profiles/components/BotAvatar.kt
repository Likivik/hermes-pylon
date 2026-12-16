package com.m57.hermescontrol.ui.profiles.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m57.hermescontrol.data.model.BotAvatarMeta
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.ui.media.HermesRemoteImage

/**
 * A profile's face: the uploaded photo when there is one, the generated disc otherwise.
 *
 * [photo] is the `data:image/...;base64,...` URL the gateway returns for `profiles.get_asset`.
 * Rendering goes through [HermesRemoteImage], so no target learns about a decoder here.
 */
@Composable
fun BotAvatar(
    name: String,
    avatar: BotAvatarMeta?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    photo: String? = null,
) {
    val shape = remember(avatar?.shape, size) { resolveAvatarShape(avatar?.shape, size) }
    val fallbackColor = MaterialTheme.colorScheme.primaryContainer
    val backgroundColor = remember(avatar?.color, fallbackColor) { resolveAvatarColor(avatar?.color, fallbackColor) }
    val icon = remember(avatar?.icon) { resolveAvatarIcon(avatar?.icon) }

    Box(
        modifier = modifier.size(size).testTag("bot_avatar_$name"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.fillMaxSize().clip(shape).background(backgroundColor),
            contentAlignment = Alignment.Center,
        ) {
            if (photo != null) {
                HermesRemoteImage(
                    url = photo,
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (icon != null) {
                HermesSymbol(
                    icon = icon,
                    contentDescription = name,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    size = size * 0.55f,
                )
            } else {
                Text(
                    text = remember(name) { extractInitials(name) },
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = (size.value * 0.4f).sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

fun resolveAvatarShape(
    shapeKey: String?,
    size: Dp,
): Shape =
    when (shapeKey?.trim()?.lowercase()) {
        "square" -> RoundedCornerShape(size * 0.15f)
        "rounded" -> RoundedCornerShape(size * 0.32f)
        "hexagon" -> CutCornerShape(size * 0.25f)
        else -> CircleShape
    }

fun resolveAvatarIcon(iconKey: String?): HermesIcon? =
    when (iconKey?.trim()?.lowercase()) {
        "code" -> HermesIcon.Code
        "build" -> HermesIcon.Build
        "psychology" -> HermesIcon.Psychology
        "science" -> HermesIcon.Science
        "bolt" -> HermesIcon.Bolt
        "sensors" -> HermesIcon.Sensors
        "extension" -> HermesIcon.Extension
        "robot" -> HermesIcon.SmartToy
        else -> null
    }

fun resolveAvatarColor(
    color: String?,
    fallback: Color,
): Color {
    if (color == null || !color.matches(Regex("^#[0-9A-Fa-f]{6}$"))) return fallback
    // inventory: intentional-ignore — an avatar that fails to decode renders the initial
    return runCatching { Color(0xFF000000L or color.drop(1).toLong(16)) }.getOrDefault(fallback)
}

fun extractInitials(name: String): String {
    val parts =
        name.trim().removePrefix("@").split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotBlank() }
    if (parts.isEmpty()) return "?"
    return if (parts.size > 1) {
        parts.take(2).joinToString("") { it.first().uppercase() }
    } else {
        parts.single().take(2).uppercase()
    }
}
