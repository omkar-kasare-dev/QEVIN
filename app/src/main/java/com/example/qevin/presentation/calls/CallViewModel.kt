package com.example.qevin.presentation.calls

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.CallSession
import com.example.qevin.domain.repository.CallSignalingRepository
import com.example.qevin.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.google.firebase.firestore.FirebaseFirestoreException

data class CallUi(val call: CallSession, val incoming: Boolean, val name: String)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CallViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val calls: CallSignalingRepository,
    private val profiles: ProfileRepository
) : ViewModel() {

    private val activeId = MutableStateFlow<String?>(null)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events = _events.asSharedFlow()
    private var starting = false

    val state: StateFlow<CallUi?> = auth.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid -> if (uid == null) flowOf(null) else observeFor(uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    private fun observeFor(uid: String): Flow<CallUi?> {
        val active = activeId.flatMapLatest { id ->
            if (id == null) flowOf(null) else calls.observe(id).onEach { call ->
                if (call == null || call.status == "ended" || call.status == "declined") {
                    activeId.value = null
                    _events.tryEmit(
                        if (call?.status == "declined") "Call declined." else "Call ended."
                    )
                }
            }.map { call -> call?.takeIf { it.status == "ringing" || it.status == "accepted" } }
        }

        return combine(active, calls.observeIncoming(uid)) { current, incoming ->
            current?.takeIf { it.callerId == uid || it.calleeId == uid } ?: incoming
        }
            .flatMapLatest { call ->
                if (call == null) {
                    flowOf(null)
                } else {
                    val incoming = call.calleeId == uid
                    val other = if (incoming) call.callerId else call.calleeId
                    profiles.observeParticipantProfiles(setOf(other))
                        .map { it[other]?.displayName.orEmpty() }
                        .onStart { emit("") }
                        .map { CallUi(call, incoming, it.ifBlank { "QEVIN user" }) }
                }
            }
            .catch {
                Log.w(TAG, "Call listener failed: ${it.javaClass.simpleName}")
                emit(null)
            }
    }

    fun startCall(conversationId: String) {
        if (starting || activeId.value != null) return
        starting = true
        viewModelScope.launch {
            try {
                val uid = auth.currentUser.first()?.id ?: return@launch
                val other = ConversationIds.otherParticipant(conversationId, uid)
                if (other == null) {
                    _events.tryEmit("Voice calls work in one-to-one chats only.")
                    return@launch
                }
                val id = calls.start(uid, other)
                activeId.value = id
                // Give up if nobody answers.
                launch {
                    delay(45_000L)
                    val call = calls.observe(id).first()
                    if (call?.status == "ringing") update(id, "ended")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = (e as? FirebaseFirestoreException)?.code?.name
                    ?: e.javaClass.simpleName
                Log.w(TAG, "Start failed: $reason")
                _events.tryEmit("Couldn't start the call.")
            } finally {
                starting = false
            }
        }
    }

    fun accept(callId: String) {
        activeId.value = callId
        update(callId, "accepted")
    }

    fun decline(callId: String) = update(callId, "declined")

    fun hangUp(callId: String) = update(callId, "ended")

    private fun update(callId: String, status: String) {
        viewModelScope.launch {
            try {
                calls.setStatus(callId, status)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Update failed: ${e.javaClass.simpleName}")
                _events.tryEmit("Couldn't update the call.")
            }
        }
    }

    private companion object {
        const val TAG = "QEVIN_CALL"
    }
}