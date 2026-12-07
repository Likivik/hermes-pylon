package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol

/**
 * The one dialog shell.
 *
 * Owns the title row (with an optional icon), the body slot and the two buttons. It does not own the
 * body: a form and a delete confirmation share a skeleton, not a schema. `destructive` is the reason
 * this exists — four call sites were each colouring their own confirm button, and the fifth will forget.
 */
@Composable
fun PylonDialog(
    onDismissRequest: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    icon: HermesIcon? = null,
    title: String? = null,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    busy: Boolean = false,
    dismissLabel: String? = null,
    dismissEnabled: Boolean = true,
    onDismiss: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val accent = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        icon =
            icon?.let {
                {
                    HermesSymbol(
                        icon = it,
                        contentDescription = null,
                        tint = accent,
                        size = 20.dp,
                    )
                }
            },
        title = title?.let { { Text(it) } },
        text = { Column(content = content) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = confirmEnabled && !busy,
                modifier = Modifier.testTag("pylon_dialog_confirm"),
                colors =
                    if (destructive) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(confirmLabel)
            }
        },
        dismissButton =
            dismissLabel?.let { label ->
                {
                    TextButton(
                        onClick = { onDismiss?.invoke() ?: onDismissRequest() },
                        enabled = dismissEnabled,
                    ) {
                        Text(label)
                    }
                }
            },
    )
}
