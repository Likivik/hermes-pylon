package com.m57.hermescontrol.theme

import androidx.compose.runtime.Immutable

/**
 * The typefaces this app ships. An enum rather than a name string: a stored value that does not parse
 * must degrade to the default face, never to a blank interface.
 *
 * [ONEST] is the default because every size, line height and chat padding in this project was tuned on it.
 */
@Immutable
enum class UiFont(
    val label: String,
) {
    ONEST("Onest"),
    INTER("Inter"),
    ROBOTO("Roboto"),
    ;

    companion object {
        fun fromNameOrOnest(name: String?): UiFont = entries.firstOrNull { it.name == name } ?: ONEST
    }
}
