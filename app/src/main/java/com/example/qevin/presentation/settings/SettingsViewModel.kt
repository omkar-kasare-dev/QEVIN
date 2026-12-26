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
import com.example.qevin.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val recentSearchRepository: RecentSearchRepository,
    private val themeRepository: ThemeRepository
) : ViewModel() {


    val themeMode: StateFlow<ThemeMode> = themeRepository.mode

    fun setThemeMode(mode: ThemeMode) = themeRepository.setMode(mode)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events: SharedFlow<String> = _events.asSharedFlow()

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