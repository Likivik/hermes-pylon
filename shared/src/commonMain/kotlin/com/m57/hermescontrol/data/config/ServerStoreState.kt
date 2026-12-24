// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.data.config

import com.m57.hermescontrol.data.model.PinnedModel
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import kotlinx.serialization.Serializable

@Serializable
data class ServerStoreState(
    /** Legacy host and port retained for one-time migration. */
    val host: String = "127.0.0.1",
    val port: Int = 9119,
    val baseUrl: String? = null,
    val autoReconnect: Boolean = true,
    @Serializable(with = ThemePreferenceSerializer::class)
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val useDynamicColors: Boolean = false,
    @Serializable(with = ThemePresetSerializer::class)
    val themePreset: ThemePreset = ThemePreset.DEFAULT,
    val connectionProfiles: List<GatewayInstance> = emptyList(),
    val selectedGatewayId: String? = null,
    val pinnedModels: List<PinnedModel> = emptyList(),
    val wsAuthParam: String = "token",
    val typingEffectEnabled: Boolean = true,
    val typingEffectDelayMs: Int = 30,
    val chatFontScale: Float = 1.0f,
    // Defaults are the migration: ServerStore decodes with ignoreUnknownKeys and
    // ServerStoreMigration uses copy(), so an old blob simply reads these.
    @Serializable(with = ChatItemVisibilitySerializer::class)
    val reasoningVisibility: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    @Serializable(with = ChatItemVisibilitySerializer::class)
    val toolVisibility: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    @Serializable(with = ComposerSendModeSerializer::class)
    val composerSendMode: ComposerSendMode = ComposerSendMode.ENTER_SENDS,
    // App display language. "system" = follow device locale; otherwise a BCP-47
    // language code such as "en" or "ko". Applied via ContextWrapper in MainActivity.
    val appLanguage: String = "system",
    // The typeface, by enum name. Stored as a string for the same reason as appLanguage: this file
    // lives in `shared` and the enum lives with the typography it selects. An unknown value falls
    // back to Onest on read.
    val uiFont: String = "ONEST",
)
