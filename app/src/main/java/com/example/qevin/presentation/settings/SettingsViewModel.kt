package com.example.qevin.presentation.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.RecentSearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.example.qevin.domain.model.ThemeMode
import com.example.qevin.domain.repository.AppLockRepository
import com.example.qevin.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.StateFlow
import com.example.qevin.domain.repository.PrivacySettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val recentSearchRepository: RecentSearchRepository,
    private val themeRepository: ThemeRepository,
    private val privacySettings: PrivacySettingsRepository,
    private val appLock: AppLockRepository
) : ViewModel() {


    val themeMode: StateFlow<ThemeMode> = themeRepository.mode

    fun setThemeMode(mode: ThemeMode) = themeRepository.setMode(mode)

    val appLockEnabled: StateFlow<Boolean> = appLock.enabled

    fun setAppLock(enabled: Boolean) = appLock.setEnabled(enabled)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events: SharedFlow<String> = _events.asSharedFlow()



    //---------------
    @OptIn(ExperimentalCoroutinesApi::class)
    val readReceipts: StateFlow<Boolean> = authRepository.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) flowOf(true) else privacySettings.observeReadReceipts(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), true)

    fun toggleReadReceipts() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            privacySettings.setReadReceipts(uid, !privacySettings.readReceiptsEnabled(uid))
        }
    }
    //----
    @OptIn(ExperimentalCoroutinesApi::class)
    val onlineStatus: StateFlow<Boolean> = authRepository.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) flowOf(true) else privacySettings.observeOnlineStatus(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), true)

    fun toggleOnlineStatus() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            privacySettings.setOnlineStatus(uid, !privacySettings.onlineStatusEnabled(uid))
        }
    }
    //--

    /** Removes recent searches on this device for the signed-in user. */
    fun clearSearchHistory() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _events.tryEmit("You are signed out.")
                return@launch
            }
            try {
                recentSearchRepository.clear(uid)
                _events.tryEmit("Search history cleared.")
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w("QEVIN_SETTINGS", "Clear history failed: ${exception.javaClass.simpleName}")
                _events.tryEmit("Couldn't clear search history.")
            }
        }
    }
}