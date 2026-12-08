package com.m57.hermescontrol

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import com.github.takahirom.roborazzi.captureRoboImage
import com.m57.hermescontrol.data.model.MessagingPlatform
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.theme.ThemePreference
import com.m57.hermescontrol.theme.ThemePreset
import com.m57.hermescontrol.ui.channels.ChannelDetailScreen
import com.m57.hermescontrol.ui.channels.ChannelsUiState
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

/**
 * Pixel captures of one channel's page, from state alone.
 *
 * Record: ./gradlew recordRoborazziDebug --tests "*ChannelDetailScreenRoboTest*"
 */
@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w460dp-h920dp-420dpi",
    application = android.app.Application::class,
)
@OptIn(ExperimentalTestApi::class)
class ChannelDetailScreenRoboTest {
    @BeforeEach
    fun setUp() {
        FakeAndroidKeyStore.setup
    }

    fun capture(
        name: String,
        state: ChannelsUiState,
        platformId: String,
    ) = runComposeUiTest {
        setContent {
            HermesControlTheme(
                themePreference = ThemePreference.DARK,
                useDynamicColors = false,
                themePreset = ThemePreset.DEFAULT,
            ) {
                ChannelDetailScreen(
                    state = state,
                    platformId = platformId,
                    onBack = {},
                    onTest = {},
                    onSave = {},
                    onRemove = {},
                    onStartOnboarding = {},
                )
            }
        }
        onRoot().captureRoboImage("src/test/assets/roborazzi/$name.png")
    }

    @Test
    fun channel_detail_connected() =
        capture("channel-detail-connected", ChannelsUiState(platforms = listOf(ConnectedTelegram)), "telegram")

    @Test
    fun channel_detail_setup() =
        capture("channel-detail-setup", ChannelsUiState(platforms = listOf(UnconfiguredTelegram)), "telegram")
}

private val ConnectedTelegram =
    MessagingPlatform(
        id = "telegram",
        name = "Telegram",
        description = "Home channel and direct messages via the bot",
        enabled = true,
        configured = true,
        gatewayRunning = true,
        state = "connected",
    )

private val UnconfiguredTelegram =
    MessagingPlatform(
        id = "telegram",
        name = "Telegram",
        description = "Home channel and direct messages via the bot",
        enabled = false,
        configured = false,
        gatewayRunning = true,
        state = "not_configured",
    )
