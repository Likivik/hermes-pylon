package com.m57.hermescontrol.data.local

import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.model.PinnedModel
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import com.m57.hermescontrol.theme.UiFont
import kotlinx.coroutines.flow.StateFlow

/**
 * The auth + preference surface the shared UI depends on.
 *
 * Android backs this with `AuthManager` (encrypted storage, server store, cookie
 * jar); desktop and web use an in-memory implementation. Keeping the port narrow
 * means screens and ViewModels never touch a platform storage API directly — that
 * is what lets them live in commonMain.
 */
object AuthDefaults {
    const val PROFILE_ID: String = "default"
    const val PROFILE_NAME: String = "Default"
}

interface AuthStore {
    /** Selectable chat font scales, ascending. */
    val chatFontScaleStops: List<Float>

    val selectedGatewayIdFlow: StateFlow<String>

    fun getSelectedProfileId(): String?

    fun setSelectedProfileId(id: String?)

    // ── Connection profiles ─────────────────────────────────────────────
    fun getGatewayInstances(): List<GatewayInstance>

    fun saveGatewayInstances(profiles: List<GatewayInstance>)

    fun saveGatewayInstancesAndToken(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    )

    fun saveGatewayInstancesAndSelect(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    )

    fun ensureDefaultProfile()

    fun ensureDefaultSelected()

    // ── Tokens / endpoint ───────────────────────────────────────────────
    fun getToken(): String?

    fun setToken(token: String?)

    fun getProfileToken(profileId: String): String?

    fun setProfileToken(
        profileId: String,
        token: String?,
    )

    fun getBaseUrl(): String

    fun setBaseUrl(baseUrl: String)

    fun endpoint(): ServerEndpoint

    fun getSessionCookie(): String?

    fun setSessionCookie(cookie: String?)

    // ── WebSocket auth ──────────────────────────────────────────────────
    fun getWsAuthParam(): String

    fun setWsAuthParam(param: String)

    fun isGatedMode(): Boolean

    fun isAutoReconnect(): Boolean

    fun setAutoReconnect(enabled: Boolean)

    // ── Pinned items ────────────────────────────────────────────────────
    fun getPinnedModels(): List<PinnedModel>

    fun savePinnedModels(pinned: List<PinnedModel>)

    fun getPinnedSessionIds(profileId: String? = getSelectedProfileId()): List<String>

    fun savePinnedSessionIds(
        pinnedSessionIds: List<String>,
        profileId: String? = getSelectedProfileId(),
    )

    fun clearPinnedSessionIds(profileId: String)

    // ── Appearance ──────────────────────────────────────────────────────
    fun getThemePreference(): ThemePreference

    fun setThemePreference(theme: ThemePreference)

    fun getThemePreset(): ThemePreset

    fun setThemePreset(preset: ThemePreset)

    fun isUseDynamicColors(): Boolean

    fun setUseDynamicColors(value: Boolean)

    /** Every chat setting as one value. The single seam the settings screen reads. */
    fun getChatPrefs(): ChatPrefs

    /** The single writer. A new setting needs no new accessor. */
    fun updateChatPrefs(transform: (ChatPrefs) -> ChatPrefs)

    // The app-wide typeface. Not a chat setting: it is the whole interface's face, so it does not
    // travel through the chat prefs above.
    fun getUiFont(): UiFont

    fun setUiFont(font: UiFont)

    fun getChatFontScale(): Float

    fun setChatFontScale(scale: Float)

    fun normalizeChatFontScale(scale: Float): Float

    fun isTypingEffectEnabled(): Boolean

    fun setTypingEffectEnabled(enabled: Boolean)

    fun getTypingEffectDelayMs(): Int

    fun setTypingEffectDelayMs(delayMs: Int)

    // ── Language ────────────────────────────────────────────────────────
    fun getAppLanguage(): String

    fun setAppLanguage(code: String)
}

/** The active store for this target. */
expect val authStore: AuthStore
