package com.example.qevin.presentation.security
/*
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.domain.repository.AppLockRepository

/** Shows the phone's own face, fingerprint, PIN, pattern or password prompt. */
fun askDeviceUnlock(
    context: Context,
    title: String,
    cancel: CancellationSignal = CancellationSignal(),
    onSuccess: () -> Unit
) {
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setAllowedAuthenticators(
            Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        )
        .build()
        .authenticate(
            cancel,
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) = onSuccess()
            }
        )
}

/** While locked, the app's screens and dialogs are not drawn at all. */
@Composable
fun AppLockGate(appLock: AppLockRepository, content: @Composable () -> Unit) {
    val locked by appLock.locked.collectAsState()
    val stateHolder = rememberSaveableStateHolder()

    if (locked) {
        LockScreen(onUnlocked = appLock::unlock)
    } else {
        stateHolder.SaveableStateProvider("app") { content() }
    }
}

@Composable
private fun LockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    var cancel by remember { mutableStateOf<CancellationSignal?>(null) }
    var askedOnce by remember { mutableStateOf(false) }

    fun ask() {
        cancel?.cancel()
        val signal = CancellationSignal()
        cancel = signal
        askDeviceUnlock(context, "Unlock QEVIN", signal, onUnlocked)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!askedOnce) {
            askedOnce = true
            ask()
        }
    }

    DisposableEffect(Unit) {
        onDispose { cancel?.cancel() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(QevinColors.Background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("QEVIN is locked", color = QevinColors.TextPrimary, fontSize = 18.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = { ask() }) { Text("Unlock") }
    }
}

 */

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.qevin.domain.repository.AppLockRepository
import com.example.qevin.presentation.splash.SplashScreen

/** Shows the phone's own face, fingerprint, PIN, pattern or password prompt. */
fun askDeviceUnlock(
    context: Context,
    title: String,
    cancel: CancellationSignal = CancellationSignal(),
    onError: (Int) -> Unit = {},
    onSuccess: () -> Unit
) {
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setAllowedAuthenticators(
            Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        )
        .build()
        .authenticate(
            cancel,
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) = onSuccess()

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence
                ) = onError(errorCode)
            }
        )
}

/** While locked, the app's screens and dialogs are not drawn at all. */
@Composable
fun AppLockGate(appLock: AppLockRepository, content: @Composable () -> Unit) {
    val locked by appLock.locked.collectAsState()
    val stateHolder = rememberSaveableStateHolder()

    if (locked) {
        LockedSplash(onUnlocked = appLock::unlock)
    } else {
        stateHolder.SaveableStateProvider("app") { content() }
    }
}

@Composable
private fun LockedSplash(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    var cancel by remember { mutableStateOf<CancellationSignal?>(null) }
    var prompting by remember { mutableStateOf(false) }

    fun ask() {
        // Screen lock removed from the phone: don't trap the person outside.
        if (!context.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
            onUnlocked()
            return
        }
        cancel?.cancel()
        val signal = CancellationSignal()
        cancel = signal
        prompting = true
        askDeviceUnlock(
            context = context,
            title = "Unlock QEVIN",
            cancel = signal,
            onError = { code ->
                if (cancel === signal) {
                    prompting = false
                    // Cancelled by the person: leave the app.
                    if (code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                        (context as? Activity)?.moveTaskToBack(true)
                    }
                }
            },
            onSuccess = onUnlocked
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!prompting) ask()
    }

    DisposableEffect(Unit) {
        onDispose { cancel?.cancel() }
    }

    // Tapping asks again if the prompt ever disappears.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable { ask() }
    ) {
        SplashScreen()
    }
}