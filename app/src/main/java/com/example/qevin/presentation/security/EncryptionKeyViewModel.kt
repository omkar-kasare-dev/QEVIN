package com.example.qevin.presentation.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.KeyFailure
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.model.ResetReason
import com.example.qevin.domain.model.RestoreResult
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.KeyBackupRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RestoreUiState(
    val isWorking: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class EncryptionKeyViewModel @Inject constructor(
    private val repository: EncryptionKeyRepository,
    private val backupRepository: KeyBackupRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    val status: StateFlow<KeyStatus> = repository.status

    private val dismissed = MutableStateFlow(false)

    private val _restore = MutableStateFlow(RestoreUiState())
    val restore: StateFlow<RestoreUiState> = _restore.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** Shown above the reset prompt, for example after restoring an older backup. */
    val notice: StateFlow<String?> = _notice.asStateFlow()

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
                if (status is KeyStatus.Ready) _notice.value = null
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

    fun clearRestoreError() {
        _restore.update { it.copy(error = null) }
    }

    fun restoreFromBackup(passphrase: String) {
        if (_restore.value.isWorking) return
        _restore.value = RestoreUiState(isWorking = true)

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _restore.value = RestoreUiState(error = "You are signed out.")
                return@launch
            }

            when (val result = backupRepository.restore(uid, passphrase.toCharArray())) {
                RestoreResult.Restored -> _restore.value = RestoreUiState()

                RestoreResult.RestoredButOutdated -> {
                    _notice.value = "Your backup is older than your current key, so messages " +
                            "sent since then can't be read. Create a new key to continue."
                    _restore.value = RestoreUiState()
                }

                RestoreResult.NoBackup ->
                    _restore.value = RestoreUiState(error = "No backup found for this account.")

                RestoreResult.WrongPassphrase ->
                    _restore.value = RestoreUiState(
                        error = "That password doesn't work, or the backup is damaged. Check it and try again."
                    )

                RestoreResult.NotAllowed ->
                    _restore.value = RestoreUiState(error = "This device already has a key.")

                is RestoreResult.Failed ->
                    _restore.value = RestoreUiState(
                        error = if (result.failure == KeyFailure.NETWORK) {
                            "Couldn't reach the server. Check your connection."
                        } else {
                            "Couldn't restore the backup."
                        }
                    )
            }
        }
    }
}