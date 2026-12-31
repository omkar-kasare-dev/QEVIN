package com.example.qevin.presentation.group

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.core.logging.logSafely
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.ConversationRepository
import com.example.qevin.domain.repository.GroupLimits
import com.example.qevin.domain.repository.GroupRepository
import com.example.qevin.domain.repository.ProfileRepository
import com.example.qevin.domain.repository.UserSearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import com.example.qevin.domain.crypto.MembersWithoutKeysException
import com.example.qevin.domain.repository.BlockRepository
import kotlinx.coroutines.flow.catch
data class AddMembersUiState(
    val contactsLoading: Boolean = true,
    val candidates: List<GroupMemberUi> = emptyList(),
    val isSearchMode: Boolean = false,
    val isSearching: Boolean = false,
    val searchFailed: Boolean = false,
    val selected: List<GroupMemberUi> = emptyList(),
    val isAdding: Boolean = false,
    // How many more people fit in the group.
    val slotsLeft: Int = 0
)

sealed interface AddMembersEvent {
    data object Added : AddMembersEvent
    data class Error(val message: String) : AddMembersEvent
}

@HiltViewModel
class AddMembersViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val conversationRepository: ConversationRepository,
    private val profileRepository: ProfileRepository,
    private val userSearchRepository: UserSearchRepository,
    private val groupRepository: GroupRepository,
    private val blockRepository: BlockRepository
) : ViewModel() {

    private val conversationId: String =
        savedStateHandle.get<String>("conversationId").orEmpty()

    private val _uiState = MutableStateFlow(AddMembersUiState())
    val uiState: StateFlow<AddMembersUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<AddMembersEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<AddMembersEvent> = _events.asSharedFlow()

    private var existingMembers: Set<String> = emptySet()

    private var myUid: String? = null
    private var contacts: List<GroupMemberUi> = emptyList()
    private var term: String = ""
    private var searchJob: Job? = null

    private var blockedUids: Set<String> = emptySet()

    init {
        watchBlocked()
        load()
    }

    // Keeps the hidden set current. If the list can't be read, nothing is hidden.
    private fun watchBlocked() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            blockRepository.observeBlocked(uid)
                .catch { Log.w(TAG, "Block list failed: ${it.javaClass.simpleName}") }
                .collect { blocked ->
                    blockedUids = blocked
                    _uiState.update { state ->
                        state.copy(selected = state.selected.filter { it.uid !in blocked })
                    }
                    if (_uiState.value.isSearchMode) {
                        _uiState.update { state ->
                            state.copy(candidates = state.candidates.filter { it.uid !in blocked })
                        }
                    } else {
                        publishLocalList()
                    }
                }
        }
    }

    private fun load() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null || conversationId.isBlank()) {
                _uiState.update { it.copy(contactsLoading = false) }
                return@launch
            }

            val group = try {
                conversationRepository.observeConversation(conversationId).first()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                logSafely(TAG, "Loading group failed", exception)
                null
            }

            if (group == null || group.type != ConversationType.GROUP) {
                _uiState.update { it.copy(contactsLoading = false) }
                _events.tryEmit(AddMembersEvent.Error("This group isn't available."))
                return@launch
            }

            existingMembers = group.participantIds.toSet()
            _uiState.update {
                it.copy(slotsLeft = (GroupLimits.MAX_PARTICIPANTS - existingMembers.size).coerceAtLeast(0))
            }

            val snapshot = try {
                withTimeoutOrNull(CONTACTS_TIMEOUT_MS) {
                    conversationRepository.observeConversations(uid)
                        .first { !it.isFromCache || it.conversations.isNotEmpty() }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                logSafely(TAG, "Loading contacts failed", exception)
                null
            }

            val uids = snapshot?.conversations.orEmpty()
                .filter { it.type == ConversationType.DIRECT }
                .flatMap { it.otherParticipantIds(uid) }
                .filter { it !in existingMembers }
                .distinct()

            val profiles = if (uids.isEmpty()) {
                emptyList()
            } else {
                profileRepository.getParticipantProfiles(uids).getOrDefault(emptyList())
            }

            contacts = profiles.map(::toUi).sortedBy { it.name.lowercase() }

            _uiState.update { it.copy(contactsLoading = false) }
            publishLocalList()
        }
    }

    fun onQueryChange(text: String) {
        term = text.trim().removePrefix("@").trim()
        searchJob?.cancel()

        if (term.length < MIN_SEARCH_LENGTH) {
            publishLocalList()
            return
        }

        _uiState.update {
            it.copy(isSearchMode = true, isSearching = true, searchFailed = false)
        }

        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)

            val uid = authRepository.currentUser.first()?.id ?: return@launch

            userSearchRepository.searchUsers(term, uid)
                .onSuccess { profiles ->
                    _uiState.update {
                        it.copy(
                            candidates = profiles
                                .filter { p -> p.uid !in existingMembers && p.uid !in blockedUids }
                                .map(::toUi),
                            isSearching = false,
                            searchFailed = false
                        )
                    }
                }
                .onFailure { error ->
                    logSafely(TAG, "User search failed", error)
                    _uiState.update {
                        it.copy(candidates = emptyList(), isSearching = false, searchFailed = true)
                    }
                }
        }
    }

    private fun publishLocalList() {
        val visible = contacts.filter { it.uid !in blockedUids }
        val filtered = if (term.isBlank()) {
            visible
        } else {
            visible.filter { it.name.contains(term, ignoreCase = true) }
        }

        _uiState.update {
            it.copy(
                candidates = filtered,
                isSearchMode = false,
                isSearching = false,
                searchFailed = false
            )
        }
    }

    fun toggle(member: GroupMemberUi) {
        val state = _uiState.value
        val current = state.selected

        if (current.any { it.uid == member.uid }) {
            _uiState.update { it.copy(selected = current.filterNot { m -> m.uid == member.uid }) }
            return
        }

        if (current.size >= state.slotsLeft) {
            _events.tryEmit(
                AddMembersEvent.Error(
                    "A group can have at most ${GroupLimits.MAX_PARTICIPANTS} people."
                )
            )
            return
        }

        _uiState.update { it.copy(selected = current + member) }
    }

    fun add() {
        val state = _uiState.value
        if (state.isAdding || state.selected.isEmpty()) return

        _uiState.update { it.copy(isAdding = true) }

        viewModelScope.launch {
            val actor = authRepository.currentUser.first()?.id
            if (actor == null) {
                _uiState.update { it.copy(isAdding = false) }
                _events.tryEmit(AddMembersEvent.Error("You are signed out."))
                return@launch
            }

            groupRepository
                .addMembers(conversationId, state.selected.map { it.uid }, actor)
                .onSuccess {
                    // Stays busy until navigation leaves the screen.
                    _events.tryEmit(AddMembersEvent.Added)
                }
                .onFailure { error ->
                    logSafely(TAG, "Add members failed", error)
                    _uiState.update { it.copy(isAdding = false) }
                    _events.tryEmit(
                        AddMembersEvent.Error(
                            if (error is MembersWithoutKeysException) {
                                val count = error.uids.size
                                if (count == 1) {
                                    "1 person you picked hasn't set up encryption yet. Ask them to open QEVIN, then try again."
                                } else {
                                    "$count people you picked haven't set up encryption yet. Ask them to open QEVIN, then try again."
                                }
                            } else {
                                "Couldn't add people. Check your connection."
                            }
                        )
                    )
                }
        }
    }

    private fun toUi(profile: ParticipantProfile): GroupMemberUi {
        val name = profile.displayName.takeIf { it.isNotBlank() }
            ?: profile.username?.takeIf { it.isNotBlank() }
            ?: "Unknown user"

        return GroupMemberUi(
            uid = profile.uid,
            name = name,
            initials = initialsOf(name),
            username = profile.username?.takeIf { it.isNotBlank() },
            photoUrl = profile.photoUrl
        )
    }

    private fun initialsOf(name: String): String =
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

    private companion object {
        const val TAG = "QEVIN_ADD_MEMBERS"
        const val MIN_SEARCH_LENGTH = 2
        const val DEBOUNCE_MS = 300L
        const val CONTACTS_TIMEOUT_MS = 4_000L
    }
}