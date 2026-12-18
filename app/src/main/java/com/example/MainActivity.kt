package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.model.IncomingShareAction
import com.example.domain.model.ThemeMode
import com.example.navigation.PdfCompressorNavGraph
import com.example.presentation.MainViewModel
import com.example.presentation.theme.PdfCompressorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as PdfCompressorApplication).container
        handleIncomingIntent(intent, appContainer)

        setContent {
            val mainViewModel: MainViewModel = viewModel(
                factory = MainViewModel.Factory(appContainer.settingsRepository)
            )
            val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()
            val isDark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            PdfCompressorTheme(themeMode = themeMode) {
                PdfCompressorNavGraph(
                    container = appContainer,
                    isDarkTheme = isDark,
                    onToggleTheme = { mainViewModel.toggleQuickTheme(isDark) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val appContainer = (application as PdfCompressorApplication).container
        handleIncomingIntent(intent, appContainer)
    }

    private fun handleIncomingIntent(intent: Intent?, container: AppContainer) {
        if (intent == null) return
        val mime = intent.type.orEmpty()
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                container.postIncomingAction(IncomingShareAction.OpenOrCompressSinglePdf(uri.toString()))
            }
            Intent.ACTION_SEND -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
                if (mime.startsWith("image/")) {
                    container.postIncomingAction(IncomingShareAction.ImagesToPdf(listOf(uri.toString())))
                } else {
                    container.postIncomingAction(IncomingShareAction.OpenOrCompressSinglePdf(uri.toString()))
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.map { it.toString() }
                    .orEmpty()
                if (uris.isEmpty()) return
                if (mime.startsWith("image/")) {
                    container.postIncomingAction(IncomingShareAction.ImagesToPdf(uris))
                } else {
                    container.postIncomingAction(IncomingShareAction.BatchCompressPdfs(uris))
                }
            }
        }
    }
}
