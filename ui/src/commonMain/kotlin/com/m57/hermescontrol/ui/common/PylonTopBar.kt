package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.content_desc_back
import com.m57.hermescontrol.generated.resources.content_desc_open_drawer
import com.m57.hermescontrol.theme.HermesCardBorder
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

/** Height of the floating bar card, excluding status-bar inset and margins. */
private val PylonTopBarHeight = 48.dp

/**
 * App-wide floating top bar: one Surface, one fill, fixed geometry.
 *
 * Unlike Material 3 `TopAppBar` it has no scroll behaviour and no second "scrolled" colour, so a
 * glass modifier applied through [glassModifier] is never painted over. The status-bar area above
 * the card stays unpainted; the screen's own backdrop shows through, and [statusBarsPadding] keeps
 * touch targets clear of the system bar.
 */
@Composable
fun PylonTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: NavIcon? = null,
    actions: @Composable RowScope.() -> Unit = {},
    glassModifier: Modifier = Modifier,
    glassed: Boolean = false,
    centerTitle: Boolean = false,
    fullBleed: Boolean = false,
) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag("pylon_top_bar")
                .then(if (fullBleed) Modifier else Modifier.statusBarsPadding()),
    ) {
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (fullBleed) {
                            Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)
                        } else {
                            Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)
                        },
                    )
                    .clip(shape)
                    .then(glassModifier),
            shape = shape,
            color = if (glassed) Color.Transparent else MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = HermesCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            val barHeight =
                Modifier
                    .fillMaxWidth()
                    .then(if (fullBleed) Modifier.statusBarsPadding() else Modifier)
                    .heightIn(min = PylonTopBarHeight)
            val edgePadding = Modifier.padding(horizontal = Spacing.xs)
            val navigation = @Composable {
                when (val icon = navigationIcon) {
                    is NavIcon.Back ->
                        IconButton(onClick = icon.onBack) {
                            HermesSymbol(
                                icon = HermesIcon.ArrowBack,
                                contentDescription = stringResource(Res.string.content_desc_back),
                                modifier = Modifier.testTag("back_button"),
                            )
                        }

                    is NavIcon.Menu ->
                        IconButton(onClick = icon.onOpen) {
                            HermesSymbol(
                                icon = HermesIcon.Menu,
                                contentDescription = stringResource(Res.string.content_desc_open_drawer),
                                modifier = Modifier.testTag("menu_button"),
                            )
                        }

                    null -> Unit
                }
            }
            if (centerTitle) {
                Box(modifier = barHeight) {
                    Row(
                        modifier = Modifier.fillMaxWidth().then(edgePadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        navigation()
                        Spacer(modifier = Modifier.weight(1f))
                        actions()
                    }
                    ProvideTextStyle(value = MaterialTheme.typography.titleMedium) {
                        Row(
                            modifier =
                                Modifier
                                    .align(Alignment.Center)
                                    .fillMaxWidth()
                                    .padding(horizontal = 56.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            title()
                        }
                    }
                }
            } else {
                Row(
                    modifier = barHeight.then(edgePadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    navigation()
                    ProvideTextStyle(value = MaterialTheme.typography.titleMedium) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            title()
                        }
                    }
                    Spacer(modifier = Modifier.padding(end = Spacing.xs))
                    actions()
                }
            }
        }
    }
}
