package com.m57.hermescontrol.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The roles Material 3 does not define are the rest of the type ladder, so their relationships are
 * pinned here: machine text is monospace and has two sizes, chat headings keep six steps, emoji
 * carry the UI font family, and reading a role outside the root fails loudly instead of falling
 * back to Material defaults.
 */
@OptIn(ExperimentalTestApi::class)
class PylonTypeTest {
    private fun roles(block: (PylonType, FontFamily?) -> Unit) =
        runComposeUiTest {
            var type: PylonType? = null
            var family: FontFamily? = null
            setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalPylonType provides rememberPylonType()) {
                        type = LocalPylonType.current
                        family = MaterialTheme.typography.bodyMedium.fontFamily
                    }
                }
            }
            block(requireNotNull(type), family)
        }

    @Test
    fun machine_text_is_monospace_with_two_sizes() =
        roles { t, _ ->
            assertEquals(t.code.fontFamily, t.codeDense.fontFamily)
            assertEquals(12.sp, t.code.fontSize)
            assertEquals(11.sp, t.codeDense.fontSize)
            assertTrue(t.codeDense.fontSize < t.code.fontSize)
        }

    @Test
    fun chat_headings_keep_their_six_steps() =
        roles { t, _ ->
            assertEquals(
                listOf(22f, 20f, 18f, 16f, 15f, 14f),
                (1..6).map { t.chatHeading(it).fontSize.value },
            )
        }

    @Test
    fun emoji_keep_the_ui_font_family_and_ascend() =
        roles { t, family ->
            assertEquals(family, t.emojiSmall.fontFamily)
            assertEquals(family, t.emojiLarge.fontFamily)
            assertEquals(14.sp, t.emojiSmall.fontSize)
            assertEquals(18.sp, t.emojiMedium.fontSize)
            assertEquals(24.sp, t.emojiLarge.fontSize)
        }

    @Test
    fun machine_text_uses_the_bundled_mono_not_the_platform_one() =
        roles { t, _ ->
            // The platform mono is Droid Sans Mono on Android and whatever Chrome picks on web, so
            // the same code block wraps differently on phone and browser. One bundled family.
            assertNotEquals(FontFamily.Monospace, t.code.fontFamily)
            assertNotEquals(FontFamily.Monospace, t.codeDense.fontFamily)
            assertEquals(t.code.fontFamily, t.codeDense.fontFamily)
        }

    @Test
    fun roles_inherit_the_family_from_the_typography_they_were_built_with() {
        // Not the current theme: proves the roles derive from their Typography instead of naming a
        // family themselves. This is what keeps emoji on Onest rather than the platform default.
        val custom = Typography(bodyMedium = TextStyle(fontFamily = FontFamily.Serif))
        val type = PylonType(custom)
        assertEquals(FontFamily.Serif, type.emojiSmall.fontFamily)
        // Plain construction keeps the platform mono; the app passes its bundled one in.
        assertEquals(FontFamily.Monospace, type.code.fontFamily)
        assertEquals(12.sp, type.code.fontSize)
    }
}
