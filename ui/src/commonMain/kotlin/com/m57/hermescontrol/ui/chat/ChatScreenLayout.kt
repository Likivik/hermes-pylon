package com.m57.hermescontrol.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * Chrome geometry handed to slots in the same measure pass that measured the chrome.
 *
 * [top] is the top bar plus any banners under it, [bottom] is the composer, [topBar] is the top
 * bar alone (the glass wash gradient reads it).
 */
data class ChatChromeInsets(
    val top: Dp,
    val bottom: Dp,
    val topBar: Dp,
)

/**
 * One-pass chat chrome layout.
 *
 * The top bar, top banners and composer are subcomposed and measured first; the resulting insets
 * are passed to the transcript, wash and rail slots, which are measured and placed in the same
 * pass. Nothing depends on a previous frame's measured height, so the first frame already has
 * final geometry and no element shifts when the composer or a banner settles.
 *
 * Placement order is draw order: banners, transcript, wash, rail, composer, top bar.
 */
@Composable
fun ChatScreenLayout(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit,
    topBanners: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    transcript: @Composable (ChatChromeInsets) -> Unit,
    wash: @Composable (ChatChromeInsets) -> Unit,
    rail: @Composable (ChatChromeInsets) -> Unit,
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
            ChatChromeInsets(
                top = (topBarHeight + bannerHeight).toDp(),
                bottom = bottomHeight.toDp(),
                topBar = topBarHeight.toDp(),
            )

        val transcriptPlaceables = subcompose("transcript") { transcript(insets) }.map { it.measure(full) }
        val washPlaceables = subcompose("wash") { wash(insets) }.map { it.measure(wrapWidth) }
        val railPlaceables = subcompose("rail") { rail(insets) }.map { it.measure(full) }

        layout(width, height) {
            bannerPlaceables.forEach { it.placeRelative(0, topBarHeight) }
            transcriptPlaceables.forEach { it.placeRelative(0, 0) }
            washPlaceables.forEach { it.placeRelative(0, 0) }
            railPlaceables.forEach { it.placeRelative(0, 0) }
            bottomPlaceables.forEach { it.placeRelative(0, height - bottomHeight) }
            topBarPlaceables.forEach { it.placeRelative(0, 0) }
        }
    }
}
