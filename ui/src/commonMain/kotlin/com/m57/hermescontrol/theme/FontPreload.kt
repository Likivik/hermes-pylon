package com.m57.hermescontrol.theme

import androidx.compose.ui.text.font.FontFamily
import kotlin.coroutines.cancellation.CancellationException

/**
 * Warms one family so the first frame that needs it does not paint a fallback face.
 *
 * A seam rather than a direct call: the entry cannot be tested itself, but everything it decides can be,
 * provided the effect it performs arrives as a parameter. The real implementation hands the family to the
 * platform resolver; a test hands it a recorder.
 */
fun interface FontWarmer {
    suspend fun warm(family: FontFamily)
}

/**
 * The family the theme paints with for a given preference.
 *
 * One `when` for the whole app: the theme and the entry both call this, so the family that is warmed is by
 * construction the family that will be drawn. The `when` is exhaustive over the enum, so a new preference
 * fails to compile until it is given a family — a guarantee a comment cannot make.
 */
fun themeFamilyFor(
    uiFont: UiFont,
    onest: FontFamily,
    inter: FontFamily,
    roboto: FontFamily,
): FontFamily =
    when (uiFont) {
        UiFont.ONEST -> onest
        UiFont.INTER -> inter
        UiFont.ROBOTO -> roboto
    }

/**
 * The families first paint needs, in the order they matter, without duplicates.
 *
 * The icon subset is last because a missing glyph costs one icon, while a missing text family costs every
 * word on screen. Duplicates are dropped because a user can pick a family that is also the machine font,
 * and warming it twice spends a second fetch on the same bytes.
 */
fun familiesToWarm(
    themeFamily: FontFamily,
    machineFamily: FontFamily,
    iconFamily: FontFamily,
): List<FontFamily> = listOf(themeFamily, machineFamily, iconFamily).distinct()

/**
 * Warm every item, then signal that the shell may be shown.
 *
 * Best-effort by design: an item that fails costs a fallback face for one frame, while an exception escaping
 * into the calling scope would cancel the readiness signal and leave the shell waiting forever. So failures
 * are swallowed per item and the signal always fires last.
 *
 * The ordering rule lives here, without a coroutine in sight, so it can be tested on every target — including
 * the browser one, where blocking test helpers do not exist.
 */
inline fun <T> warmInOrder(
    items: List<T>,
    warm: (T) -> Unit,
    signal: () -> Unit,
) {
    items.forEach { item ->
        try {
            warm(item)
        } catch (cancelled: CancellationException) {
            // A cancelled scope is not a failed font: rethrow so the caller stops instead of warming on.
            throw cancelled
        } catch (failed: Exception) {
            // inventory: intentional-ignore — one font that will not load costs a fallback face for one
            // frame, and the signal below must still fire. Reporting happens where the caller logs it.
        }
    }
    signal()
}

/** The entry's form of [warmInOrder]: the warming itself is suspending there. */
suspend fun warmBeforeReady(
    families: List<FontFamily>,
    warmer: FontWarmer,
    signal: () -> Unit,
) = warmInOrder(families, warm = { family -> warmer.warm(family) }, signal = signal)
