package com.m57.hermescontrol.ui.chat.rail

import androidx.compose.ui.graphics.Color
import com.m57.hermescontrol.theme.HermesAvatarPalette

/** Title→emoji heuristic (auto-icon when no explicitly assigned icon). */
private val EmojiGroups =
    listOf<Pair<Regex, String>>(
        Regex("[аа]dhd|ади|внимание|фокус|focus") to "🧠",
        Regex("игра|рол|rp|roleplay|tavern|silly|персонаж|сцена") to "🎲",
        Regex("hermes|агент|agent|бот|bot") to "🤖",
        Regex("диза[iяй]|design|ui|ux|макет|лого") to "🎨",
        Regex("код|code|dev|разработ|программ|билд|build|github|git|репо") to "💻",
        Regex("план|plan|roadmap|дорожная|задач|todo") to "📋",
        Regex("заметк|note|идея|idea|мозг|мысл") to "💡",
        Regex("сервер|server|хост|deploy|инфра|nix") to "🛠️",
        Regex("деньг|деньги|money|бизнес|работ|ваканс|зарплат") to "💰",
        Regex("напомин|remind|позво|провер") to "⏰",
        Regex("рус|ru |язык|перевод") to "🌐",
        Regex("купл|покуп|shopp|магаз|авито|заказ") to "🛒",
        Regex("медиц|врач|health|здоров") to "🩺",
        Regex("музык|music|песн|плейлист") to "🎵",
        Regex("фото|аниме|изображ|картин|image|art|рисун") to "🖼️",
    )

fun heuristicEmoji(title: String): String {
    val t = title.lowercase()
    for ((re, emoji) in EmojiGroups) {
        if (re.containsMatchIn(t)) return emoji
    }
    return ""
}

fun railColorFor(sessionId: String): Color {
    val hash = sessionId.fold(0) { acc, c -> (acc * 31 + c.code) and 0x7FFFFFFF }
    return HermesAvatarPalette[hash % HermesAvatarPalette.size]
}

private val ProjectColorNames =
    mapOf(
        "blue" to Color(0xFF3B82F6),
        "indigo" to Color(0xFF6366F1),
        "violet" to Color(0xFF8B5CF6),
        "purple" to Color(0xFFA855F7),
        "pink" to Color(0xFFEC4899),
        "red" to Color(0xFFEF4444),
        "orange" to Color(0xFFF97316),
        "amber" to Color(0xFFF59E0B),
        "yellow" to Color(0xFFEAB308),
        "green" to Color(0xFF22C55E),
        "emerald" to Color(0xFF10B981),
        "teal" to Color(0xFF14B8A6),
        "cyan" to Color(0xFF06B6D4),
        "gray" to Color(0xFF6B7280),
        "grey" to Color(0xFF6B7280),
    )

/** Server project color → Compose color; null means unusable and the row stays neutral. */
fun projectTint(token: String?): Color? {
    val raw = token?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    ProjectColorNames[raw]?.let { return it }
    val hex = raw.removePrefix("#")
    return when (hex.length) {
        6 -> {
            // inventory: intentional-ignore — a malformed hex token leaves the row neutral
            runCatching { Color(("FF$hex").toLong(16)) }.getOrNull()
        }
        8 -> {
            // inventory: intentional-ignore — a malformed hex token leaves the row neutral
            runCatching { Color(hex.toLong(16)) }.getOrNull()
        }
        else -> null
    }
}

data class RailSessionDisplay(
    val id: String,
    val title: String,
    val icon: String,
    val active: Boolean,
    val pinned: Boolean,
    val stale: Boolean,
    val avatarIsFallbackColor: Boolean,
)

fun RailUiModel.displayFor(row: ProjectRailRow.Session): RailSessionDisplay {
    val session = row.session
    val title = session.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled"
    val icon = railMeta[session.id]?.icon ?: heuristicEmoji(title)
    return RailSessionDisplay(
        id = session.id,
        title = title,
        icon = icon,
        active = row.active,
        pinned = session.pinned == true,
        stale = session.archived == true,
        avatarIsFallbackColor = icon.isEmpty(),
    )
}
