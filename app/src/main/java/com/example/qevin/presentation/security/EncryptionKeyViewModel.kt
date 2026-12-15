package com.example.qevin.presentation.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.model.ResetReason
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EncryptionKeyViewModel @Inject constructor(
    private val repository: EncryptionKeyRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    val status: StateFlow<KeyStatus> = repository.status

    private val dismissed = MutableStateFlow(false)

    /** Non-null while the reset confirmation should be on screen. */
    val resetPrompt: StateFlow<ResetReason?> =
        combine(repository.status, dismissed) { status, wasDismissed ->
            (status as? KeyStatus.ResetRequired)?.reason?.takeUnless { wasDismissed }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // A new situation (another user, a finished reset) may prompt again.
        viewModelScope.launch {
            repository.status.collect { status ->
                if (status !is KeyStatus.ResetRequired) dismissed.value = false
            }
        }
    }

    fun dismiss() {
        dismissed.value = true
    }

    fun confirmReset() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            repository.confirmReset(uid)
        }
    }
}