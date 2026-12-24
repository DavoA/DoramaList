package com.davoa.doramalist

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davoa.doramalist.ui.Root
import com.davoa.doramalist.ui.theme.AppTheme
import com.davoa.doramalist.ui.theme.DoramaTheme

class MainActivity : ComponentActivity() {
    private var openShow by mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readIntent(intent)
        val app = application as App
        setContent {
            val flow = remember { app.settings.settings }
            val settings by flow.collectAsStateWithLifecycle(initialValue = null)
            // Ждём настройки, чтобы не мигнуть чужой темой при запуске.
            val current = settings ?: return@setContent
            val theme = AppTheme.of(current.theme)

            LaunchedEffect(theme) {
                val style = if (theme.dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }

            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(current.apiKey.isNotBlank() && current.notifications) {
                if (Build.VERSION.SDK_INT >= 33 && current.apiKey.isNotBlank() && current.notifications) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            DoramaTheme(theme) { Root(openShow) { openShow = null } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        val id = intent?.getIntExtra(EXTRA_SHOW, 0) ?: 0
        if (id > 0) openShow = id
    }

    companion object {
        const val EXTRA_SHOW = "show_id"
    }
}
