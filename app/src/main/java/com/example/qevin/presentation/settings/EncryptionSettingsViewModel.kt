package com.example.qevin.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.BackupResult
import com.example.qevin.domain.model.KeyFailure
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.KeyBackupRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class BackupStatus { CHECKING, NONE, UP_TO_DATE, OUT_OF_DATE, UNAVAILABLE }

data class BackupUiState(
    val status: BackupStatus = BackupStatus.CHECKING,
    val isSaving: Boolean = false,
    val error: String? = null,
    val savedJustNow: Boolean = false,
    // QEVIN updates the backup by itself after key changes.
    val autoUpdates: Boolean = false
)

@HiltViewModel
class EncryptionSettingsViewModel @Inject constructor(
    private val repository: EncryptionKeyRepository,
    private val backupRepository: KeyBackupRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    val status: StateFlow<KeyStatus> = repository.status

    private data class Summary(
        val loaded: Boolean = false,
        val failed: Boolean = false,
        val fingerprint: String? = null
    )

    private data class Action(
        val isSaving: Boolean = false,
        val error: String? = null,
        val saved: Boolean = false
    )

    private val summary = MutableStateFlow(Summary())
    private val action = MutableStateFlow(Action())
    private val auto = MutableStateFlow(false)

    val backup: StateFlow<BackupUiState> = combine(
        summary, repository.status, action, auto
    ) { s, key, a, isAuto ->
        val state = when {
            s.failed -> BackupStatus.UNAVAILABLE
            !s.loaded -> BackupStatus.CHECKING
            s.fingerprint == null -> BackupStatus.NONE
            key is KeyStatus.Idle || key is KeyStatus.Working -> BackupStatus.CHECKING
            key is KeyStatus.Ready && key.fingerprint == s.fingerprint -> BackupStatus.UP_TO_DATE
            else -> BackupStatus.OUT_OF_DATE
        }
        BackupUiState(state, a.isSaving, a.error, a.saved, isAuto)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupUiState())

    init {
        // The backup or the automatic-update setting changed (also in the background).
        viewModelScope.launch {
            backupRepository.revision.drop(1).collect { refresh() }
        }
    }

    /** Reads the stored backup's summary and the automatic-update setting. */
    fun refresh() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            auto.value = backupRepository.isAutoUpdateEnabled(uid)
            backupRepository.fetchSummary(uid)
                .onSuccess { found ->
                    summary.value = Summary(loaded = true, fingerprint = found?.fingerprint)
                }
                .onFailure { summary.value = Summary(loaded = true, failed = true) }
        }
    }

    fun saveBackup(passphrase: String, confirm: String) {
        if (action.value.isSaving) return
        if (passphrase != confirm) {
            action.update { it.copy(error = "The two passwords don't match.") }
            return
        }
        action.value = Action(isSaving = true)

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                action.value = Action(error = "You are signed out.")
                return@launch
            }

            when (val result = backupRepository.save(uid, passphrase.toCharArray())) {
                BackupResult.Saved -> action.value = Action(saved = true)
                BackupResult.WeakPassphrase ->
                    action.value = Action(error = "Please choose a longer, less repetitive password.")
                BackupResult.KeyNotReady ->
                    action.value = Action(error = "Your encryption key isn't ready yet.")
                is BackupResult.Failed ->
                    action.value = Action(
                        error = if (result.failure == KeyFailure.NETWORK) {
                            "Couldn't reach the server. Check your connection."
                        } else {
                            "Couldn't save the backup."
                        }
                    )
            }
        }
    }

    fun turnOffAutomaticUpdates() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            backupRepository.disableAutoUpdate(uid)
        }
    }

    fun consumeSaved() {
        action.update { it.copy(saved = false) }
    }

    fun clearError() {
        action.update { it.copy(error = null) }
    }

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