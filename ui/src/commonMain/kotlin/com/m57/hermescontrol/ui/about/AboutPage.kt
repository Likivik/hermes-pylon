package com.m57.hermescontrol.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.settings_sec_about
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.diagnostics.DiagnosticsScreen
import com.m57.hermescontrol.ui.settings.components.AboutSection
import org.jetbrains.compose.resources.stringResource

/**
 * About: what this build is, and how to tell whether it is healthy.
 *
 * Diagnostics used to be a drawer destination of its own; it is a section of this page now, so the
 * drawer keeps one Inspect entry instead of two. Its list is bounded rather than weightless: the
 * page already scrolls, and an unbounded list inside a scrolling column asks for infinite height.
 */
@Composable
fun AboutPage(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HermesScaffold(
        title = { Text(stringResource(Res.string.settings_sec_about)) },
        navigationIcon = NavIcon.Menu(onOpenDrawer),
    ) { insets ->
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = Spacing.md,
                        end = Spacing.md,
                        top = insets.top + Spacing.sm,
                        bottom = Spacing.sm,
                    ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth().testTag("about_build_info")) { AboutSection() }

            // No second "Diagnostics" heading: the section brings its own title row with the
            // copy-all action, and a heading above it would print the word twice.
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = DIAGNOSTICS_MAX_HEIGHT)
                        .testTag("about_diagnostics"),
            ) {
                DiagnosticsScreen()
            }
        }
    }
}

/** Roughly five checks and a short event log; past this the list scrolls inside its own box. */
private val DIAGNOSTICS_MAX_HEIGHT = 520.dp
