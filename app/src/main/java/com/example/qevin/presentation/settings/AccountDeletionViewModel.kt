package com.example.qevin.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.DeletionFailure
import com.example.qevin.domain.model.DeletionResult
import com.example.qevin.domain.model.DeletionStep
import com.example.qevin.domain.model.PasswordCheck
import com.example.qevin.domain.repository.AccountDeletionRepository
import com.example.qevin.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DeleteStage { HIDDEN, EXPLAIN, CONFIRM, CHECKING, RUNNING, FAILED, RESUME }

data class DeleteAccountUiState(
    val stage: DeleteStage = DeleteStage.HIDDEN,
    val step: DeletionStep? = null,
    val message: String? = null,
    // The "type DELETE" part was already done: only the password is asked.
    val passwordOnly: Boolean = false,
    val canRetry: Boolean = true
)

@HiltViewModel
class AccountDeletionViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val deletion: AccountDeletionRepository
) : ViewModel() {

    private val _state = MutableStateFlow(DeleteAccountUiState())
    val state: StateFlow<DeleteAccountUiState> = _state.asStateFlow()

    private val _done = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val done: SharedFlow<Unit> = _done.asSharedFlow()

    private var stepJob: Job? = null
    private var watching = false

    /** Settings row tapped. */
    fun open() {
        viewModelScope.launch {
            val uid = currentUid() ?: return@launch
            _state.value = if (deletion.pending.value == uid) {
                DeleteAccountUiState(stage = DeleteStage.RESUME)
            } else {
                DeleteAccountUiState(stage = DeleteStage.EXPLAIN)
            }
        }
    }

    /**
     * Only the app-wide host calls this. Offers to finish an unfinished
     * deletion when the account it belongs to is signed in (at launch, or when
     * that account signs in later).
     */
    fun checkResume() {
        if (watching) return
        watching = true
        viewModelScope.launch {
            authRepository.currentUser
                .map { it?.id }
                .distinctUntilChanged()
                .collect { uid ->
                    if (uid != null &&
                        deletion.pending.value == uid &&
                        deletion.step.value == null &&
                        _state.value.stage == DeleteStage.HIDDEN
                    ) {
                        _state.value = DeleteAccountUiState(stage = DeleteStage.RESUME)
                    }
                }
        }
    }

    fun continueFromExplain() {
        _state.value = DeleteAccountUiState(stage = DeleteStage.CONFIRM)
    }

    fun submit(typed: String, password: String) {
        val current = _state.value
        if (current.stage != DeleteStage.CONFIRM) return

        if (!current.passwordOnly && !typed.trim().equals(CONFIRM_WORD, ignoreCase = true)) {
            _state.update { it.copy(message = "Type $CONFIRM_WORD in capital letters to continue.") }
            return
        }
        if (password.isEmpty()) {
            _state.update { it.copy(message = "Enter your password.") }
            return
        }

        _state.update { it.copy(stage = DeleteStage.CHECKING, message = null) }

        viewModelScope.launch {
            when (deletion.verifyPassword(password)) {
                PasswordCheck.Ok -> run()
                PasswordCheck.WrongPassword -> backToConfirm("That password isn't right.")
                PasswordCheck.NoPassword -> backToConfirm(
                    "This account has no password, so it can't be deleted here. " +
                            "Contact support and we will help."
                )
                PasswordCheck.Offline -> backToConfirm(
                    "You need a connection to delete your account."
                )
                PasswordCheck.TooManyAttempts -> backToConfirm(
                    "Too many attempts. Please wait a few minutes and try again."
                )
                PasswordCheck.Failed -> backToConfirm("Couldn't check your password. Please try again.")
            }
        }
    }

    /** "Finish deleting" in the resume dialog. */
    fun finishResume() = run()

    fun retry() {
        val current = _state.value
        if (current.stage != DeleteStage.FAILED) return
        if (current.passwordOnly) {
            _state.value = DeleteAccountUiState(stage = DeleteStage.CONFIRM, passwordOnly = true)
        } else {
            run()
        }
    }

    fun keepAccount() {
        if (deletion.step.value != null) return
        deletion.pending.value?.let { deletion.cancel(it) }
        _state.value = DeleteAccountUiState()
    }

    fun dismiss() {
        if (_state.value.stage == DeleteStage.RUNNING || _state.value.stage == DeleteStage.CHECKING) return
        _state.value = DeleteAccountUiState()
    }

    // --------------------------------------------------

    private fun run() {
        if (_state.value.stage == DeleteStage.RUNNING) return
        _state.value = DeleteAccountUiState(stage = DeleteStage.RUNNING)

        stepJob?.cancel()
        stepJob = viewModelScope.launch {
            deletion.step.collect { step ->
                _state.update { if (it.stage == DeleteStage.RUNNING) it.copy(step = step) else it }
            }
        }

        viewModelScope.launch {
            val uid = currentUid()
            if (uid == null) {
                stepJob?.cancel()
                _state.value = failed(
                    DeletionStep.STOPPING_SENDS, DeletionFailure.NOT_SIGNED_IN
                )
                return@launch
            }

            val result = deletion.delete(uid)
            stepJob?.cancel()

            when (result) {
                DeletionResult.Done -> {
                    _state.value = DeleteAccountUiState()
                    _done.tryEmit(Unit)
                }
                is DeletionResult.Failed -> _state.value = failed(result.step, result.reason)
            }
        }
    }

    private fun failed(step: DeletionStep, reason: DeletionFailure): DeleteAccountUiState {
        val partial = step == DeletionStep.REMOVING_ONLINE_DATA ||
                step == DeletionStep.REMOVING_ACCOUNT
        val extra = if (partial) {
            " Some of your data may already be removed, so please finish the deletion."
        } else {
            ""
        }
        return when (reason) {
            DeletionFailure.OFFLINE -> DeleteAccountUiState(
                stage = DeleteStage.FAILED,
                message = "You need a connection. Check it and try again.$extra"
            )
            DeletionFailure.PERMISSION -> DeleteAccountUiState(
                stage = DeleteStage.FAILED,
                message = "The server refused part of the cleanup. Try again. " +
                        "If it keeps happening, contact support.$extra"
            )
            DeletionFailure.REQUIRES_RECENT_LOGIN -> DeleteAccountUiState(
                stage = DeleteStage.FAILED,
                message = "For your safety, enter your password again to finish.",
                passwordOnly = true
            )
            DeletionFailure.NOT_SIGNED_IN -> DeleteAccountUiState(
                stage = DeleteStage.FAILED,
                message = "You're signed out. Sign in again to finish deleting your account.",
                canRetry = false
            )
            DeletionFailure.BUSY -> DeleteAccountUiState(
                stage = DeleteStage.FAILED,
                message = "Another account deletion is unfinished on this phone.",
                canRetry = false
            )
            DeletionFailure.UNKNOWN -> DeleteAccountUiState(
                stage = DeleteStage.FAILED,
                message = "Something went wrong. Try again.$extra"
            )
        }
    }

    private fun backToConfirm(message: String) {
        _state.update { it.copy(stage = DeleteStage.CONFIRM, message = message) }
    }

    private suspend fun currentUid(): String? = authRepository.currentUser.first()?.id

    private companion object {
        const val CONFIRM_WORD = "DELETE"
    }
}