package com.m57.hermescontrol.ui.chat.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.ChatFontScale
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.theme.ThemePreference
import com.m57.hermescontrol.theme.UiFont
import com.m57.hermescontrol.ui.chat.ChatBubble
import com.m57.hermescontrol.ui.chat.ChatMessage
import com.m57.hermescontrol.ui.chat.MessageRole
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension
import java.io.File

/**
 * Renders the chat bubbles and writes the frame to a PNG, so a geometry change can be looked at instead
 * of argued about. Not an assertion: the file is the artefact.
 *
 * Why here and not the dev server: the live app needs a login, and a screenshot that requires a
 * credential is a screenshot nobody can retake.
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class ChatGeometryScreenshotTest {
    fun render(
        name: String,
        fontScale: Float,
        font: UiFont = UiFont.ONEST,
    ) = runComposeUiTest {
        val user = ChatMessage(role = MessageRole.USER, content = "audit arrival ping 3–6")
        val assistant =
            ChatMessage(
                role = MessageRole.ASSISTANT,
                content =
                    "ok — the command failed, here is what I would try instead: rebuild the bundle, " +
                        "then re-check the wasm hash before you trust the page.",
            )

        setContent {
            HermesControlTheme(themePreference = ThemePreference.DARK, chatFontScale = fontScale, uiFont = font) {
                // The chat's own text scale is applied by the screen's wrapper, not by the theme.
                ChatFontScale {
                    Column(
                        modifier =
                            Modifier
                                .width(390.dp)
                                .height(360.dp)
                                .background(MaterialTheme.colorScheme.background)
                                .padding(vertical = 12.dp),
                    ) {
                        ChatBubble(message = assistant, isDarkTheme = true)
                        Spacer(Modifier.height(8.dp))
                        ChatBubble(message = user, isDarkTheme = true)
                    }
                }
            }
        }
        waitForIdle()

        val bitmap = onRoot().captureToImage().asAndroidBitmap()
        // A path that exists on a CI runner too: the build directory of the module under test.
        // A developer's home directory passed locally and failed on CI.
        val dir = File(System.getProperty("pylon.screenshot.dir") ?: "build/screenshots")
        val out = File(dir, "chat-font-$name.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun defaultScale() = render("default", 1.0f)

    @Test
    fun enlargedScale() = render("scale15", 1.5f)

    /** One frame per face at the size the chat actually uses, so the three can be compared side by side.
     *  A test per face, not a loop: the compose rule allows one setContent per test. */
    @Test
    fun onestFace() = render("onest", 1.0f, UiFont.ONEST)

    @Test
    fun interFace() = render("inter", 1.0f, UiFont.INTER)

    @Test
    fun robotoFace() = render("roboto", 1.0f, UiFont.ROBOTO)
}
