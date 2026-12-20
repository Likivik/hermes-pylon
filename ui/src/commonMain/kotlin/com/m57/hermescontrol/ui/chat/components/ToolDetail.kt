package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_tool_execution_error
import com.m57.hermescontrol.generated.resources.chat_tool_exit_code
import com.m57.hermescontrol.generated.resources.chat_tool_output_omitted
import com.m57.hermescontrol.theme.HermesStatusColors
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.ui.chat.ParsedToolData
import com.m57.hermescontrol.ui.common.formatOneDecimal
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ExpandedToolContent(
    parsed: ParsedToolData,
    contentColor: Color,
    statusColors: HermesStatusColors,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Summary line at top of expanded view
        if (parsed.summaryText != null) {
            Text(
                text = parsed.summaryText,
                style =
                    LocalPylonType.current.codeDense.copy(
                        color = contentColor.copy(alpha = 0.7f),
                    ),
            )
            Spacer(modifier = Modifier.height(2.dp))
        }

        if (parsed.isTerminal) {
            // ── Terminal output ──
            parsed.stdout?.let {
                Text(
                    text = it,
                    style =
                        LocalPylonType.current.codeDense.copy(
                            color = contentColor.copy(alpha = 0.9f),
                        ),
                )
            }
            parsed.error?.let {
                Text(
                    text = stringResource(Res.string.chat_tool_execution_error, it),
                    style =
                        LocalPylonType.current.codeDense.copy(
                            color = statusColors.error,
                            fontWeight = FontWeight.SemiBold,
                        ),
                )
            }
            parsed.exitCode?.let { code ->
                if (code != 0) {
                    Text(
                        text = stringResource(Res.string.chat_tool_exit_code, code),
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                color = statusColors.error,
                                fontWeight = FontWeight.Medium,
                            ),
                    )
                }
            }

            // Duration footer for terminal
            parsed.durationSec?.let { dur ->
                Text(
                    text = "Duration: ${formatOneDecimal(dur)}s",
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            color = contentColor.copy(alpha = 0.5f),
                        ),
                )
            }
        } else {
            // ── Generic tool output / Diff view ──
            if (parsed.diffOutput != null) {
                DiffViewCard(
                    diffText = parsed.diffOutput,
                    filePath = parsed.diffPath,
                )
            } else {
                parsed.mainOutput?.let {
                    Text(
                        text = it,
                        style =
                            MaterialTheme.typography.labelMedium.copy(
                                color = contentColor.copy(alpha = 0.9f),
                            ),
                    )
                }
                if (parsed.toolName == "process" || parsed.toolName == "process_manage") {
                    parsed.outputCut?.let { omitted ->
                        Text(
                            text = stringResource(Res.string.chat_tool_output_omitted, omitted),
                            style = MaterialTheme.typography.labelSmall.copy(color = statusColors.warning),
                        )
                    }
                }
                parsed.extraFields.forEach { (key, value) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "$key:",
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    color = contentColor.copy(alpha = 0.6f),
                                    fontWeight = FontWeight.SemiBold,
                                ),
                        )
                        Text(
                            text = value,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    color = contentColor.copy(alpha = 0.9f),
                                ),
                        )
                    }
                }
            }
        }
        // Duration footer
        parsed.durationSec?.let { dur ->
            Text(
                text = "Duration: ${formatOneDecimal(dur)}s",
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        color = contentColor.copy(alpha = 0.5f),
                    ),
            )
        }
    }
}
