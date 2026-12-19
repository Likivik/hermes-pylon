package com.m57.hermescontrol.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.inter_variable
import com.m57.hermescontrol.generated.resources.jetbrains_mono
import com.m57.hermescontrol.generated.resources.onest_variable
import com.m57.hermescontrol.generated.resources.roboto_bold
import com.m57.hermescontrol.generated.resources.roboto_medium
import com.m57.hermescontrol.generated.resources.roboto_regular
import org.jetbrains.compose.resources.Font

/**
 * The app's UI font: Onest, variable (wght 100–900), subset to Latin + Cyrillic
 * plus the punctuation/symbols the UI uses (~123 KB raw, ~72 KB gz).
 *
 * Why a bundled font instead of `FontFamily.Default`:
 *   - on web, `Default` resolves through Compose's automatic fallback, which
 *     downloads a ~206 KB font from fonts.gstatic.com on first text layout —
 *     a third-party round trip between the loading overlay leaving and the
 *     first word painting. A bundled family renders from local bytes.
 *   - today every platform shows a different font (Roboto on Android, system
 *     default on desktop, Noto Sans from Google on web); one family makes them
 *     the same.
 *
 * Chosen 2026-11-05 over Inter/Geist/Manrope: Cyrillic is first-class (the
 * foundry is Moldovan), geometry is modern without being a clone. Arabic, CJK
 * and other scripts keep the automatic per-script fallback — bundling those is
 * megabytes per language for locales most users never open.
 *
 * Weights used by [Typography] are exposed through one variable file; Compose
 * maps `FontWeight` to the `wght` axis.
 */
@Composable
fun onestFamily(): FontFamily {
    return FontFamily(
        Font(
            Res.font.onest_variable,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.Setting("wght", 400f)),
        ),
        Font(
            Res.font.onest_variable,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.Setting("wght", 500f)),
        ),
        Font(
            Res.font.onest_variable,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.Setting("wght", 600f)),
        ),
        Font(
            Res.font.onest_variable,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.Setting("wght", 700f)),
        ),
    )
}

/**
 * The app's machine font: JetBrains Mono, subset to Latin + Cyrillic + the symbols code and logs
 * actually carry (~58 KB, no ligatures — the `liga`/`calt` tables are stripped, so `!=` and `=>`
 * can never render as one glyph in a transcript of what an agent ran).
 *
 * Why bundled: the platform mono is Droid Sans Mono on Android and the browser default on web, so
 * the same code block has a different width, a different wrap point and a different x-height
 * depending on where you read it. One family, one line break.
 *
 * Licence: SIL Open Font License 1.1 — `third_party/fonts/jetbrains-mono/OFL.txt`.
 */
@Composable
fun interFamily(): FontFamily =
    FontFamily(
        Font(Res.font.inter_variable, weight = FontWeight.Normal),
        Font(Res.font.inter_variable, weight = FontWeight.Medium),
        Font(Res.font.inter_variable, weight = FontWeight.SemiBold),
        Font(Res.font.inter_variable, weight = FontWeight.Bold),
    )

/**
 * Roboto ships as static weights in the upstream repository we subset from: Regular(400), Medium(500),
 * Bold(700). There is no 600 file, so a SemiBold request resolves to the nearest declared weight — the
 * reason that weight is declared as Bold here rather than left to synthesis.
 */
@Composable
fun robotoFamily(): FontFamily =
    FontFamily(
        Font(Res.font.roboto_regular, weight = FontWeight.Normal),
        Font(Res.font.roboto_medium, weight = FontWeight.Medium),
        Font(Res.font.roboto_bold, weight = FontWeight.Bold),
    )

@Composable
fun jetBrainsMonoFamily(): FontFamily {
    return FontFamily(Font(Res.font.jetbrains_mono))
}

/**
 * Tabular figures: every digit takes the same advance, so `1` is as wide as `8`.
 *
 * Applied to the whole scale rather than to the screens that show numbers today. A counter that
 * ticks from 99 to 100 must not shove the row beside it, and a per-site rule only fixes the counters
 * someone remembered. Onest ships the feature; this only selects it.
 */
private fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/**
 * The Material 3 type scale, on Onest.
 *
 * Every size, line height and tracking below is the value from the Material 3 spec — not a local
 * preference. `M3TypeScaleTest` copies the spec independently and fails if the two disagree, so
 * "aligned to M3" stays a fact rather than an intention.
 *
 * Two earlier deviations are gone on purpose: `bodySmall` was 13 sp and `labelSmall` 12 sp, both
 * with comments arguing that one step above spec read better on a phone. That trade was reversed by
 * decision, not by accident: one scale, spec values, and `PylonType` for everything M3 does not
 * define. Weights stay as they were — the spec fixes sizes and spacing, not the weight each role
 * uses.
 */
@Composable
fun pylonTypography(family: FontFamily = onestFamily()): Typography =
    Typography(
        // Display — hero numbers, big stats
        displayLarge =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Bold,
                fontSize = 57.sp,
                lineHeight = 64.sp,
                letterSpacing = (-0.25).sp,
            ).tabular(),
        displayMedium =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Bold,
                fontSize = 45.sp,
                lineHeight = 52.sp,
                letterSpacing = 0.sp,
            ).tabular(),
        displaySmall =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.SemiBold,
                fontSize = 36.sp,
                lineHeight = 44.sp,
                letterSpacing = 0.sp,
            ).tabular(),
        // Headline — empty-state titles, screen intros
        headlineLarge =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.SemiBold,
                fontSize = 32.sp,
                lineHeight = 40.sp,
                letterSpacing = 0.sp,
            ).tabular(),
        headlineMedium =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                letterSpacing = 0.sp,
            ).tabular(),
        headlineSmall =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                letterSpacing = 0.sp,
            ).tabular(),
        // Title — TopAppBar, card headings
        titleLarge =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = 0.sp,
            ).tabular(),
        titleMedium =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.15.sp,
            ).tabular(),
        titleSmall =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ).tabular(),
        // Body — primary reading
        bodyLarge =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.5.sp,
            ).tabular(),
        bodyMedium =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.25.sp,
            ).tabular(),
        bodySmall =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.4.sp,
            ).tabular(),
        // Label — buttons, chips, captions
        labelLarge =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ).tabular(),
        labelMedium =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.5.sp,
            ).tabular(),
        labelSmall =
            TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.5.sp,
            ).tabular(),
    )

/**
 * Type roles Material 3 does not define, plus one span for text parsed outside composition.
 *
 * An immutable value object built once per typography and provided through [LocalPylonType]:
 * reading a role is ordinary property access, usable in `remember` keys and inside builders, and
 * it cannot go stale because it is rebuilt only when the theme's typography changes.
 */
@Immutable
class PylonType internal constructor(
    private val base: Typography,
    /** The machine font. Defaults to the platform mono for plain construction in tests. */
    val mono: FontFamily = FontFamily.Monospace,
) {
    /** Machine text at reading size: inline code, message-card code, logs. */
    val code: TextStyle =
        base.bodySmall.copy(
            fontFamily = mono,
            fontSize = 12.sp,
        )

    /** Machine text at the tightest size: diff lines, tool arguments, live transcripts. */
    val codeDense: TextStyle =
        base.bodySmall.copy(
            fontFamily = mono,
            fontSize = 11.sp,
        )

    /**
     * Inline code as a span, for `MarkdownText`'s parser: same family and size as [code], so a
     * `` `term` `` inside a paragraph matches the fenced block below it.
     */
    val inlineCode: SpanStyle =
        SpanStyle(
            fontFamily = mono,
            fontSize = 12.sp,
        )

    /** Clock and metadata inside a message bubble: smaller than labelSmall. */
    val bubbleMeta: TextStyle =
        base.labelSmall.copy(
            fontSize = 10.sp,
            lineHeight = 12.sp,
            letterSpacing = 0.2.sp,
        )

    /** Base size for the LaTeX renderer, which sizes its own nodes from it. */
    val math: TextStyle = base.bodyLarge.copy(fontSize = 18.sp)

    /** An emoji glyph inside a text row. */
    val emojiSmall: TextStyle = base.bodyMedium.copy(fontSize = 14.sp)

    /** An emoji used as a leading icon in a menu or list row. */
    val emojiMedium: TextStyle = base.bodyMedium.copy(fontSize = 18.sp)

    /** A reaction emoji floating over a message. */
    val emojiLarge: TextStyle = base.bodyMedium.copy(fontSize = 24.sp)

    /**
     * Markdown headings inside a chat message.
     *
     * Chosen for a 14–16 sp chat body in a phone-width bubble: 22, 20, 18, 16, 15, 14 sp, i.e.
     * +6, +4, +2, 0, −1, −2 against the body. Material 3 has no document-heading ladder — its
     * `display*` steps are screen chrome, not text inside a bubble. Line height is inherited.
     */
    fun chatHeading(level: Int): TextStyle =
        base.bodyMedium.copy(
            fontSize = HEADING_SIZES[(level - 1).coerceIn(0, HEADING_SIZES.lastIndex)].sp,
            fontWeight = FontWeight.Bold,
        )

    private companion object {
        val HEADING_SIZES = listOf(22, 20, 18, 16, 15, 14)
    }
}

/**
 * Spans that must exist outside composition.
 *
 * `MarkdownText.parseInlineSource` is a plain recursive function with several call sites, so it
 * cannot read [LocalPylonType]. Inline code takes this constant instead; colour and background are
 * applied at the call site with `.copy(...)`.
 */
object PylonSpans {
    /**
     * Markdown strong text. Bold here is a semantic, not emphasis on a role: a reader must see that
     * the author asked for **this**, and the role ladder's SemiBold is the same weight the titles
     * already use. Kept out of call sites so the guard's "no Bold outside theme/" rule holds.
     */
    val strong: SpanStyle = SpanStyle(fontWeight = FontWeight.Bold)

    val inlineCode: SpanStyle =
        SpanStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
        )
}

/**
 * The type roles for the current theme.
 *
 * Provided by `HermesControlTheme`, so anything rendered through the theme — a screen, a preview,
 * a screenshot test — has them. Reading one outside the theme is a bug, and the error names the fix
 * rather than silently falling back to Material defaults.
 */
val LocalPylonType =
    staticCompositionLocalOf<PylonType> {
        error("LocalPylonType was read outside HermesControlTheme — wrap the screen in the theme.")
    }

/** Build the roles from the current theme; rebuilt only when the typography changes. */
@Composable
fun rememberPylonType(): PylonType {
    val base = MaterialTheme.typography
    val mono = jetBrainsMonoFamily()
    return remember(base, mono) { PylonType(base, mono) }
}
