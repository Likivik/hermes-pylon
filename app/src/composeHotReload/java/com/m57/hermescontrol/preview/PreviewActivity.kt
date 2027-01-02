package com.m57.hermescontrol.preview

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.theme.UiFont
import com.m57.hermescontrol.ui.common.HermesThemedRoot

/** Sole launcher in the hot-reload APK; the production MainActivity is removed by the manifest overlay. */
class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyThemeExtra(intent)
        enableEdgeToEdge()
        // `-e screen chat|sessions`; default sessions while that screen is being worked on.
        val screen =
            if (intent.getStringExtra("screen") == "chat") PreviewScreen.CHAT else PreviewScreen.SESSIONS
        setContent {
            HermesThemedRoot {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    PreviewHost(screen = screen)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyThemeExtra(intent)
    }

    /**
     * Preview-only theme override, driven by the automation script:
     * `am start -n <preview> --es theme light|dark|system`. Recomposition-only on a warm activity.
     */
    private fun applyThemeExtra(intent: Intent?) {
        when (intent?.getStringExtra("theme")?.lowercase()) {
            "light" -> AuthManager.setThemePreference(ThemePreference.LIGHT)
            "dark" -> AuthManager.setThemePreference(ThemePreference.DARK)
            "system" -> AuthManager.setThemePreference(ThemePreference.SYSTEM)
        }
        val fontName = intent?.getStringExtra("font")?.uppercase() ?: return
        UiFont.entries.firstOrNull { it.name == fontName }?.let { AuthManager.setUiFont(it) }
    }
}
