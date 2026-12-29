package com.m57.hermescontrol.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.app_name
import com.m57.hermescontrol.generated.resources.landing_title
import org.jetbrains.compose.resources.stringResource

/**
 * Minimal desktop entry point that proves the `:ui` JVM target compiles
 * end to end: the Compose desktop `application { Window { ... } }` host,
 * the CMP Compose runtime, and the Compose Resources pipeline.
 *
 * The window renders [CmpProof] plus two `stringResource(Res.string.…)`
 * reads. The proof is deliberately tiny — the real Android UI lives in
 * `:ui/src/androidMain/` and is unreachable from `jvmMain`. Adding a
 * desktop entry point that links against commonMain is enough to prove
 * the JVM toolchain can resolve CMP's Compose runtime, the typed
 * `Res` accessor generated from `ui/src/commonMain/composeResources/`,
 * and the generated `stringResource` overloads.
 *
 * Title is hard-coded to "Pylon"; `Res.string.app_name` is rendered in
 * the body so the JVM toolchain actually exercises the resources lookup
 * (a value of `""` would still satisfy the type check).
 */
fun main() {
    // Outermost fatal reporter before any desktop startup work; idempotent and
    // always chains to the previous handler.
    com.m57.hermescontrol.ui.common.installFatalFailureReporter()
    // Desktop console sink; the ring is always on inside HermesLog.
    com.m57.hermescontrol.util.HermesLog.setDebugLogging(com.m57.hermescontrol.BuildFlags.isDebug)
    // Bind the auth seams before any composable reads them: profiles on disk,
    // tokens and cookies in 0600 files under the app config directory.
    com.m57.hermescontrol.data.local.AuthManager.init(com.m57.hermescontrol.data.local.JvmAuthPlatform())
    application {
        // The desktop entry installs the same WS seams the Android entry does, so a
        // socket started from the desktop shell behaves like any other platform.
        com.m57.hermescontrol.data.ws.HermesWsClient.installAuth(
            com.m57.hermescontrol.data.local.AuthManager,
        )
        com.m57.hermescontrol.data.ws.HermesWsClient.installTransport(
            com.m57.hermescontrol.data.ws.KtorWsTransport(),
        )
        com.m57.hermescontrol.data.ws.HermesWsClient.installHttpClient(
            com.m57.hermescontrol.data.remote.createGatewayTransportClient(
                com.m57.hermescontrol.data.remote.GatewayClientKind.Session,
                config = com.m57.hermescontrol.data.remote.HermesHttpConfig.Probe,
            ),
        )
        // The composition-owned scope is cancelled when the application exits, which
        // stops the network poll loop with it.
        val monitorScope = rememberCoroutineScope()
        com.m57.hermescontrol.data.ws.HermesWsClient.installNetworkMonitor(
            com.m57.hermescontrol.data.remote.DesktopNetworkMonitor(scope = monitorScope),
        )
        val windowState = androidx.compose.ui.window.rememberWindowState()
        Window(
            onCloseRequest = ::exitApplication,
            title = "Pylon",
            state = windowState,
        ) {
            // Focus + minimize drive the same foreground seam the Android
            // notification service drives, so a hidden desktop window idles its
            // socket exactly like a backgrounded tab or app.
            val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
            androidx.compose.runtime.LaunchedEffect(windowInfo.isWindowFocused, windowState.isMinimized) {
                com.m57.hermescontrol.data.ws.HermesWsClient.setAppForeground(
                    foregroundFor(windowInfo.isWindowFocused, windowState.isMinimized),
                )
            }
            PylonDesktopEntry()
        }
    }
}

@Composable
private fun PylonDesktopEntry() {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(16.dp),
    ) {
        CmpProof(
            label = "Pylon desktop proof",
            modifier = Modifier.height(64.dp),
        )
        Text(text = "app_name = ${stringResource(Res.string.app_name)}")
        Text(text = "landing_title = ${stringResource(Res.string.landing_title)}")
    }
}
