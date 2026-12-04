package com.m57.hermescontrol.ui.settings

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.settings_chat_font_scale_value
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test

/**
 * The size label must read `85%`, once.
 *
 * The resource used to be `%1$d%%`: Android's `String.format` collapses `%%` to `%`, Compose
 * Multiplatform's formatter does not, so the browser printed `85%%` while Android printed
 * `85%` from the same key. The string now takes a preformatted value, which no formatter can
 * misread.
 */
@OptIn(ExperimentalTestApi::class)
class ChatScaleLabelTest {
    @Test
    fun the_size_label_prints_one_percent_sign() =
        runComposeUiTest {
            setContent {
                Text(stringResource(Res.string.settings_chat_font_scale_value, "85%"))
            }
            onNodeWithText("85%").assertExists()
            onAllNodesWithText("85%%").assertCountEquals(0)
        }
}
