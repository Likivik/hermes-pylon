package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol

/**
 * "The gateway needs a restart" — one component, two call sites.
 *
 * The two screens used to carry their own copy: `channels` drew a plain card with a line of text,
 * `keys` drew a warning-tinted card with a heading, an explanation and a spinner. Same question, two
 * answers, and the plain one is the weaker answer. The caller supplies the words; the emphasis is
 * decided here, once.
 */
@Composable
fun RestartBanner(
    title: String?,
    body: String,
    actionLabel: String,
    isRestarting: Boolean,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalHermesStatusColors.current

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, statusColors.warning.copy(alpha = 0.4f)),
        colors = CardDefaults.cardColors(containerColor = statusColors.warningContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColors.warning,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColors.warning.copy(alpha = 0.9f),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Button(
                onClick = onRestart,
                enabled = !isRestarting,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = statusColors.warning,
                        contentColor = MaterialTheme.colorScheme.surface,
                    ),
            ) {
                if (isRestarting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.surface,
                    )
                } else {
                    HermesSymbol(
                        icon = HermesIcon.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(actionLabel)
                }
            }
        }
    }
}
