package com.example.qevin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.qevin.presentation.navigation.QevinApp
import com.example.qevin.core.designsystem.theme.QEVINTheme
import dagger.hilt.android.AndroidEntryPoint

import android.util.Log
import com.example.qevin.presentation.security.EncryptionResetDialogHost
import com.google.firebase.FirebaseApp
import android.view.WindowManager
import com.example.qevin.presentation.security.BackupPromptHost
import com.example.qevin.presentation.settings.AccountDeletionResumeHost
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.qevin.core.designsystem.theme.isQevinDark
import com.example.qevin.domain.repository.ThemeRepository
import javax.inject.Inject
import com.example.qevin.domain.repository.AppLockRepository

import com.example.qevin.presentation.calls.CallHost
import com.example.qevin.presentation.security.AppLockGate

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var themeRepository: ThemeRepository
    @Inject lateinit var appLock: AppLockRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Blocks screenshots and screen recording, and hides chat content in
        // the recents screen. Applies to every screen of the app.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        val firebaseApp = FirebaseApp.getInstance()

        Log.d(
            "QEVIN_FIREBASE",
            "Firebase initialized: ${firebaseApp.name}"
        )

        Log.d(
            "QEVIN_FIREBASE",
            "Project ID: ${firebaseApp.options.projectId}"
        )
        setContent {
            val themeMode by themeRepository.mode.collectAsState()
            val dark = isQevinDark(themeMode)

            // Keeps the status and navigation bar icons readable.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }

            QEVINTheme(themeMode = themeMode) {
                AppLockGate(appLock) {
                    QevinApp()
                    EncryptionResetDialogHost()
                    BackupPromptHost()
                    AccountDeletionResumeHost()
                    CallHost()
                }
            }
        }
    }


    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) appLock.onBackground()
    }
}

