package com.m57.hermescontrol.ui.settings

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.settings_chat_font_scale_value
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test

/**
 * The size label must read `85%`, once.
 *
 * The resource used to be `%1$d%%`: Android's `String.format` collapses `%%` to `%`, Compose
 * Multiplatform's formatter does not, so the browser printed `85%%` while Android printed `85%`
 * from the same key. The string now takes a preformatted value, which no formatter can misread.
 *
 * This is a JVM test, not a common one, because Compose resources are not loaded in the wasm test
 * bundle: on `wasmJsBrowserTest` the same `stringResource` call renders a blank string, so the
 * assertion fails there for a reason that has nothing to do with percent signs. The JVM leg runs
 * the same Compose formatter that produced `85%%` in the browser, so the regression is still caught.
 */
@OptIn(ExperimentalTestApi::class)
class ChatScaleLabelTest {
    @Test
    fun the_size_label_prints_one_percent_sign() =
        runComposeUiTest {
            setContent {
                Text(stringResource(Res.string.settings_chat_font_scale_value, "85%"))
            }
            onAllNodesWithText("85%").assertCountEquals(1)
            onAllNodesWithText("85%%").assertCountEquals(0)
        }
}
