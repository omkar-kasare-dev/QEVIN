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

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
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
            QEVINTheme {
                QevinApp()
                EncryptionResetDialogHost()
                BackupPromptHost()
                AccountDeletionResumeHost()
            }
        }
    }
}

