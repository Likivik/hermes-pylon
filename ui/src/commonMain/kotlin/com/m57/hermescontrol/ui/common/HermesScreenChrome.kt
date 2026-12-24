package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** Shared frosted-glass modifier matching chat's top bar, rail and composer. */
@Composable
fun rememberHermesGlassModifier(hazeState: HazeState): Modifier {
    val glassColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
    val glassStyle =
        remember(glassColor) {
            HazeBlurStyle {
                backgroundColor(glassColor)
                blurRadius(24.dp)
            }
        }
    return Modifier.hazeBlur(input = HazeInput.Backdrop(hazeState), style = glassStyle)
}

/**
 * Shared screen wrapper: drawer-gesture reconciliation, snackbar host, surface backdrop and
 * haze source. Both [HermesScaffold] and chat use this so the frosted chrome looks identical.
 */
@Composable
fun HermesScreenChrome(
    modifier: Modifier = Modifier,
    drawerGesturesEnabled: Boolean = true,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (HazeState) -> Unit,
) {
    val gestureController = LocalDrawerGestureController.current
    SideEffect { gestureController?.reconcile(drawerGesturesEnabled) }
    val hazeState = rememberHazeState()

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { snackbarHost() },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
            )
            content(hazeState)
        }
    }
}
