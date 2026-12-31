package com.example.qevin.presentation.group

import android.util.Log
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
import com.google.firebase.firestore.FirebaseFirestoreException
import com.example.qevin.domain.repository.BlockRepository
import kotlinx.coroutines.flow.catch
data class GroupMemberUi(
    val uid: String,
    val name: String,
    val initials: String,
    val username: String?,
    val photoUrl: String?
)

data class NewGroupUiState(
    val contactsLoading: Boolean = true,
    // What the list shows: your contacts, or search results.
    val candidates: List<GroupMemberUi> = emptyList(),
    val isSearchMode: Boolean = false,
    val isSearching: Boolean = false,
    val searchFailed: Boolean = false,
    val selected: List<GroupMemberUi> = emptyList(),
    val isCreating: Boolean = false
)

sealed interface NewGroupEvent {
    data class Created(val conversationId: String) : NewGroupEvent
    data class Error(val message: String) : NewGroupEvent
}

@HiltViewModel
class NewGroupViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val conversationRepository: ConversationRepository,
    private val profileRepository: ProfileRepository,
    private val userSearchRepository: UserSearchRepository,
    private val groupRepository: GroupRepository,
    private val blockRepository: BlockRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(NewGroupUiState())
    val uiState: StateFlow<NewGroupUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<NewGroupEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<NewGroupEvent> = _events.asSharedFlow()

    private var contacts: List<GroupMemberUi> = emptyList()
    private var term: String = ""
    private var searchJob: Job? = null
    private var blockedUids: Set<String> = emptySet()

    init {
        watchBlocked()
        loadContacts()
    }

    //---------------------------
    // Keeps the hidden set current. If the list can't be read, nothing is hidden.
    private fun watchBlocked() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            blockRepository.observeBlocked(uid)
                .catch { Log.w(TAG, "Block list failed: ${it.javaClass.simpleName}") }
                .collect { blocked ->
                    blockedUids = blocked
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

    // --------------------------------------------------
    // CONTACTS
    // --------------------------------------------------

    private fun loadContacts() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _uiState.update { it.copy(contactsLoading = false) }
                return@launch
            }

            val snapshot = try {
                // The first server answer, or the cache if it already has chats.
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
                .distinct()

            val profiles = if (uids.isEmpty()) {
                emptyList()
            } else {
                profileRepository.getParticipantProfiles(uids)
                    .getOrDefault(emptyList())
            }

            contacts = profiles
                .map(::toUi)
                .sortedBy { it.name.lowercase() }

            _uiState.update { it.copy(contactsLoading = false) }
            publishLocalList()
        }
    }

    // --------------------------------------------------
    // SEARCH
    // --------------------------------------------------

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
                                .filter { it.uid !in blockedUids }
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

    // --------------------------------------------------
    // SELECTION AND CREATION
    // --------------------------------------------------

    fun toggle(member: GroupMemberUi) {
        val current = _uiState.value.selected

        if (current.any { it.uid == member.uid }) {
            _uiState.update { it.copy(selected = current.filterNot { m -> m.uid == member.uid }) }
            return
        }

        if (current.size >= GroupLimits.MAX_PARTICIPANTS - 1) {
            _events.tryEmit(
                NewGroupEvent.Error("A group can have at most ${GroupLimits.MAX_PARTICIPANTS} people.")
            )
            return
        }

        _uiState.update { it.copy(selected = current + member) }
    }

    fun createGroup(name: String) {
        val state = _uiState.value
        if (state.isCreating) return

        if (name.isBlank()) {
            _events.tryEmit(NewGroupEvent.Error("Enter a group name."))
            return
        }
        if (state.selected.size < GroupLimits.MIN_OTHER_MEMBERS) {
            _events.tryEmit(
                NewGroupEvent.Error("Pick at least ${GroupLimits.MIN_OTHER_MEMBERS} people.")
            )
            return
        }

        _uiState.update { it.copy(isCreating = true) }

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _uiState.update { it.copy(isCreating = false) }
                _events.tryEmit(NewGroupEvent.Error("You are signed out."))
                return@launch
            }

            groupRepository
                .createGroup(name, uid, state.selected.map { it.uid })
                .onSuccess { id ->
                    // Stays in "creating" until navigation leaves the screen,
                    // so the button can't be tapped twice.
                    _events.tryEmit(NewGroupEvent.Created(id))
                }
                .onFailure { error ->
                    // Class name or Firestore code only: never names or uids.
                    Log.w(TAG, "Create group failed: ${describe(error)}")
                    _uiState.update { it.copy(isCreating = false) }
                    _events.tryEmit(NewGroupEvent.Error(createFailureMessage(error, state.selected)))
                }
        }
    }

    // --------------------------------------------------
    private fun createFailureMessage(
        error: Throwable,
        selected: List<GroupMemberUi>
    ): String {
        if (error is MembersWithoutKeysException) {
            return missingKeysMessage(error.uids, selected)
        }
        return when ((error as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "You seem to be offline. Check your connection and try again."
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "You can't create this group right now."
            else -> "Couldn't create the group. Please try again."
        }
    }

    private fun missingKeysMessage(uids: List<String>, selected: List<GroupMemberUi>): String {
        val names = uids.distinct().map { id ->
            (selected.firstOrNull { it.uid == id }?.name ?: "Someone").take(30)
        }
        val who = when (names.size) {
            0 -> "Some people"
            1 -> names[0]
            2 -> "${names[0]} and ${names[1]}"
            3 -> "${names[0]}, ${names[1]} and ${names[2]}"
            else -> "${names[0]}, ${names[1]} and ${names.size - 2} others"
        }
        val verb = if (names.size == 1) "hasn't" else "haven't"
        return "$who $verb set up encryption yet. " +
                "Ask them to open QEVIN, or remove them from the group."
    }

    private fun describe(error: Throwable): String =
        if (error is FirebaseFirestoreException) {
            "Firestore ${error.code}"
        } else {
            error.javaClass.simpleName
        }
    //-----------------------------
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
        const val TAG = "QEVIN_NEW_GROUP"
        const val MIN_SEARCH_LENGTH = 2
        const val DEBOUNCE_MS = 300L
        const val CONTACTS_TIMEOUT_MS = 4_000L
    }
}