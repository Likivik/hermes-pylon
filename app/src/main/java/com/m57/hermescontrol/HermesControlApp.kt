package com.m57.hermescontrol

import android.app.Application
import android.content.pm.ApplicationInfo
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ExperimentalMediaQueryApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.GifDecoder
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.local.init
import com.m57.hermescontrol.data.remote.AndroidAttachmentReader
import com.m57.hermescontrol.data.remote.AndroidNetworkMonitor
import com.m57.hermescontrol.data.remote.DashboardSessionTokenRefresher
import com.m57.hermescontrol.data.remote.GatewayClientKind
import com.m57.hermescontrol.data.remote.HermesHttpConfig
import com.m57.hermescontrol.data.remote.createGatewayTransportClient
import com.m57.hermescontrol.data.remote.createMediaTransportClient
import com.m57.hermescontrol.data.remote.installAttachmentReader
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.data.ws.KtorWsTransport
import com.m57.hermescontrol.ui.analytics.AnalyticsPreloader
import com.m57.hermescontrol.util.HermesLog
import io.kseongbin.stacktrace.CrashLogger
import io.kseongbin.stacktrace.CrashLoggerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Application-lifetime scope for fire-and-forget work started at start-up. */
private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class HermesControlApp :
    Application(),
    SingletonImageLoader.Factory {
    @OptIn(ExperimentalMediaQueryApi::class, ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // Outermost fatal reporter first: uncaught failures from the rest of startup
        // and the running app get one diagnostic before chaining to the previous handler.
        com.m57.hermescontrol.ui.common.installFatalFailureReporter()
        // `mediaQuery` reads `LocalUiMediaScope`, which Compose only provides once this flag is on.
        // It was never on, so every `rememberFinePointer()` call threw "LocalUiMediaScope not
        // present" - the device suite caught it in ChatScreenTest, which means the shipped chat
        // screen had the same crash waiting for it.
        ComposeUiFlags.isMediaQueryIntegrationEnabled = true
        // Likivik patch: capture crashes + ANRs to an app-scoped dir so they can
        // be uploaded for diagnosis (no logcat/ADB available on-device).
        CrashLogger.initialize(
            this,
            CrashLoggerConfig(
                enableCrashDetection = true,
                enableAnrDetection = true,
                maxLogFiles = 20,
                logFilePrefix = "hermes_app",
            ),
        )
        AuthManager.init(this)
        // Shared code logs through the :shared HermesLog facade; that facade hands
        // the record to Kermit, whose Android writer is logcat. The severity gate
        // comes from the manifest's debuggable flag rather than BuildConfig, which
        // this module does not generate.
        HermesLog.setDebugLogging((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        // Only Android can read a content:// attachment; install the reader here so
        // shared chat code can request the bytes without holding a Context.
        installAttachmentReader(AndroidAttachmentReader(this))
        // Issue #478: guarantee a "Default" profile is always selected so there is no
        // separate standalone/default code path anywhere in the app.
        AuthManager.ensureDefaultProfile()
        // The socket stream runs on the shared Ktor transport (commonMain). It must
        // drive the SAME OkHttp client as the REST surface: the gated handshake is
        // authorised by the session cookie that client's jar carries, and a
        // credential-less client is rejected with 401 before any ticket is read.
        HermesWsClient.installTransport(
            KtorWsTransport(
                createGatewayTransportClient(
                    GatewayClientKind.Session,
                    config = HermesHttpConfig.streaming(),
                ),
            ),
        )
        HermesWsClient.installHttpClient(
            createGatewayTransportClient(GatewayClientKind.Session, config = HermesHttpConfig.Probe),
        )
        // Only now that a transport exists may the network monitor start: it emits the current
        // connectivity immediately, and the ws client treats "network restored" as "reconnect",
        // which calls openSocket() and throws when no transport is installed yet.
        AndroidNetworkMonitor.init(this)
        HermesWsClient.installNetworkMonitor(AndroidNetworkMonitor)
        HermesWsClient.installAuth(AuthManager)
        // The refresher is suspend now (wasmJs has no `runBlocking`), and the
        // WS hook is fire-and-forget: hand it a scope instead of a blocking call.
        HermesWsClient.installLoopbackTokenRefresher {
            refreshScope.launch { DashboardSessionTokenRefresher.refresh() }
        }
        // Issue #537 follow-up (A): preload analytics in the background after launch
        // so the tab renders instantly when opened (the usage endpoint is slow on a
        // cold backend). Fire-and-forget; never blocks UI startup.
        AnalyticsPreloader.preload(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader
            .Builder(context)
            .components {
                // Public image URLs only: this fetcher carries no credentials, so
                // authenticated gateway media keeps going through GatewayFileClient.
                add(KtorNetworkFetcherFactory(httpClient = { publicMediaClient }))
                add(GifDecoder.Factory())
            }
            .build()

    /** Credential-less Ktor client for public images. */
    private val publicMediaClient by lazy {
        createMediaTransportClient(token = null, cookieHeader = null)
    }
}
