// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.data.local

import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.config.ServerStore
import com.m57.hermescontrol.data.config.ServerStoreState
import com.m57.hermescontrol.data.config.resolveBaseUrl
import com.m57.hermescontrol.data.config.resolvedBaseUrl
import com.m57.hermescontrol.data.config.resolvedHost
import com.m57.hermescontrol.data.config.resolvedPort
import com.m57.hermescontrol.data.config.toChatPrefs
import com.m57.hermescontrol.data.config.withChatPrefs
import com.m57.hermescontrol.data.model.PinnedModel
import com.m57.hermescontrol.data.remote.CleartextPolicy
import com.m57.hermescontrol.data.remote.CookiePlatform
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.data.remote.parseForBuild
import com.m57.hermescontrol.data.security.SecretStore
import com.m57.hermescontrol.data.security.SecureBlobException
import com.m57.hermescontrol.data.security.authSecretKey
import com.m57.hermescontrol.data.security.holdsMonitor
import com.m57.hermescontrol.data.security.secureRandomBytes
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import com.m57.hermescontrol.data.theme.ThemeState
import com.m57.hermescontrol.data.theme.combineThemeState
import com.m57.hermescontrol.data.ws.WsAuthConfig
import com.m57.hermescontrol.theme.UiFont
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.ioDispatcher
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64

private const val TAG = "AuthManager"

/**
 * Singleton that manages encrypted storage of the Hermes dashboard token
 * and connection settings.
 *
 * Must call [init] with a Context before any other method.
 */
object AuthManager : WsAuthConfig {
    val chatFontScaleStops: List<Float> = ChatPrefs.FONT_SCALE_STOPS
    const val DEFAULT_PROFILE_ID = "default"
    const val DEFAULT_PROFILE_NAME = "Default"
    private const val KEY_SELECTED_PROFILE_ID = "selected_profile_id"
    private const val KEY_SESSION_COOKIE = "session_cookie"
    private const val KEY_LEGACY_TOKEN = "auth_token"
    private const val KEY_LEGACY_DEFAULT_MIGRATED = "legacy_default_migrated"
    private const val DATABASE_PASSWORD_BYTES = 32
    private val monitor = SynchronizedObject()

    private val databasePasswordLock = SynchronizedObject()

    @Volatile
    private var secureStorage: SecretStore? = null
    private var cookiePlatform: CookiePlatform? = null

    /**
     * Test/DI substitution point for the encrypted secret store.
     *
     * Nullable rather than defaulted because the production default needs an
     * Android `Context`; each platform supplies its own when this is null.
     */
    @Volatile
    var secretStoreFactory: (() -> SecretStore)? = null

    /**
     * The encrypted store in use, or null before [init].
     *
     * Exposed for features that persist their own credential (the native sign-in token) and must
     * use the same Keystore-backed store rather than inventing a second one.
     */
    fun secretStoreOrNull(): SecretStore? = secretStoreFactory?.invoke() ?: secureStorage

    /**
     * Renews the native token in place, so the next attempt reads a fresh one.
     *
     * Returns false when there is nothing renewable stored: a password or cookie session has no
     * refresh token, and the caller should fall back to its normal expiry handling.
     */
    private suspend fun renewNativeToken(storage: SecretStore): Boolean {
        val endpoint =
            runCatching { endpointForBuild() }
                .onFailure {
                    HermesLog.w(
                        TAG,
                        "no endpoint for this build; the token cannot be renewed (${it::class.simpleName})",
                    )
                }
                .getOrNull() ?: return false
        val session =
            NativeSession(
                exchange =
                    com.m57.hermescontrol.ui.authlogin.NativeTokenExchange(
                        com.m57.hermescontrol.data.remote.createHermesHttpClient(),
                    ),
                store = NativeTokenStore(storage),
            )
        val token = session.renewAfterRejection(endpoint.baseUrl.toString()) ?: return false
        setToken(token.accessToken)
        return true
    }

    @Volatile
    private var _serverStore: ServerStore? = null

    @Volatile
    private var appScope: CoroutineScope? = null

    val serverStore: ServerStore
        get() =
            _serverStore ?: throw IllegalStateException(
                "AuthManager not initialized. Call init(context) first.",
            )

    private val _themePreferenceFlow = MutableStateFlow<ThemePreference>(ThemePreference.SYSTEM)
    val themePreferenceFlow: StateFlow<ThemePreference> = _themePreferenceFlow.asStateFlow()

    private val _useDynamicColorsFlow = MutableStateFlow<Boolean>(false)
    val useDynamicColorsFlow: StateFlow<Boolean> = _useDynamicColorsFlow.asStateFlow()

    private val _themePresetFlow = MutableStateFlow<ThemePreset>(ThemePreset.DEFAULT)
    val themePresetFlow: StateFlow<ThemePreset> = _themePresetFlow.asStateFlow()

    private val _chatFontScaleFlow = MutableStateFlow(1.0f)
    val chatFontScaleFlow: StateFlow<Float> = _chatFontScaleFlow.asStateFlow()

    private val _uiFontFlow = MutableStateFlow(UiFont.ROBOTO)
    val uiFontFlow: StateFlow<UiFont> = _uiFontFlow.asStateFlow()

    // The whole chat setting set, so a surface that cares about more than the font scale — the
    // transcript, which needs the visibility choices — has one observable source instead of three.
    private val _chatPrefsFlow = MutableStateFlow(ChatPrefs())
    val chatPrefsFlow: StateFlow<ChatPrefs> = _chatPrefsFlow.asStateFlow()

    /**
     * The four flows above, as one snapshot. Platform entries collect this instead of each
     * collecting the four by hand — the browser entry collected none and lost the stored theme.
     */
    val themeState: Flow<ThemeState> =
        combineThemeState(
            preference = themePreferenceFlow,
            preset = themePresetFlow,
            useDynamicColors = useDynamicColorsFlow,
            chatFontScale = chatFontScaleFlow,
            uiFont = uiFontFlow.map { it.name },
        )

    private val _tokenFlow = MutableStateFlow<String?>(null)
    val tokenFlow: StateFlow<String?> = _tokenFlow.asStateFlow()

    @Volatile
    var beforeTokenFlowPublicationForTest: (() -> Unit)? = null

    private val _selectedGatewayIdFlow = MutableStateFlow(DEFAULT_PROFILE_ID)
    val selectedGatewayIdFlow: StateFlow<String> = _selectedGatewayIdFlow.asStateFlow()

    /**
     * Initialise from a platform bundle. `AuthPlatform` supplies the server
     * store, the secret store and the cookie store, so the manager itself never
     * needs to know what a `Context` is. Android callers reach this through the
     * `init(context)` extension in `androidMain`.
     */
    fun init(platform: AuthPlatform) {
        if (_serverStore != null) return
        synchronized(monitor) {
            if (_serverStore != null) return

            val scope = CoroutineScope(ioDispatcher)
            appScope = scope
            val store = platform.createServerStore(scope)
            _serverStore = store

            cookiePlatform = platform.cookies
            val storage = platform.createSecretStore()
            secureStorage = storage
            migrateLegacyDefaultIfNeeded(storage)
            publishTokenLocked(getTokenInternal(storage))

            // A renewable credential lets safeApiCall recover from a 401 instead of signing the
            // user out. Installed here rather than at the login screen so every caller benefits.
            com.m57.hermescontrol.data.remote.AuthRenewal.renew = { renewNativeToken(storage) }

            // Initialize the encrypted cookie store. Its initial scope loads on IO.
            val initialProfileId =
                store.getLatestState().selectedGatewayId?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_ID
            _selectedGatewayIdFlow.value = initialProfileId
            platform.initializeCookieStore(initialProfileId)

            scope.launch {
                // The read above can run before the store finishes loading, when the
                // selected profile is still unknown and the token reads back as null.
                // Wait for the first loaded state, then read the token once. Without
                // this a signed-in user lands on the login screen after a reload.
                // Side effects stay out of the collector below: credential publication
                // is owned by the profile-transition path, which publishes under the
                // monitor and has its own ordering guarantees.
                runCatching { store.stateFlow.first() }
                    .onFailure {
                        HermesLog.w(
                            TAG,
                            "waiting on the secret store failed (${it::class.simpleName})",
                        )
                    }
                synchronized(monitor) {
                    if (_tokenFlow.value == null) {
                        runCatching { publishTokenLocked(getTokenInternal(storage)) }
                            .onFailure {
                                HermesLog.w(
                                    TAG,
                                    "republishing the stored token failed (${it::class.simpleName})",
                                )
                            }
                    }
                }
            }

            scope.launch {
                store.stateFlow.collect { state ->
                    synchronized(monitor) {
                        val latestProfileId = store.getLatestState().selectedGatewayId
                        _selectedGatewayIdFlow.value = normalizedProfileId(latestProfileId)
                        syncCookieStoreForProfile(latestProfileId)
                    }
                    _themePreferenceFlow.value = state.themePreference
                    _useDynamicColorsFlow.value = state.useDynamicColors
                    _themePresetFlow.value = state.themePreset
                    _chatFontScaleFlow.value = normalizeChatFontScale(state.chatFontScale)
                    _uiFontFlow.value = UiFont.fromNameOrOnest(state.uiFont)
                    // The transcript reads more than the font scale. Without this line a cold start
                    // showed the defaults — a persisted HIDDEN silently became COLLAPSED until the
                    // setting was touched again, because this flow was only written by the setter.
                    _chatPrefsFlow.value = state.toChatPrefs()
                }
            }
        }
    }

    /** Retrieves initialized secure storage or fails closed. */
    private fun requireSecureStorage(): SecretStore =
        secureStorage ?: throw IllegalStateException("AuthManager not initialized. Call init(context) first.")

    fun setWsAuthParam(param: String) {
        synchronized(monitor) {
            val selectedId = getSelectedProfileId()
            serverStore.update { state ->
                state.copy(
                    wsAuthParam = param,
                    connectionProfiles =
                        state.connectionProfiles.map { profile ->
                            if (profile.id == selectedId) {
                                profile.copy(wsAuthParam = param)
                            } else {
                                profile
                            }
                        },
                )
            }
        }
    }

    /**
     * WebSocket query parameter for the selected profile.
     *
     * New profiles persist this mode directly. Legacy profiles fall back to
     * the former global mode until they authenticate again.
     */
    fun getWsAuthParam(): String {
        val state = serverStore.getLatestState()
        val selectedId = state.selectedGatewayId?.takeIf { it.isNotBlank() }
        val profileMode =
            state.connectionProfiles
                .firstOrNull { it.id == selectedId }
                ?.wsAuthParam
        return profileMode?.takeIf { it.isNotBlank() }
            ?: state.wsAuthParam.takeIf { it.isNotBlank() }
            ?: "token"
    }

    /** True when the selected profile uses dashboard cookie authentication. */
    override fun isGatedMode(): Boolean = getWsAuthParam() == "ticket"

    // ── Session Cookie (for gated/dashboard REST API) ────────────────────

    /**
     * In gated mode (basic auth), the dashboard authenticates REST API
     * requests via a dashboard session cookie, not via
     * `Authorization: Bearer`. The cookie is now owned by the shared
     * [CookieManager]/[PersistentCookieJar] (issue #470) which attaches it
     * automatically on every REST call, follows redirects, and persists it
     * encrypted. This accessor is a thin read-through to that store.
     */
    fun getSessionCookie(): String? = cookiePlatform?.getSessionCookie()

    fun setSessionCookie(cookie: String?) {
        cookiePlatform?.setSessionCookie(cookie, endpoint())
    }

    /**
     * Evict expired (non-session) cookies for the active server scope to
     * bound cookie growth (issue #470 step 7).
     */
    fun pruneServerCache() {
        cookiePlatform?.pruneServerCache()
    }

    // ── Database Master Password ─────────────────────────────────────────

    fun getDatabasePassword(): ByteArray =
        synchronized(databasePasswordLock) {
            val storage = requireSecureStorage()
            var dbPasswordBase64 = storage.getString(authSecretKey("db_password"))
            if (dbPasswordBase64 == null) {
                val newPassword = secureRandomBytes(DATABASE_PASSWORD_BYTES)
                dbPasswordBase64 = Base64.Default.encode(newPassword)
                storage.putString(authSecretKey("db_password"), dbPasswordBase64)
            }
            val decoded =
                try {
                    Base64.Default.decode(dbPasswordBase64)
                } catch (error: IllegalArgumentException) {
                    throw com.m57.hermescontrol.data.security.SecureBlobException(error)
                }
            if (decoded.size != DATABASE_PASSWORD_BYTES) {
                throw com.m57.hermescontrol.data.security.SecureBlobException()
            }
            decoded
        }

    // ── Connection Profiles ──────────────────────────────────────────────

    fun getGatewayInstances(): List<GatewayInstance> = serverStore.getLatestState().connectionProfiles

    fun saveGatewayInstances(profiles: List<GatewayInstance>) {
        synchronized(monitor) { serverStore.update { it.copy(connectionProfiles = profiles) } }
    }

    fun saveGatewayInstancesAndToken(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    ) {
        synchronized(monitor) {
            serverStore.update { it.copy(connectionProfiles = profiles) }
            requireSecureStorage().putString(authSecretKey("token_$profileId"), token)
            if (getSelectedProfileId() == profileId) {
                cachedToken = token
                tokenInitialized = true
                publishTokenLocked(token)
            }
        }
    }

    fun saveGatewayInstancesAndSelect(
        profiles: List<GatewayInstance>,
        profileId: String,
        token: String?,
    ) {
        synchronized(monitor) {
            serverStore.update { it.copy(connectionProfiles = profiles, selectedGatewayId = profileId) }
            requireSecureStorage().putString(authSecretKey("token_$profileId"), token)
            cachedToken = token
            tokenInitialized = true
            syncCookieStoreForProfile(profileId)
            publishTokenLocked(token)
        }
    }

    /**
     * Guarantees the selected profile is never null (issue #478).
     *
     * - If a profile is already selected (default or otherwise), nothing is changed.
     * - If nothing is selected but other profiles exist, the first one is selected.
     * - If there are no profiles at all (fresh install / legacy standalone), a [DEFAULT_PROFILE_ID]
     *   profile is created from the current top-level host/port and selected.
     *
     * This never injects a Default profile into an existing user's profile list, and never
     * clobbers a user's explicit selection.
     */
    fun ensureDefaultProfile() {
        val state = serverStore.getLatestState()
        val hasDefault = state.connectionProfiles.any { it.id == DEFAULT_PROFILE_ID }
        val needsSelection = state.selectedGatewayId.isNullOrBlank()

        if (!needsSelection && (hasDefault || state.connectionProfiles.isNotEmpty())) return

        if (state.connectionProfiles.isEmpty()) {
            // Fresh install / legacy standalone: create the Default profile and select it.
            serverStore.update { s ->
                s.copy(
                    connectionProfiles =
                        listOf(
                            GatewayInstance(
                                id = DEFAULT_PROFILE_ID,
                                name = DEFAULT_PROFILE_NAME,
                                baseUrl = s.resolvedBaseUrl,
                            ),
                        ),
                    selectedGatewayId = DEFAULT_PROFILE_ID,
                )
            }
            return
        }

        // Profiles exist but nothing is selected: pick the first one so selection is non-null.
        if (needsSelection) {
            serverStore.update { s -> s.copy(selectedGatewayId = s.connectionProfiles.first().id) }
        }
    }

    /** Ensure a profile is selected (the default one if nothing else), so callers never see null. */
    fun ensureDefaultSelected() {
        ensureDefaultProfile()
        if (getSelectedProfileId().isNullOrBlank()) {
            setSelectedProfileId(DEFAULT_PROFILE_ID)
        }
    }

    /**
     * One-time migration: fold the legacy standalone ([KEY_LEGACY_TOKEN]) credentials into the
     * new default [GatewayInstance]. Runs once per install, guarded by
     * [KEY_LEGACY_DEFAULT_MIGRATED].
     */
    private fun migrateLegacyDefaultIfNeeded(storage: SecretStore) {
        if (storage.getString(authSecretKey(KEY_LEGACY_DEFAULT_MIGRATED)) == "true") return
        val legacyToken = storage.getString(authSecretKey(KEY_LEGACY_TOKEN))
        ensureDefaultProfile()
        if (!legacyToken.isNullOrBlank()) {
            storage.putString(
                authSecretKey("token_$DEFAULT_PROFILE_ID"),
                legacyToken,
            )
        }
        storage.putString(authSecretKey(KEY_LEGACY_DEFAULT_MIGRATED), "true")
    }

    // ── Pinned Models ────────────────────────────────────────────────────

    fun getPinnedModels(): List<PinnedModel> = serverStore.getLatestState().pinnedModels

    fun savePinnedModels(pinned: List<PinnedModel>) {
        serverStore.update { it.copy(pinnedModels = pinned) }
    }

    // ── Pinned Sessions ──────────────────────────────────────────────────

    fun getPinnedSessionIds(profileId: String? = getSelectedProfileId()): List<String> {
        val resolvedProfileId = profileId ?: DEFAULT_PROFILE_ID
        return serverStore.getLatestState().pinnedSessionIdsByProfile[resolvedProfileId].orEmpty()
    }

    fun savePinnedSessionIds(
        pinnedSessionIds: List<String>,
        profileId: String? = getSelectedProfileId(),
    ) {
        val resolvedProfileId = profileId ?: DEFAULT_PROFILE_ID
        serverStore.update { state ->
            state.copy(
                pinnedSessionIdsByProfile =
                    state.pinnedSessionIdsByProfile +
                        (resolvedProfileId to pinnedSessionIds.distinct()),
            )
        }
    }

    fun clearPinnedSessionIds(profileId: String) {
        serverStore.update { state ->
            state.copy(
                pinnedSessionIdsByProfile =
                    state.pinnedSessionIdsByProfile - profileId,
            )
        }
    }

    fun getProfileToken(profileId: String): String? =
        requireSecureStorage().getString(authSecretKey("token_$profileId"))

    fun setProfileToken(
        profileId: String,
        token: String?,
    ) {
        synchronized(monitor) {
            requireSecureStorage().putString(authSecretKey("token_$profileId"), token)
            if (getSelectedProfileId() == profileId) {
                cachedToken = token
                tokenInitialized = true
                publishTokenLocked(token)
            }
        }
    }

    override fun getSelectedProfileId(): String? {
        val id = serverStore.getLatestState().selectedGatewayId
        return if (id.isNullOrBlank()) null else id
    }

    fun setSelectedProfileId(id: String?) {
        synchronized(monitor) {
            serverStore.update { it.copy(selectedGatewayId = id) }
            cachedToken = null
            tokenInitialized = false
            syncCookieStoreForProfile(id)
            publishTokenLocked(id?.takeIf(String::isNotBlank)?.let(::getProfileToken))
        }
    }

    data class CredentialBoundary(
        val profileId: String,
        val profileBacked: Boolean,
        val endpoint: ServerEndpoint,
        val gated: Boolean,
        val token: String?,
    )

    fun credentialBoundary(): CredentialBoundary =
        synchronized(monitor) {
            val state = serverStore.getLatestState()
            val selectedId = state.selectedGatewayId?.takeIf(String::isNotBlank)
            val profileId = selectedId ?: DEFAULT_PROFILE_ID
            currentProfileBoundary(state, profileId)
                ?.copy(token = selectedId?.let(::getProfileToken))
                ?: CredentialBoundary(
                    profileId = profileId,
                    profileBacked = false,
                    endpoint = ServerEndpoint.parseForBuild(state.resolvedBaseUrl),
                    gated = state.wsAuthParam == "ticket",
                    token = selectedId?.let(::getProfileToken),
                )
        }

    /** Store a refresh result only while its captured profile boundary remains valid. */
    fun commitRefreshedToken(
        boundary: CredentialBoundary,
        token: String?,
    ): Boolean {
        return synchronized(monitor) {
            val state = serverStore.getLatestState()
            val currentProfile = currentProfileBoundary(state, boundary.profileId)
            if (!currentProfile.matches(boundary)) return@synchronized false

            requireSecureStorage().putString(authSecretKey("token_${boundary.profileId}"), token)
            val active =
                normalizedProfileId(state.selectedGatewayId) == boundary.profileId &&
                    currentProfile.matches(boundary)
            if (active) {
                cachedToken = token
                tokenInitialized = true
                publishTokenLocked(token)
            }
            active
        }
    }

    private fun currentProfileBoundary(
        state: ServerStoreState,
        profileId: String,
    ): CredentialBoundary? {
        val profile = state.connectionProfiles.firstOrNull { it.id == profileId }
        if (profile == null && (profileId != DEFAULT_PROFILE_ID || state.connectionProfiles.isNotEmpty())) return null
        val endpoint = profile?.resolveBaseUrl(state.baseUrl) ?: state.resolvedBaseUrl
        val mode =
            profile?.wsAuthParam?.takeIf(String::isNotBlank)
                ?: state.wsAuthParam.takeIf(String::isNotBlank)
                ?: "token"
        return CredentialBoundary(
            profileId = profileId,
            profileBacked = profile != null,
            endpoint = ServerEndpoint.parseForBuild(endpoint),
            gated = mode == "ticket",
            token = null,
        )
    }

    private fun CredentialBoundary?.matches(other: CredentialBoundary): Boolean =
        this != null &&
            profileId == other.profileId &&
            profileBacked == other.profileBacked &&
            endpoint.baseUrl == other.endpoint.baseUrl &&
            gated == other.gated

    private fun normalizedProfileId(profileId: String?): String =
        profileId?.takeIf { it.isNotBlank() } ?: DEFAULT_PROFILE_ID

    private fun syncCookieStoreForProfile(profileId: String?) {
        val normalizedId = normalizedProfileId(profileId)
        val currentId = cookiePlatform?.currentServerOrNull() ?: return
        if (currentId != normalizedId) {
            cookiePlatform?.useStore(normalizedId)
        }
    }

    /** Publish the active token while the surrounding credential mutation still owns this monitor. */
    private fun publishTokenLocked(token: String?) {
        check(holdsMonitor(monitor))
        beforeTokenFlowPublicationForTest?.invoke()
        _tokenFlow.value = token
    }

    // ── Token ────────────────────────────────────────────────────────────

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var tokenInitialized: Boolean = false

    // For testing purposes
    fun resetTokenCacheForTest() {
        synchronized(monitor) {
            cachedToken = null
            tokenInitialized = false
        }
    }

    // For testing purposes
    fun resetAuthStateForTest() {
        synchronized(monitor) {
            cachedToken = null
            tokenInitialized = false
            beforeTokenFlowPublicationForTest = null
            _serverStore = null
            secureStorage = null
            appScope?.let {
                try {
                    it.cancel()
                } catch (_: Exception) {
                }
            }
            appScope = null
        }
    }

    fun getToken(): String? {
        if (tokenInitialized) return cachedToken
        synchronized(monitor) {
            if (tokenInitialized) return cachedToken
            val selectedId = getSelectedProfileId()
            val token = if (selectedId != null) getProfileToken(selectedId) else null
            cachedToken = token
            tokenInitialized = true
            return token
        }
    }

    private fun getTokenInternal(storage: SecretStore): String? {
        val selectedId = serverStore.getLatestState().selectedGatewayId?.takeIf { it.isNotBlank() }
        return if (selectedId != null) {
            storage.getString(authSecretKey("token_$selectedId"))
        } else {
            null
        }
    }

    fun setToken(token: String?) {
        synchronized(monitor) {
            val selectedId =
                getSelectedProfileId() ?: run {
                    ensureDefaultSelected()
                    DEFAULT_PROFILE_ID
                }
            requireSecureStorage().putString(authSecretKey("token_$selectedId"), token)
            cachedToken = token
            tokenInitialized = true
            publishTokenLocked(token)
        }
    }

    // ── Server endpoint ──────────────────────────────────────────────────

    fun getBaseUrl(): String = serverStore.getLatestState().resolvedBaseUrl

    fun endpoint(): ServerEndpoint =
        ServerEndpoint.parse(
            getBaseUrl(),
            CleartextPolicy.ALLOW_WITH_WARNING,
        )

    override fun endpointForBuild(): ServerEndpoint = ServerEndpoint.parseForBuild(getBaseUrl())

    fun setBaseUrl(baseUrl: String) {
        val normalized =
            ServerEndpoint.parse(
                baseUrl,
                CleartextPolicy.ALLOW_WITH_WARNING,
            ).baseUrl.toString()
        synchronized(monitor) {
            val selectedId =
                getSelectedProfileId() ?: run {
                    ensureDefaultSelected()
                    DEFAULT_PROFILE_ID
                }
            serverStore.update { state ->
                val profiles =
                    state.connectionProfiles.map { profile ->
                        if (profile.id == selectedId) {
                            profile.copy(
                                host = "",
                                port = 0,
                                baseUrl = normalized,
                            )
                        } else {
                            profile
                        }
                    }
                state.copy(
                    baseUrl = normalized,
                    connectionProfiles = profiles,
                )
            }
        }
    }

    /** Compatibility accessors for legacy pairing payloads. */
    fun getHost(): String = serverStore.getLatestState().resolvedHost

    fun getPort(): Int = serverStore.getLatestState().resolvedPort

    fun setHost(host: String) {
        val endpoint = endpoint()
        val normalizedHost = host.trim().removePrefix("[").removeSuffix("]")
        setBaseUrl(
            endpoint.baseUrl.newBuilder().host(normalizedHost).build().toString(),
        )
    }

    fun setPort(port: Int) {
        require(port in 1..65535) { "Port is out of range" }
        val endpoint = endpoint()
        setBaseUrl(endpoint.baseUrl.newBuilder().port(port).build().toString())
    }

    // ── Auto-reconnect ───────────────────────────────────────────────────

    override fun isAutoReconnect(): Boolean = serverStore.getLatestState().autoReconnect

    fun setAutoReconnect(enabled: Boolean) {
        serverStore.update { it.copy(autoReconnect = enabled) }
    }

    // ── Theme preference ──────────────────────────────────────────────────

    fun getThemePreference(): ThemePreference = serverStore.getLatestState().themePreference

    fun setThemePreference(theme: ThemePreference) {
        serverStore.update { it.copy(themePreference = theme) }
    }

    fun getUiFont(): UiFont = UiFont.fromNameOrOnest(serverStore.getLatestState().uiFont)

    /** One writer: the enum is normalised on read, so a stored unknown value cannot reach the theme. */
    fun setUiFont(font: UiFont) {
        _uiFontFlow.value = font
        serverStore.update { it.copy(uiFont = font.name) }
    }

    fun getChatFontScale(): Float = normalizeChatFontScale(serverStore.getLatestState().chatFontScale)

    fun setChatFontScale(scale: Float) {
        updateChatPrefs { it.copy(fontScale = scale) }
    }

    fun normalizeChatFontScale(scale: Float): Float = ChatPrefs(fontScale = scale).normalized().fontScale

    /** Every chat setting as one value. A view over the flat stored fields — no migration. */
    fun getChatPrefs(): ChatPrefs = serverStore.getLatestState().toChatPrefs()

    /**
     * The only writer for the chat settings.
     *
     * Every setter funnels through here so normalisation happens once; a setter that wrote the
     * store directly could bypass the stop list or the delay range. The field mapping itself lives in
     * `ServerStoreState.withChatPrefs`, so a new setting needs no edit in this file.
     */
    fun updateChatPrefs(transform: (ChatPrefs) -> ChatPrefs) {
        val next = transform(getChatPrefs()).normalized()
        _chatFontScaleFlow.value = next.fontScale
        _chatPrefsFlow.value = next
        serverStore.update { it.withChatPrefs(next) }
    }

    fun isUseDynamicColors(): Boolean = serverStore.getLatestState().useDynamicColors

    fun setUseDynamicColors(value: Boolean) {
        serverStore.update { it.copy(useDynamicColors = value) }
    }

    fun getThemePreset(): ThemePreset = serverStore.getLatestState().themePreset

    fun setThemePreset(preset: ThemePreset) {
        serverStore.update { it.copy(themePreset = preset) }
    }

    /** Canonical build-allowed Retrofit base URL. */
    fun baseUrl(): String = endpointForBuild().baseUrl.toString()

    /** Canonical WebSocket URL with an encoded token or short-lived ticket. */
    override fun wsUrl(): String {
        return wsUrlWithCredential(getToken().orEmpty(), getWsAuthParam())
    }

    /** Build a WebSocket URL with a handshake-local credential. */
    override fun wsUrlWithCredential(
        credential: String,
        authParameter: String,
    ): String {
        return endpointForBuild().webSocketUrl(
            authParameter = authParameter,
            credential = credential,
            profile = GatewayConnection.selectedProfileId,
        )
    }

    // ── Typing Effect ───────────────────────────────────────────────────

    fun isTypingEffectEnabled(): Boolean = serverStore.getLatestState().typingEffectEnabled

    fun setTypingEffectEnabled(enabled: Boolean) {
        updateChatPrefs { it.copy(typingEffectEnabled = enabled) }
    }

    // ── App display language ───────────────────────────────────────────
    // "system" follows the device locale; any other value is a BCP-47 code.

    fun getAppLanguage(): String = serverStore.getLatestState().appLanguage

    fun setAppLanguage(code: String) {
        serverStore.update { it.copy(appLanguage = code) }
    }

    fun getTypingEffectDelayMs(): Int = serverStore.getLatestState().typingEffectDelayMs

    fun setTypingEffectDelayMs(delayMs: Int) {
        updateChatPrefs { it.copy(typingDelayMs = delayMs) }
    }
}
