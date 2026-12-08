package com.m57.hermescontrol

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import com.github.takahirom.roborazzi.captureRoboImage
import com.m57.hermescontrol.data.model.MessagingPlatform
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.theme.ThemePreference
import com.m57.hermescontrol.theme.ThemePreset
import com.m57.hermescontrol.ui.channels.ChannelsScreen
import com.m57.hermescontrol.ui.channels.ChannelsUiState
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * Pixel captures of the Channels screen from state alone.
 *
 * Record: ./gradlew recordRoborazziDebug --tests "*ChannelsScreenRoboTest*"
 * Verify: ./gradlew verifyRoborazziDebug
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w460dp-h920dp-420dpi",
    application = android.app.Application::class,
)
@OptIn(ExperimentalTestApi::class)
class ChannelsScreenRoboTest {
    @BeforeEach
    fun setUp() {
        FakeAndroidKeyStore.setup
    }

    fun capture(
        name: String,
        state: ChannelsUiState,
    ) = runComposeUiTest {
        setContent {
            HermesControlTheme(
                themePreference = ThemePreference.DARK,
                useDynamicColors = false,
                themePreset = ThemePreset.DEFAULT,
            ) {
                ChannelsScreen(
                    state = state,
                    onRefresh = {},
                    onRetry = {},
                    onToggle = { _, _ -> },
                    onOpen = {},
                    onStartOnboarding = {},
                    onRestartGateway = {},
                    onDismissOnboarding = {},
                    onAddAllowedId = {},
                    onRemoveAllowedId = {},
                    onNewAllowedIdChange = {},
                    onApplyOnboarding = {},
                )
            }
        }
        onRoot().captureRoboImage("src/test/assets/roborazzi/$name.png")
    }

    @Test
    fun channels_populated() = capture("channels-populated", ChannelsUiState(platforms = FakePlatforms))

    @Test
    fun channels_restart_banner() =
        capture(
            "channels-restart-banner",
            ChannelsUiState(platforms = FakePlatforms, restartNeeded = true),
        )

    @Test
    fun channels_empty() = capture("channels-empty", ChannelsUiState())

    @Test
    fun channels_loading() = capture("channels-loading", ChannelsUiState(isLoading = true))
}

private val FakePlatforms =
    listOf(
        MessagingPlatform(
            id = "telegram",
            name = "Telegram",
            description = "Home channel and direct messages via the bot",
            enabled = true,
            configured = true,
            gatewayRunning = true,
            state = "connected",
        ),
        MessagingPlatform(
            id = "slack",
            name = "Slack",
            description = "Workspace channels via a bot token",
            enabled = false,
            configured = true,
            gatewayRunning = true,
            state = "disabled",
        ),
        MessagingPlatform(
            id = "whatsapp",
            name = "WhatsApp",
            description = "Group chats through the bridge",
            enabled = false,
            configured = false,
            gatewayRunning = true,
            state = "not_configured",
        ),
    )
