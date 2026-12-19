package com.example.qevin.presentation.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.BackupResult
import com.example.qevin.domain.model.KeyFailure
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.KeyBackupRepository
import com.example.qevin.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BackupPromptState(
    // The first dialog: why a backup matters.
    val showIntro: Boolean = false,
    // The second dialog: choosing the backup password.
    val showPassword: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    val savedJustNow: Boolean = false
)

/**
 * Offers a key backup once the user is signed in with working encryption and
 * has none yet. Never shows during registration (a profile must exist), asks
 * at most once per app launch, and backs off after "Not now".
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BackupPromptViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val keyRepository: EncryptionKeyRepository,
    private val profileRepository: ProfileRepository,
    private val backupRepository: KeyBackupRepository
) : ViewModel() {

    private val _state = MutableStateFlow(BackupPromptState())
    val state: StateFlow<BackupPromptState> = _state.asStateFlow()

    // The user whose backup was already checked in this run.
    private var checkedUid: String? = null

    init {
        viewModelScope.launch {
            authRepository.currentUser
                .map { it?.id }
                .distinctUntilChanged()
                .flatMapLatest { uid ->
                    if (uid == null) {
                        checkedUid = null
                        flowOf(null)
                    } else {
                        eligibleUid(uid)
                    }
                }
                .catch { /* nothing to prompt about */ }
                .collectLatest { uid ->
                    if (uid == null) {
                        if (!_state.value.isSaving) _state.value = BackupPromptState()
                    } else {
                        maybePrompt(uid)
                    }
                }
        }
    }

    /** Emits [uid] while encryption is ready and the profile exists (registration is done). */
    private fun eligibleUid(uid: String): Flow<String?> =
        combine(keyRepository.status, profileRepository.observeProfile(uid)) { status, profile ->
            status is KeyStatus.Ready && profile != null
        }
            .catch { emit(false) }
            .distinctUntilChanged()
            .map { eligible -> if (eligible) uid else null }

    private suspend fun maybePrompt(uid: String) {
        if (checkedUid == uid) return

        if (!backupRepository.isReminderDue(uid)) {
            checkedUid = uid
            return
        }

        // Lets sign-in and navigation settle before a dialog appears.
        delay(PROMPT_DELAY_MS)

        val summary = backupRepository.fetchSummary(uid)
        if (summary.isFailure) return // offline: try again at the next change

        checkedUid = uid
        if (summary.getOrNull() == null) {
            _state.update { it.copy(showIntro = true) }
        }
    }

    fun onSetUp() {
        _state.update { it.copy(showIntro = false, showPassword = true, error = null) }
    }

    fun onNotNow() {
        _state.value = BackupPromptState()
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            backupRepository.snoozeReminder(uid)
        }
    }

    fun onCancelPassword() {
        if (_state.value.isSaving) return
        _state.update { it.copy(showPassword = false, showIntro = true, error = null) }
    }

    fun save(passphrase: String, confirm: String) {
        if (_state.value.isSaving) return
        if (passphrase != confirm) {
            _state.update { it.copy(error = "The two passwords don't match.") }
            return
        }
        _state.update { it.copy(isSaving = true, error = null) }

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _state.update { it.copy(isSaving = false, error = "You are signed out.") }
                return@launch
            }

            when (val result = backupRepository.save(uid, passphrase.toCharArray())) {
                BackupResult.Saved ->
                    _state.value = BackupPromptState(savedJustNow = true)

                BackupResult.WeakPassphrase ->
                    _state.update {
                        it.copy(isSaving = false, error = "Please choose a longer, less repetitive password.")
                    }

                BackupResult.KeyNotReady ->
                    _state.update {
                        it.copy(isSaving = false, error = "Your encryption key isn't ready yet.")
                    }

                is BackupResult.Failed ->
                    _state.update {
                        it.copy(
                            isSaving = false,
                            error = if (result.failure == KeyFailure.NETWORK) {
                                "Couldn't reach the server. Check your connection."
                            } else {
                                "Couldn't save the backup."
                            }
                        )
                    }
            }
        }
    }

    fun consumeSaved() {
        _state.update { it.copy(savedJustNow = false) }
    }

    private companion object {
        const val PROMPT_DELAY_MS = 2_000L
    }
}