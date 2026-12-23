package com.example.qevin.presentation.conversation

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.BlockRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BlockUiState(
    // True only for a real direct chat.
    val available: Boolean = false,
    val isBlocked: Boolean = false,
    val isBusy: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BlockViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val blockRepository: BlockRepository
) : ViewModel() {

    private val conversationId: String =
        savedStateHandle.get<String>("conversationId").orEmpty()

    private val busy = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val blockedState: Flow<Pair<Boolean, Boolean>> = authRepository.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            val other = uid?.let { ConversationIds.otherParticipant(conversationId, it) }
            if (uid == null || other == null) {
                flowOf(false to false)
            } else {
                blockRepository.observeBlocked(uid)
                    .map { blocked -> true to (other in blocked) }
                    .catch { error ->
                        Log.w(TAG, "Block listener failed: ${error.javaClass.simpleName}")
                        emit(true to false)
                    }
            }
        }

    val uiState: StateFlow<BlockUiState> = combine(blockedState, busy) { (available, blocked), isBusy ->
        BlockUiState(available = available, isBlocked = blocked, isBusy = isBusy)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BlockUiState()
    )

    fun block() = change(block = true)

    fun unblock() = change(block = false)

    private fun change(block: Boolean) {
        if (busy.value) return
        busy.value = true

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            val other = uid?.let { ConversationIds.otherParticipant(conversationId, it) }
            if (uid == null || other == null) {
                busy.value = false
                return@launch
            }

            val result = if (block) {
                blockRepository.block(uid, other)
            } else {
                blockRepository.unblock(uid, other)
            }

            result.onFailure { error ->
                Log.w(TAG, "Block change failed: ${describe(error)}")
                _events.tryEmit(
                    when ((error as? FirebaseFirestoreException)?.code) {
                        FirebaseFirestoreException.Code.UNAVAILABLE,
                        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                            "You need a connection to do this."
                        else -> "Couldn't update this. Please try again."
                    }
                )
            }
            busy.value = false
        }
    }

    private fun describe(error: Throwable): String =
        if (error is FirebaseFirestoreException) {
            "Firestore ${error.code}"
        } else {
            error.javaClass.simpleName
        }

    private companion object {
        const val TAG = "QEVIN_BLOCK"
    }
}