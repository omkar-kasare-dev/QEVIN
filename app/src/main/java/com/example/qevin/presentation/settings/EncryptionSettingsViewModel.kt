package com.example.qevin.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EncryptionSettingsViewModel @Inject constructor(
    private val repository: EncryptionKeyRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    val status: StateFlow<KeyStatus> = repository.status

    /** Checks the key again after a temporary failure. */
    fun retry() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            repository.ensureKeys(uid)
        }
    }

    /** Call only after the user confirmed. */
    fun reset() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            repository.confirmReset(uid)
        }
    }
}