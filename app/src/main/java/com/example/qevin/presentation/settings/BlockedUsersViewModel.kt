package com.example.qevin.presentation.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.BlockRepository
import com.example.qevin.domain.repository.ProfileRepository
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BlockedUserUi(
    val uid: String,
    val name: String,
    val initials: String,
    val username: String?,
    val photoUrl: String?
)

data class BlockedUsersUiState(
    val isLoading: Boolean = true,
    val users: List<BlockedUserUi> = emptyList(),
    val failed: Boolean = false,
    // People whose unblock is in progress.
    val unblocking: Set<String> = emptySet()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BlockedUsersViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val blockRepository: BlockRepository,
    private val profileRepository: ProfileRepository
) : ViewModel() {

    private class Loaded(val users: List<BlockedUserUi>, val failed: Boolean)

    private val busy = MutableStateFlow<Set<String>>(emptySet())

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val loaded: Flow<Loaded> = authRepository.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(Loaded(emptyList(), failed = false))
            } else {
                blockRepository.observeBlocked(uid)
                    .flatMapLatest { blocked -> withNames(blocked) }
                    .catch { error ->
                        Log.w(TAG, "Blocked list failed: ${error.javaClass.simpleName}")
                        emit(Loaded(emptyList(), failed = true))
                    }
            }
        }

    val uiState: StateFlow<BlockedUsersUiState> = combine(loaded, busy) { data, unblocking ->
        BlockedUsersUiState(
            isLoading = false,
            users = data.users,
            failed = data.failed,
            unblocking = unblocking
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BlockedUsersUiState()
    )

    // A person without a readable profile is still listed, so you can unblock them.
    private fun withNames(blocked: Set<String>): Flow<Loaded> {
        if (blocked.isEmpty()) return flowOf(Loaded(emptyList(), failed = false))

        return profileRepository.observeParticipantProfiles(blocked)
            .map { profiles -> Loaded(sorted(blocked.map { toUi(it, profiles[it]) }), false) }
            .catch { error ->
                Log.w(TAG, "Profiles failed: ${error.javaClass.simpleName}")
                emit(Loaded(sorted(blocked.map { toUi(it, null) }), false))
            }
    }

    fun unblock(otherUid: String) {
        if (otherUid in busy.value) return
        busy.update { it + otherUid }

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                busy.update { it - otherUid }
                return@launch
            }

            blockRepository.unblock(uid, otherUid).onFailure { error ->
                Log.w(TAG, "Unblock failed: ${describe(error)}")
                _events.tryEmit(
                    when ((error as? FirebaseFirestoreException)?.code) {
                        FirebaseFirestoreException.Code.UNAVAILABLE,
                        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                            "You need a connection to do this."
                        else -> "Couldn't unblock. Please try again."
                    }
                )
            }
            busy.update { it - otherUid }
        }
    }

    private fun sorted(users: List<BlockedUserUi>) =
        users.sortedWith(compareBy({ it.name.lowercase() }, { it.uid }))

    private fun toUi(uid: String, profile: ParticipantProfile?): BlockedUserUi {
        val username = profile?.username?.takeIf { it.isNotBlank() }
        val name = profile?.displayName?.takeIf { it.isNotBlank() }
            ?: username
            ?: "Unknown user"
        return BlockedUserUi(
            uid = uid,
            name = name,
            initials = initialsOf(name),
            username = username,
            photoUrl = profile?.photoUrl
        )
    }

    private fun initialsOf(name: String): String =
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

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