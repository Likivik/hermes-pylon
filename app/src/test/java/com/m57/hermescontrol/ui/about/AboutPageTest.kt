package com.m57.hermescontrol.ui.about

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class AboutPageTest {
    @Test
    fun buildInfoAndDiagnosticsShareOnePage() =
        runComposeUiTest {
            setContent { HermesControlTheme { AboutPage(onOpenDrawer = {}) } }

            // Build info first, diagnostics inline underneath it — one page, not two destinations.
            onNodeWithTag("about_build_info").assertExists()
            onNodeWithTag("about_diagnostics").assertExists()
            onNodeWithTag("menu_button", useUnmergedTree = true).assertExists()
        }
}
