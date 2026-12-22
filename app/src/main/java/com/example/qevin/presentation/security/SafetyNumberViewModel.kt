package com.example.qevin.presentation.security

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.SafetyNumberResult
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.SafetyNumberRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SafetyNumberUiState {
    data object Loading : SafetyNumberUiState
    data class Content(val digits: String, val isVerified: Boolean) : SafetyNumberUiState
    data class Problem(val message: String, val canRetry: Boolean) : SafetyNumberUiState
}

@HiltViewModel
class SafetyNumberViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val safetyNumberRepository: SafetyNumberRepository
) : ViewModel() {

    private val conversationId: String =
        savedStateHandle.get<String>("conversationId").orEmpty()

    private val _uiState = MutableStateFlow<SafetyNumberUiState>(SafetyNumberUiState.Loading)
    val uiState: StateFlow<SafetyNumberUiState> = _uiState.asStateFlow()

    /** Reads the keys again every time the dialog opens. */
    fun load() {
        _uiState.value = SafetyNumberUiState.Loading
        viewModelScope.launch {
            val ids = ids()
            if (ids == null) {
                _uiState.value = SafetyNumberUiState.Problem(
                    "This number is only available in chats with one person.", canRetry = false
                )
                return@launch
            }
            _uiState.value = when (val result = safetyNumberRepository.load(ids.first, ids.second)) {
                is SafetyNumberResult.Ready ->
                    SafetyNumberUiState.Content(result.digits, result.isVerified)
                SafetyNumberResult.NotAvailable -> SafetyNumberUiState.Problem(
                    "This number is only available in chats with one person.", canRetry = false
                )
                SafetyNumberResult.EncryptionNotReady -> SafetyNumberUiState.Problem(
                    "Encryption isn't ready on this phone yet. Try again in a moment.", canRetry = true
                )
                SafetyNumberResult.ContactHasNoKey -> SafetyNumberUiState.Problem(
                    "They haven't set up encryption yet. Ask them to open QEVIN.", canRetry = true
                )
                SafetyNumberResult.ContactKeyInvalid -> SafetyNumberUiState.Problem(
                    "Their encryption key can't be used. Ask them to reset encryption in Settings.",
                    canRetry = true
                )
                SafetyNumberResult.NetworkError -> SafetyNumberUiState.Problem(
                    "You need a connection to check this.", canRetry = true
                )
                SafetyNumberResult.Failed -> SafetyNumberUiState.Problem(
                    "Something went wrong. Please try again.", canRetry = true
                )
            }
        }
    }

    /** Only reachable from the "They match" button, after the user compared the numbers. */
    fun confirmMatch() {
        val shown = _uiState.value as? SafetyNumberUiState.Content ?: return
        viewModelScope.launch {
            val ids = ids() ?: return@launch
            safetyNumberRepository.markVerified(ids.first, ids.second, shown.digits)
            _uiState.value = shown.copy(isVerified = true)
        }
    }

    fun removeVerified() {
        val shown = _uiState.value as? SafetyNumberUiState.Content ?: return
        viewModelScope.launch {
            val ids = ids() ?: return@launch
            safetyNumberRepository.clearVerified(ids.first, ids.second)
            _uiState.value = shown.copy(isVerified = false)
        }
    }

    // (my uid, other uid), or null when this is not a real direct chat.
    private suspend fun ids(): Pair<String, String>? {
        val uid = authRepository.currentUser.first()?.id ?: return null
        val other = ConversationIds.otherParticipant(conversationId, uid) ?: return null
        return uid to other
    }
}