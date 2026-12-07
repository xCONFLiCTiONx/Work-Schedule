package com.xconflictionx.workschelule

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.xconflictionx.workschelule.ui.MainScreen
import com.xconflictionx.workschelule.ui.theme.WorkScheluleTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            WorkScheluleTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null || !intent.getBooleanExtra("EXTRA_NAVIGATE_REMINDERS", false)) return
        val reminderId = intent.getIntExtra("EXTRA_EDIT_REMINDER_ID", -1)
        if (reminderId != -1) {
            getSystemService(NotificationManager::class.java).cancel(reminderId + 2_000_000)
        }
    }
}
