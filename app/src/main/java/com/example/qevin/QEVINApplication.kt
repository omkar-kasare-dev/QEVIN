package com.example.qevin
/*
import android.app.Application
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner

import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.PresenceRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class QEVINApplication : Application() {

    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var presenceRepository: PresenceRepository

    // Lives as long as the process. Main.immediate because lifecycle observers
    // must be registered on the main thread.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate() // Hilt injects the fields above here.
        startPresenceTracking()
    }

    /**
     * Presence is active only while a user is signed in AND the app is in the
     * foreground. Any change (background, sign-out, user switch) cancels the
     * previous run, which marks that user offline and closes the connection.
     */
    private fun startPresenceTracking() {
        val isForeground = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) }
            .distinctUntilChanged()

        val signedInUid = authRepository.currentUser
            .map { it?.id }
            .distinctUntilChanged()

        appScope.launch {
            combine(signedInUid, isForeground) { uid, foreground ->
                if (foreground) uid else null
            }
                .distinctUntilChanged()
                .catch { Log.w("QEVIN_PRESENCE", "Presence coordinator failed", it) }
                .collectLatest { activeUid ->
                    if (activeUid != null) {
                        presenceRepository.runOwnPresence(activeUid)
                    }
                }
        }
    }
}

 */

import android.app.Application
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.qevin.data.outbox.NetworkMonitor
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.PresenceRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class QEVINApplication : Application() {

    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var presenceRepository: PresenceRepository
    @Inject lateinit var encryptionKeyRepository: EncryptionKeyRepository
    @Inject lateinit var networkMonitor: NetworkMonitor

    // Lives as long as the process. Main.immediate because lifecycle observers
    // must be registered on the main thread.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate() // Hilt injects the fields above here.
        startPresenceTracking()
        startEncryptionKeyBootstrap()
    }

    /**
     * Presence is active only while a user is signed in AND the app is in the
     * foreground. Any change (background, sign-out, user switch) cancels the
     * previous run, which marks that user offline and closes the connection.
     */
    private fun startPresenceTracking() {
        val isForeground = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) }
            .distinctUntilChanged()

        val signedInUid = authRepository.currentUser
            .map { it?.id }
            .distinctUntilChanged()

        appScope.launch {
            combine(signedInUid, isForeground) { uid, foreground ->
                if (foreground) uid else null
            }
                .distinctUntilChanged()
                .catch { Log.w("QEVIN_PRESENCE", "Presence coordinator failed", it) }
                .collectLatest { activeUid ->
                    if (activeUid != null) {
                        presenceRepository.runOwnPresence(activeUid)
                    }
                }
        }
    }

    /**
     * Checks the signed-in user's encryption key whenever a user is signed in
     * and the device is online. It only creates a key for an account that has
     * none; replacing an existing key always needs the user's confirmation.
     */
    private fun startEncryptionKeyBootstrap() {
        val signedInUid = authRepository.currentUser
            .map { it?.id }
            .distinctUntilChanged()

        // Sign-out or user switch: drop the in-memory state.
        appScope.launch {
            signedInUid
                .catch { Log.w("QEVIN_E2EE", "Key sign-out watcher failed", it) }
                .collect { uid -> if (uid == null) encryptionKeyRepository.clear() }
        }

        appScope.launch {
            combine(signedInUid, networkMonitor.isOnline) { uid, online ->
                if (online) uid else null
            }
                .distinctUntilChanged()
                .catch { Log.w("QEVIN_E2EE", "Key bootstrap failed", it) }
                .collectLatest { uid ->
                    if (uid != null) encryptionKeyRepository.ensureKeys(uid)
                }
        }
    }
}