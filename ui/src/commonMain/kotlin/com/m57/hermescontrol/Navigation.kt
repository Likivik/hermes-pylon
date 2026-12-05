// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.nav_drawer_subtitle
import com.m57.hermescontrol.generated.resources.nav_drawer_title
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.ui.channels.ChannelDetailRoute
import com.m57.hermescontrol.ui.common.DisableDrawerGestures
import com.m57.hermescontrol.ui.common.DrawerGestureController
import com.m57.hermescontrol.ui.common.LocalDrawerGestureController
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.ui.nav.BackIntent
import com.m57.hermescontrol.ui.nav.backIntent
import com.m57.hermescontrol.ui.nav.installBackGesture
import com.m57.hermescontrol.ui.settings.SettingsAboutPage
import com.m57.hermescontrol.ui.settings.SettingsAppearancePage
import com.m57.hermescontrol.ui.settings.SettingsBehaviorPage
import com.m57.hermescontrol.ui.settings.SettingsChatPage
import com.m57.hermescontrol.ui.settings.SettingsDiagnosticsPage
import com.m57.hermescontrol.ui.settings.SettingsLanguagePage
import com.m57.hermescontrol.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import org.jetbrains.compose.resources.stringResource
import com.m57.hermescontrol.ui.authlogin.AuthLoginScreen as AuthLoginScreenContent
import com.m57.hermescontrol.ui.landing.LandingScreen as LandingScreenContent

private fun appEntryProvider(
    sessionId: String?,
    openDrawer: () -> Unit,
) = entryProvider {
    entry<LandingScreen> {
        // B7 (Jun 30 2026, kanban t_424): route landing screen buttons through navigateTo to prevent duplicate screens
        LandingScreenContent(
            onAuthLogin = {
                NavigationController.navigateTo(AuthLoginScreen)
            },
        )
        // Landing doesn't use HermesScaffold — opt out of drawer gestures explicitly (issue #619).
        DisableDrawerGestures()
    }

    entry<AuthLoginScreen> {
        AuthLoginScreenContent(
            onConnected = {
                NavigationController.resetTo(ChatScreen)
            },
            onBack = {
                NavigationController.goBack()
            },
        )
        DisableDrawerGestures()
    }

    screenGraph().screens.forEach { screen ->
        addEntryProvider(clazz = screen.key::class) {
            screen.content(sessionId, openDrawer)
        }
    }

    entry<ChannelDetailScreenKey> { key ->
        ChannelDetailRoute(
            platformId = key.platformId,
            onBack = { NavigationController.goBack() },
        )
    }

    // ── Settings drill-down sub-pages ───────────────────────────────────
    // Each passes drawerGesturesEnabled = false to HermesScaffold — this is the
    // single source of truth that prevents the drawer-scrim stuck-open bug
    // (issue #619). No global gesture set, no closeDrawer callback, no
    // LaunchedEffect(snapTo(Closed)) — the scaffold reconciles automatically.
    entry<SettingsAppearance> {
        SettingsAppearancePage(
            onBack = { NavigationController.goBack() },
            viewModel = viewModel { SettingsViewModel() },
        )
    }
    entry<SettingsLanguage> {
        SettingsLanguagePage(
            onBack = { NavigationController.goBack() },
            viewModel = viewModel { SettingsViewModel() },
        )
    }
    entry<SettingsChat> {
        SettingsChatPage(
            onBack = { NavigationController.goBack() },
            viewModel = viewModel { SettingsViewModel() },
        )
    }
    entry<SettingsBehavior> {
        SettingsBehaviorPage(
            onBack = { NavigationController.goBack() },
            viewModel = viewModel { SettingsViewModel() },
        )
    }
    entry<SettingsAbout> {
        SettingsAboutPage(
            onBack = { NavigationController.goBack() },
            viewModel = viewModel { SettingsViewModel() },
        )
    }
    entry<SettingsDiagnostics> {
        SettingsDiagnosticsPage(onBack = { NavigationController.goBack() })
    }
}

/**
 * The nav back stack is serialised through `NavKey`, which is an open
 * polymorphic type: every concrete key must be registered here or the first
 * frame throws "You must pass a `SavedStateConfiguration.serializersModule`
 * configured to handle `NavKey` open polymorphism". `DEFAULT` has no module.
 */
private val navStateConfiguration: SavedStateConfiguration =
    SavedStateConfiguration {
        serializersModule =
            SerializersModule {
                polymorphic(NavKey::class) {
                    subclass(LandingScreen.serializer())
                    subclass(AuthLoginScreen.serializer())
                    subclass(ChatScreen.serializer())
                    subclass(SettingsScreen.serializer())
                    subclass(SkillsScreen.serializer())
                    subclass(CronJobsScreen.serializer())
                    subclass(GatewayScreen.serializer())
                    subclass(HistoryScreen.serializer())
                    subclass(ProfilesScreen.serializer())
                    subclass(BotsScreen.serializer())
                    subclass(ToolsetsScreen.serializer())
                    subclass(AchievementsScreen.serializer())
                    subclass(ConfigScreen.serializer())
                    subclass(McpServersScreen.serializer())
                    subclass(WebhooksScreen.serializer())
                    subclass(ModelScreen.serializer())
                    subclass(LogsScreen.serializer())
                    subclass(PluginsScreen.serializer())
                    subclass(ChannelsScreen.serializer())
                    subclass(ChannelDetailScreenKey.serializer())
                    subclass(KeysScreen.serializer())
                    subclass(SystemScreen.serializer())
                    subclass(KanbanScreen.serializer())
                    subclass(ProcessesScreen.serializer())
                    subclass(ProvidersScreen.serializer())
                    subclass(AnalyticsScreen.serializer())
                    subclass(BillingScreen.serializer())
                    subclass(FilesScreen.serializer())
                    subclass(SettingsAppearance.serializer())
                    subclass(SettingsLanguage.serializer())
                    subclass(SettingsChat.serializer())
                    subclass(SettingsBehavior.serializer())
                    subclass(SettingsAbout.serializer())
                    subclass(SettingsDiagnostics.serializer())
                }
            }
    }

@Composable
fun MainNavigation() {
    val signInRequired by AuthSessionState.signInRequired.collectAsState()
    LaunchedEffect(signInRequired) {
        if (signInRequired) {
            // The session behind any queued frame is gone; drop them rather
            // than replaying them after re-authentication.
            HermesWsClient.disconnect(clearPendingMessages = true)
            NavigationController.resetTo(AuthLoginScreen)
        }
    }

    val token by AuthManager.tokenFlow.collectAsState()
    val serverState by AuthManager.serverStore.stateFlow.collectAsState()
    val selectedAuthParam =
        serverState.connectionProfiles
            .firstOrNull { it.id == serverState.selectedGatewayId }
            ?.wsAuthParam
            ?.takeIf { it.isNotBlank() }
            ?: serverState.wsAuthParam
    val startScreen = authenticatedStartScreen(token, selectedAuthParam)

    val backStack = key(startScreen) { rememberNavBackStack(navStateConfiguration, startScreen) }
    NavigationController.backStack = backStack

    // The browser pops its own history and the app never hears about it; this is the only place the
    // stack's owner can catch the gesture. Installed outside `key(startScreen)`, so a sign-in or
    // sign-out does not arm a second sentinel. Android and desktop are no-ops.
    DisposableEffect(Unit) {
        val dispose =
            installBackGesture {
                if (backIntent(NavigationController.backStack?.size ?: 0) == BackIntent.POP) {
                    NavigationController.goBack()
                    true
                } else {
                    // Root: consume nothing, so the *next* gesture leaves the page.
                    false
                }
            }
        onDispose { dispose() }
    }

    val currentScreen = backStack.lastOrNull() ?: startScreen
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // Single source of truth for drawer gestures (issue #619).
    // HermesScaffold / DisableDrawerGestures reconcile each screen's preference
    // into this controller via SideEffect; ModalNavigationDrawer reads .enabled
    // below. No DRAWER_GESTURE_SCREENS set, no LaunchedEffect(snapTo(Closed)),
    // no closeDrawer callback — the controller closes the drawer itself when a
    // screen opts out.
    val gestureController =
        remember(drawerState, scope) {
            DrawerGestureController(drawerState, scope)
        }

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }

    CompositionLocalProvider(LocalDrawerGestureController provides gestureController) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            // Dismissal and the screen policy have to coexist:
            //  - closed  -> the screen's own preference decides, so a horizontal
            //               drag over content never opens the drawer (issue #619)
            //  - open    -> Material's scrim tap and swipe own dismissal;
            //               `gesturesEnabled = false` removes the scrim click too,
            //               which made the drawer openable but not closable
            // `currentValue` keeps that true for the whole close animation, so the
            // value cannot flip mid-flight.
            gesturesEnabled =
                drawerState.currentValue == DrawerValue.Open || gestureController.enabled,
            drawerContent = {
                // Always composed, never conditionally. Material measures the sheet to
                // compute the drawer anchors; unmounting it mid-dismissal re-measures
                // them and the state snaps to the nearest anchor, so the drawer closed
                // and reopened by itself. The old gate kept CJK fallback fonts off the
                // boot path; that cost now applies only to CJK users, on first paint.
                ModalDrawerSheet(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    val connectionStatus by HermesWsClient.connectionStatus.collectAsState()
                    val statusColor =
                        when (connectionStatus) {
                            ConnectionStatus.CONNECTED -> LocalHermesStatusColors.current.success

                            ConnectionStatus.CONNECTING,
                            ConnectionStatus.RECONNECTING,
                            -> LocalHermesStatusColors.current.warning

                            ConnectionStatus.DISCONNECTED,
                            ConnectionStatus.NO_NETWORK,
                            ConnectionStatus.AUTH_EXPIRED,
                            -> LocalHermesStatusColors.current.error
                        }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 2.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.nav_drawer_title),
                            style =
                                MaterialTheme.typography.headlineSmall.copy(),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier =
                                Modifier
                                    .size(10.dp)
                                    .background(color = statusColor, shape = CircleShape),
                        )
                    }
                    Text(
                        text = stringResource(Res.string.nav_drawer_subtitle),
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp, end = 16.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    for ((section, entries) in screenGraph().drawer()) {
                        Text(
                            text = stringResource(section.titleRes).uppercase(),
                            modifier =
                                Modifier.padding(
                                    start = 16.dp,
                                    top = 8.dp,
                                    bottom = 4.dp,
                                    end = 16.dp,
                                ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        entries.forEach { entry ->
                            NavigationDrawerItem(
                                icon = { HermesSymbol(icon = entry.icon, contentDescription = null) },
                                label = { Text(stringResource(entry.labelRes)) },
                                selected = currentScreen == entry.key,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    NavigationController.navigateTo(entry.key)
                                },
                                colors =
                                    NavigationDrawerItemDefaults.colors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))
                }
            },
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets.navigationBars,
            ) { paddingValues ->
                NavDisplay(
                    backStack = backStack,
                    onBack = { NavigationController.goBack() },
                    entryProvider =
                        appEntryProvider(null, openDrawer),
                    modifier =
                        Modifier
                            .padding(paddingValues)
                            .consumeWindowInsets(paddingValues)
                            .fillMaxSize(),
                )
            }
        }
    }
}

fun authenticatedStartScreen(
    token: String?,
    wsAuthParam: String,
): NavKey =
    if (!token.isNullOrBlank() || wsAuthParam == "ticket") {
        ChatScreen
    } else {
        LandingScreen
    }
