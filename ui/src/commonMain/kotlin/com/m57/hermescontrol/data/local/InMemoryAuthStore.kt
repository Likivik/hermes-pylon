package com.m57.hermescontrol.data.local

import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.model.PinnedModel
import com.m57.hermescontrol.data.remote.CleartextPolicy
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import com.m57.hermescontrol.theme.UiFont
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory auth store for the desktop and web targets.
 *
 * Nothing is persisted: a browser or desktop session starts empty and the values
 * live for the life of the process. This is enough for the shared UI to render and
 * navigate; durable storage is an Android concern until a multiplatform backend
 * (DataStore / SQLDelight) is added.
 */
class InMemoryAuthStore : AuthStore {
    private val _selectedGatewayIdFlow = MutableStateFlow(DEFAULT_PROFILE_ID)
    override val chatFontScaleStops: List<Float> = ChatPrefs.FONT_SCALE_STOPS

    override val selectedGatewayIdFlow: StateFlow<String> = _selectedGatewayIdFlow.asStateFlow()

    private var uiFont: UiFont = UiFont.ROBOTO
    private var profiles: List<GatewayInstance> = emptyList()
    private val tokens = mutableMapOf<String, String>()
    private val pinnedSessions = mutableMapOf<String, List<String>>()
    private var pinnedModels: List<PinnedModel> = emptyList()

    private var baseUrl: String = defaultServerBaseUrl
    private var sessionCookie: String? = null
    private var wsAuthParam: String = "ticket"
    private var autoReconnect: Boolean = true

    private var themePreference = ThemePreference.SYSTEM
    private var themePreset = ThemePreset.DEFAULT
    private var dynamicColors = false
    private var chatFontScale = 1.0f
    private var typingEffectEnabled = true
    private var typingEffectDelayMs = 24
    private var reasoningVisibility = ChatItemVisibility.COLLAPSED
    private var toolVisibility = ChatItemVisibility.COLLAPSED
    private var appLanguage = "en"

    override fun getSelectedProfileId(): String? = _selectedGatewayIdFlow.value

    override fun setSelectedProfileId(id: String?) {
        _selectedGatewayIdFlow.value = id ?: DEFAULT_PROFILE_ID
    }

    override fun getGatewayInstances(): List<GatewayInstance> = profiles

    override fun saveGatewayInstances(profiles: List<GatewayInstance>) {
        this.profiles = profiles
    }

    override fun saveGatewayInstancesAndToken(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    ) {
        this.profiles = profiles
        setProfileToken(profileId, token)
    }

    override fun saveGatewayInstancesAndSelect(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    ) {
        saveGatewayInstancesAndToken(profiles, profileId, token)
        setSelectedProfileId(profileId)
    }

    override fun ensureDefaultProfile() {
        if (profiles.isEmpty()) profiles = emptyList()
    }

    override fun ensureDefaultSelected() {
        if (_selectedGatewayIdFlow.value.isBlank()) _selectedGatewayIdFlow.value = DEFAULT_PROFILE_ID
    }

    override fun getToken(): String? = tokens[_selectedGatewayIdFlow.value]

    override fun setToken(token: String?) {
        val id = _selectedGatewayIdFlow.value
        if (token.isNullOrBlank()) tokens.remove(id) else tokens[id] = token
    }

    override fun getProfileToken(profileId: String): String? = tokens[profileId]

    override fun setProfileToken(
        profileId: String,
        token: String?,
    ) {
        if (token.isNullOrBlank()) tokens.remove(profileId) else tokens[profileId] = token
    }

    override fun getBaseUrl(): String = baseUrl

    override fun setBaseUrl(baseUrl: String) {
        this.baseUrl = baseUrl
    }

    override fun endpoint(): ServerEndpoint = ServerEndpoint.parse(baseUrl, CleartextPolicy.ALLOW_WITH_WARNING)

    override fun endpointForBuild(): ServerEndpoint = endpoint()

    override fun getSessionCookie(): String? = sessionCookie

    override fun setSessionCookie(cookie: String?) {
        sessionCookie = cookie
    }

    override fun getWsAuthParam(): String = wsAuthParam

    override fun setWsAuthParam(param: String) {
        wsAuthParam = param
    }

    override fun credentialBoundary(): AuthCredentialBoundary =
        AuthCredentialBoundary(
            profileId = getSelectedProfileId() ?: AuthDefaults.PROFILE_ID,
            profileBacked = true,
            endpoint = endpoint(),
            gated = isGatedMode(),
            token = getToken(),
        )

    override fun commitRefreshedToken(
        boundary: AuthCredentialBoundary,
        token: String?,
    ): Boolean {
        // Compare what a refresh must not overwrite: the profile that asked and the gateway it asked.
        val profileId = getSelectedProfileId() ?: AuthDefaults.PROFILE_ID
        if (boundary.profileId != profileId) return false
        if (boundary.endpoint.baseUrl.toString() != endpoint().baseUrl.toString()) return false
        setToken(token)
        return true
    }

    override fun isGatedMode(): Boolean = wsAuthParam == "ticket"

    override fun isAutoReconnect(): Boolean = autoReconnect

    override fun setAutoReconnect(enabled: Boolean) {
        autoReconnect = enabled
    }

    override fun getPinnedModels(): List<PinnedModel> = pinnedModels

    override fun savePinnedModels(pinned: List<PinnedModel>) {
        pinnedModels = pinned
    }

    override fun getPinnedSessionIds(profileId: String?): List<String> =
        pinnedSessions[profileId ?: _selectedGatewayIdFlow.value].orEmpty()

    override fun savePinnedSessionIds(
        pinnedSessionIds: List<String>,
        profileId: String?,
    ) {
        pinnedSessions[profileId ?: _selectedGatewayIdFlow.value] = pinnedSessionIds
    }

    override fun clearPinnedSessionIds(profileId: String) {
        pinnedSessions.remove(profileId)
    }

    override fun getThemePreference(): ThemePreference = themePreference

    override fun setThemePreference(theme: ThemePreference) {
        themePreference = theme
    }

    override fun getThemePreset(): ThemePreset = themePreset

    override fun setThemePreset(preset: ThemePreset) {
        themePreset = preset
    }

    override fun isUseDynamicColors(): Boolean = dynamicColors

    override fun setUseDynamicColors(value: Boolean) {
        dynamicColors = value
    }

    override fun getChatPrefs(): ChatPrefs =
        ChatPrefs(
            fontScale = chatFontScale,
            typingEffectEnabled = typingEffectEnabled,
            typingDelayMs = typingEffectDelayMs,
            reasoningVisibility = reasoningVisibility,
            toolVisibility = toolVisibility,
        ).normalized()

    override fun getUiFont(): UiFont = uiFont

    override fun setUiFont(font: UiFont) {
        uiFont = font
    }

    override fun updateChatPrefs(transform: (ChatPrefs) -> ChatPrefs) {
        val next = transform(getChatPrefs()).normalized()
        chatFontScale = next.fontScale
        typingEffectEnabled = next.typingEffectEnabled
        typingEffectDelayMs = next.typingDelayMs
        reasoningVisibility = next.reasoningVisibility
        toolVisibility = next.toolVisibility
    }

    override fun getChatFontScale(): Float = chatFontScale

    override fun setChatFontScale(scale: Float) {
        chatFontScale = normalizeChatFontScale(scale)
    }

    override fun normalizeChatFontScale(scale: Float): Float = ChatPrefs(fontScale = scale).normalized().fontScale

    override fun isTypingEffectEnabled(): Boolean = typingEffectEnabled

    override fun setTypingEffectEnabled(enabled: Boolean) {
        typingEffectEnabled = enabled
    }

    override fun getTypingEffectDelayMs(): Int = typingEffectDelayMs

    override fun setTypingEffectDelayMs(delayMs: Int) {
        typingEffectDelayMs = delayMs
    }

    override fun getAppLanguage(): String = appLanguage

    override fun setAppLanguage(code: String) {
        appLanguage = code
    }

    private companion object {
        const val DEFAULT_PROFILE_ID = "default"
    }
}
