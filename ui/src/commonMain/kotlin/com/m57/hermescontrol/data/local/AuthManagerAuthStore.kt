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
 * The one binding between [AuthStore] and [AuthManager].
 *
 * Android, desktop and web each carried their own copy of these 44 delegations —
 * byte-identical, because the target differences live in the platform
 * [com.m57.hermescontrol.data.local.AuthPlatform] behind [AuthManager], not in this
 * shape. One copy here means a new [AuthStore] member is implemented once.
 */
internal object AuthManagerAuthStore : AuthStore {
    override val chatFontScaleStops: List<Float> get() = AuthManager.chatFontScaleStops

    override val selectedGatewayIdFlow: StateFlow<String> get() = AuthManager.selectedGatewayIdFlow

    override fun getUiFont(): UiFont = AuthManager.getUiFont()

    override fun setUiFont(font: UiFont) = AuthManager.setUiFont(font)

    override fun getChatPrefs(): ChatPrefs = AuthManager.getChatPrefs()

    override fun updateChatPrefs(transform: (ChatPrefs) -> ChatPrefs) = AuthManager.updateChatPrefs(transform)

    override fun getSelectedProfileId(): String? = AuthManager.getSelectedProfileId()

    override fun setSelectedProfileId(id: String?) = AuthManager.setSelectedProfileId(id)

    override fun getGatewayInstances(): List<GatewayInstance> = AuthManager.getGatewayInstances()

    override fun saveGatewayInstances(profiles: List<GatewayInstance>) = AuthManager.saveGatewayInstances(profiles)

    override fun saveGatewayInstancesAndToken(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    ) = AuthManager.saveGatewayInstancesAndToken(profiles, profileId, token)

    override fun saveGatewayInstancesAndSelect(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    ) = AuthManager.saveGatewayInstancesAndSelect(profiles, profileId, token)

    override fun ensureDefaultProfile() = AuthManager.ensureDefaultProfile()

    override fun ensureDefaultSelected() = AuthManager.ensureDefaultSelected()

    override fun getToken(): String? = AuthManager.getToken()

    override fun setToken(token: String?) = AuthManager.setToken(token)

    override fun getProfileToken(profileId: String): String? = AuthManager.getProfileToken(profileId)

    override fun setProfileToken(
        profileId: String,
        token: String?,
    ) = AuthManager.setProfileToken(profileId, token)

    override fun getBaseUrl(): String = AuthManager.getBaseUrl()

    override fun setBaseUrl(baseUrl: String) = AuthManager.setBaseUrl(baseUrl)

    override fun endpoint(): ServerEndpoint = AuthManager.endpoint()

    override fun endpointForBuild(): ServerEndpoint = AuthManager.endpointForBuild()

    override fun getSessionCookie(): String? = AuthManager.getSessionCookie()

    override fun setSessionCookie(cookie: String?) = AuthManager.setSessionCookie(cookie)

    override fun getWsAuthParam(): String = AuthManager.getWsAuthParam()

    override fun setWsAuthParam(param: String) = AuthManager.setWsAuthParam(param)

    override fun isGatedMode(): Boolean = AuthManager.isGatedMode()

    override fun credentialBoundary(): AuthCredentialBoundary =
        AuthManager.credentialBoundary().let {
            AuthCredentialBoundary(it.profileId, it.profileBacked, it.endpoint, it.gated, it.token)
        }

    override fun commitRefreshedToken(
        boundary: AuthCredentialBoundary,
        token: String?,
    ): Boolean =
        AuthManager.commitRefreshedToken(
            AuthManager.CredentialBoundary(
                boundary.profileId,
                boundary.profileBacked,
                boundary.endpoint,
                boundary.gated,
                boundary.token,
            ),
            token,
        )

    override fun isAutoReconnect(): Boolean = AuthManager.isAutoReconnect()

    override fun setAutoReconnect(enabled: Boolean) = AuthManager.setAutoReconnect(enabled)

    override fun getPinnedModels(): List<PinnedModel> = AuthManager.getPinnedModels()

    override fun savePinnedModels(pinned: List<PinnedModel>) = AuthManager.savePinnedModels(pinned)

    override fun getPinnedSessionIds(profileId: String?): List<String> = AuthManager.getPinnedSessionIds(profileId)

    override fun savePinnedSessionIds(
        pinnedSessionIds: List<String>,
        profileId: String?,
    ) = AuthManager.savePinnedSessionIds(pinnedSessionIds, profileId)

    override fun clearPinnedSessionIds(profileId: String) = AuthManager.clearPinnedSessionIds(profileId)

    override fun getThemePreference(): ThemePreference = AuthManager.getThemePreference()

    override fun setThemePreference(theme: ThemePreference) = AuthManager.setThemePreference(theme)

    override fun getThemePreset(): ThemePreset = AuthManager.getThemePreset()

    override fun setThemePreset(preset: ThemePreset) = AuthManager.setThemePreset(preset)

    override fun isUseDynamicColors(): Boolean = AuthManager.isUseDynamicColors()

    override fun setUseDynamicColors(value: Boolean) = AuthManager.setUseDynamicColors(value)

    override fun getChatFontScale(): Float = AuthManager.getChatFontScale()

    override fun setChatFontScale(scale: Float) = AuthManager.setChatFontScale(scale)

    override fun normalizeChatFontScale(scale: Float): Float = AuthManager.normalizeChatFontScale(scale)

    override fun isTypingEffectEnabled(): Boolean = AuthManager.isTypingEffectEnabled()

    override fun setTypingEffectEnabled(enabled: Boolean) = AuthManager.setTypingEffectEnabled(enabled)

    override fun getTypingEffectDelayMs(): Int = AuthManager.getTypingEffectDelayMs()

    override fun setTypingEffectDelayMs(delayMs: Int) = AuthManager.setTypingEffectDelayMs(delayMs)

    override fun getAppLanguage(): String = AuthManager.getAppLanguage()

    override fun setAppLanguage(code: String) = AuthManager.setAppLanguage(code)
}
