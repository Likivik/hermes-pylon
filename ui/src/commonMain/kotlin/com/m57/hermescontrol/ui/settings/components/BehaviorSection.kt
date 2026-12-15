package com.m57.hermescontrol.ui.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.settings_desc_auto_reconnect
import com.m57.hermescontrol.generated.resources.settings_item_auto_reconnect
import com.m57.hermescontrol.ui.common.SettingsSwitchRow
import com.m57.hermescontrol.ui.settings.SectionCard
import org.jetbrains.compose.resources.stringResource

@Composable
fun BehaviorSection(
    autoReconnect: Boolean,
    onAutoReconnectChange: (Boolean) -> Unit,
) {
    SectionCard {
        SettingsSwitchRow(
            title = stringResource(Res.string.settings_item_auto_reconnect),
            description = stringResource(Res.string.settings_desc_auto_reconnect),
            checked = autoReconnect,
            onCheckedChange = onAutoReconnectChange,
            modifier = Modifier.testTag("behavior_auto_reconnect"),
        )
    }
}
