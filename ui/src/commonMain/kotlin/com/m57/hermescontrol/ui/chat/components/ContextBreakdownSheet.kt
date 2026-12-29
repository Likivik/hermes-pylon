package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.ui.chat.ContextBreakdownUi
import com.m57.hermescontrol.ui.chat.ContextCategoryUi
import com.m57.hermescontrol.ui.chat.ContextSheetState
import com.m57.hermescontrol.ui.chat.ContextSheetUi
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol

/**
 * Context-window breakdown with a compress action.
 *
 * Loading / loaded / failed are all explicit: a gateway refusal leaves the sheet open on the failed
 * state with a retry, never a blank sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextBreakdownSheet(
    sheet: ContextSheetUi,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onCompress: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var focusTopic by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier.testTag("context_breakdown_sheet"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Context",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("context_sheet_close")) {
                    HermesSymbol(icon = HermesIcon.Close, contentDescription = "Close")
                }
            }

            when (val state = sheet.state) {
                ContextSheetState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Loading context breakdown…", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                is ContextSheetState.Failed -> {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("context_sheet_error"),
                    )
                    TextButton(onClick = onRetry, modifier = Modifier.testTag("context_sheet_retry")) {
                        Text("Retry")
                    }
                }

                is ContextSheetState.Loaded -> {
                    ContextBreakdownBody(state.breakdown)
                }
            }

            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = focusTopic,
                onValueChange = { focusTopic = it },
                label = { Text("Focus topic (optional)") },
                singleLine = true,
                enabled = !sheet.compressing,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag("context_compress_focus"),
            )
            Button(
                onClick = { onCompress(focusTopic.trim().ifEmpty { null }) },
                enabled = !sheet.compressing && sheet.state is ContextSheetState.Loaded,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag("context_compress_button"),
            ) {
                if (sheet.compressing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Compressing…")
                } else {
                    Text("Compress context")
                }
            }
            sheet.compressSummary?.let { summary ->
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("context_compress_summary"),
                )
            }
        }
    }
}

private val CategoryPalette =
    listOf(
        Color(0xFF4E7CF6),
        Color(0xFF34A853),
        Color(0xFFF2A600),
        Color(0xFFE85642),
        Color(0xFF9B59B6),
        Color(0xFF00A6A6),
    )

@Composable
private fun ContextBreakdownBody(breakdown: ContextBreakdownUi) {
    if (breakdown.model.isNotBlank()) {
        Text(
            text = breakdown.model,
            style =
                MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = LocalPylonType.current.mono,
                    fontWeight = FontWeight.SemiBold,
                ),
            modifier = Modifier.testTag("context_sheet_model"),
        )
    }
    Text(
        text =
            "${breakdown.usedTokens} / ${breakdown.maxTokens} tokens · ${breakdown.percent}%" +
                if (breakdown.estimated) " (estimated)" else "",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("context_sheet_usage"),
    )
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth((breakdown.percent.coerceIn(0L, 100L) / 100f))
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.primary),
        )
    }

    if (breakdown.categories.isNotEmpty()) {
        Text(
            text = "Categories",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        breakdown.categories.forEachIndexed { index, category ->
            CategoryRow(category = category, color = CategoryPalette[index % CategoryPalette.size])
        }
    }

    if (breakdown.contextFiles.isNotEmpty()) {
        Text(
            text = "Context files",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("context_files_header"),
        )
        breakdown.contextFiles.forEach { file ->
            Column(modifier = Modifier.fillMaxWidth().testTag("context_file_row")) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = file.label.ifBlank { file.path },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${file.estTokens} tok · ${file.status}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (file.path.isNotBlank() && file.path != file.label) {
                    Text(
                        text = file.path,
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontFamily = LocalPylonType.current.mono,
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(
    category: ContextCategoryUi,
    color: Color,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("context_category_${category.id}"),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = category.label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "${category.tokens} tokens",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(3.dp))
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(category.fraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .background(color),
            )
        }
    }
}
