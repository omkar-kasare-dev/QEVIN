package com.example.qevin.data.repository

import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import com.example.qevin.domain.repository.AppLockRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
/*
@Singleton
class AppLockRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : AppLockRepository {

    private val prefs = context.getSharedPreferences("qevin_app_lock", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _locked = MutableStateFlow(shouldProtect())
    override val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var backgroundedAt: Long? = null

    // If the phone's screen lock was removed, don't trap the person outside.
    private fun shouldProtect(): Boolean =
        _enabled.value &&
                context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    override fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        _enabled.value = enabled
    }

    override fun unlock() {
        backgroundedAt = null
        _locked.value = false
    }

    override fun onBackground() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    override fun onForeground() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (SystemClock.elapsedRealtime() - since >= GRACE_MS && shouldProtect()) {
            _locked.value = true
        }
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val GRACE_MS = 30_000L
    }
}

 */

@Singleton
class AppLockRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : AppLockRepository {

    private val prefs = context.getSharedPreferences("qevin_app_lock", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _locked = MutableStateFlow(shouldProtect())
    override val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private fun shouldProtect(): Boolean =
        _enabled.value &&
                context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    override fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("enabled", enabled).apply()
        _enabled.value = enabled
        // The person has just confirmed who they are.
        _locked.value = false
    }

    override fun unlock() {
        _locked.value = false
    }

    // Locking on the way out means old content isn't shown on return.
    override fun onBackground() {
        if (shouldProtect()) _locked.value = true
    }
}