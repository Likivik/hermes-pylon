package com.m57.hermescontrol.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Chrome geometry handed to the screen content in the same measure pass as the top bar.
 *
 * [top] is the top bar plus any banners below it; [topBar] is the bar alone; [bottom] is
 * optional bottom chrome. Scroll containers use [top] as their `contentPadding` top so
 * items start below the bar at rest and travel underneath it during scroll.
 */
data class ChromeInsets(
    val topBar: Dp,
    val top: Dp,
    val bottom: Dp,
) {
    companion object {
        val Zero = ChromeInsets(topBar = 0.dp, top = 0.dp, bottom = 0.dp)
    }
}

/**
 * One-pass screen chrome layout.
 *
 * Top bar, optional banners and optional bottom bar are measured first; the resulting
 * insets are handed to the content slot, which is measured full-size. Draw order is
 * banners, content, bottom bar, top bar, so content passes under the glass bar.
 */
@Composable
fun ScreenChromeLayout(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit,
    topBanners: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (ChromeInsets) -> Unit,
) {
    SubcomposeLayout(modifier) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val full = Constraints.fixed(width, height)
        val wrapWidth =
            Constraints(
                minWidth = width,
                maxWidth = width,
                minHeight = 0,
                maxHeight = height,
            )

        val topBarPlaceables = subcompose("topBar", topBar).map { it.measure(wrapWidth) }
        val topBarHeight = topBarPlaceables.maxOfOrNull { it.height } ?: 0
        val bannerPlaceables = subcompose("topBanners", topBanners).map { it.measure(wrapWidth) }
        val bannerHeight = bannerPlaceables.maxOfOrNull { it.height } ?: 0
        val bottomPlaceables = subcompose("bottomBar", bottomBar).map { it.measure(wrapWidth) }
        val bottomHeight = bottomPlaceables.maxOfOrNull { it.height } ?: 0

        val insets =
            ChromeInsets(
                topBar = topBarHeight.toDp(),
                top = (topBarHeight + bannerHeight).toDp(),
                bottom = bottomHeight.toDp(),
            )

        val contentPlaceables = subcompose("content") { content(insets) }.map { it.measure(full) }

        layout(width, height) {
            bannerPlaceables.forEach { it.placeRelative(0, topBarHeight) }
            contentPlaceables.forEach { it.placeRelative(0, 0) }
            bottomPlaceables.forEach { it.placeRelative(0, height - bottomHeight) }
            topBarPlaceables.forEach { it.placeRelative(0, 0) }
        }
    }
}
