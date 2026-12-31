package com.example.qevin.presentation.group

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.core.logging.logSafely
import com.example.qevin.domain.model.Conversation
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.ConversationRepository
import com.example.qevin.domain.repository.GroupLimits
import com.example.qevin.domain.repository.GroupRepository
import com.example.qevin.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
data class GroupMemberRowUi(
    val uid: String,
    val name: String,
    val initials: String,
    val username: String?,
    val photoUrl: String?,
    val isYou: Boolean,
    val isCreator: Boolean,
    val isAdmin: Boolean
)

data class GroupInfoUiState(
    val isLoading: Boolean = true,
    // The conversation is missing, is not a group, or you are no longer in it.
    val unavailable: Boolean = false,
    val name: String = "",
    val memberCount: Int = 0,
    val members: List<GroupMemberRowUi> = emptyList(),
    val canRename: Boolean = false,
    // You are an admin: you can promote and remove members.
    val canManage: Boolean = false,
    val isBusy: Boolean = false
)

sealed interface GroupInfoEvent {
    data object Left : GroupInfoEvent
    data class Error(val message: String) : GroupInfoEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupInfoViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val conversationRepository: ConversationRepository,
    private val profileRepository: ProfileRepository,
    private val groupRepository: GroupRepository
) : ViewModel() {

    private val conversationId: String =
        savedStateHandle.get<String>("conversationId").orEmpty()

    private val myUid = MutableStateFlow<String?>(null)
    private val conversation = MutableStateFlow<Conversation?>(null)
    private val loading = MutableStateFlow(true)
    private val busy = MutableStateFlow(false)
    private val profiles = MutableStateFlow<Map<String, ParticipantProfile>>(emptyMap())
    private val watchedUids = MutableStateFlow<Set<String>>(emptySet())

    // While leaving, the listener is expected to fail (we lose read access).
    private var leaving = false

    private val _events = MutableSharedFlow<GroupInfoEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<GroupInfoEvent> = _events.asSharedFlow()

    val uiState: StateFlow<GroupInfoUiState> = combine(
        myUid, conversation, profiles, busy, loading
    ) { uid, group, profileMap, isBusy, isLoading ->
        build(uid, group, profileMap, isBusy, isLoading)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = GroupInfoUiState()
    )

    init {
        observe()

        // Keeps member names current. Lives as long as this screen's ViewModel.
        viewModelScope.launch {
            watchedUids
                .flatMapLatest { uids ->
                    if (uids.isEmpty()) {
                        emptyFlow()
                    } else {
                        profileRepository.observeParticipantProfiles(uids)
                            .catch { error ->
                                if (!leaving) logSafely(TAG, "Member profile listener failed", error)
                            }
                    }
                }
                .collect { fetched -> profiles.update { it + fetched } }
        }
    }

    private fun observe() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            myUid.value = uid

            if (uid == null || conversationId.isBlank()) {
                loading.value = false
                return@launch
            }

            conversationRepository.observeConversation(conversationId)
                .catch { error ->
                    if (!leaving) logSafely(TAG, "Group listener failed", error)
                    conversation.value = null
                    loading.value = false
                }
                .collect { group ->
                    conversation.value = group
                    loading.value = false
                    if (group != null) loadProfiles(group)
                }
        }
    }

    private fun loadProfiles(group: Conversation) {
        watchedUids.update { it + group.participantIds }
    }

    fun rename(newName: String) {
        val name = newName.trim()

        if (name.isEmpty()) {
            _events.tryEmit(GroupInfoEvent.Error("Enter a group name."))
            return
        }
        if (name.length > GroupLimits.MAX_NAME_LENGTH) {
            _events.tryEmit(GroupInfoEvent.Error("Group name is too long."))
            return
        }
        if (busy.value || name == conversation.value?.name) return

        busy.value = true

        viewModelScope.launch {
            groupRepository.renameGroup(conversationId, name)
                .onFailure { error ->
                    logSafely(TAG, "Rename failed", error)
                    _events.tryEmit(
                        GroupInfoEvent.Error("Couldn't rename the group. Check your connection.")
                    )
                }
            busy.value = false
        }
    }

    fun leave() {
        val uid = myUid.value ?: return
        if (busy.value) return

        busy.value = true
        leaving = true

        viewModelScope.launch {
            groupRepository.leaveGroup(conversationId, uid)
                .onSuccess {
                    // Stays busy until navigation leaves the screen.
                    _events.tryEmit(GroupInfoEvent.Left)
                }
                .onFailure { error ->
                    logSafely(TAG, "Leave failed", error)
                    leaving = false
                    busy.value = false
                    _events.tryEmit(
                        GroupInfoEvent.Error("Couldn't leave the group. Check your connection.")
                    )
                }
        }
    }

    fun makeAdmin(memberUid: String) {
        val uid = myUid.value ?: return
        if (busy.value) return
        busy.value = true

        viewModelScope.launch {
            groupRepository.makeAdmin(conversationId, memberUid, uid)
                .onFailure { error ->
                    logSafely(TAG, "Make admin failed", error)
                    _events.tryEmit(
                        GroupInfoEvent.Error("Couldn't make this person an admin. Check your connection.")
                    )
                }
            busy.value = false
        }
    }

    fun removeMember(memberUid: String) {
        val uid = myUid.value ?: return
        if (busy.value) return
        busy.value = true

        viewModelScope.launch {
            groupRepository.removeMember(conversationId, memberUid, uid)
                .onFailure { error ->
                    logSafely(TAG, "Remove member failed", error)
                    _events.tryEmit(
                        GroupInfoEvent.Error("Couldn't remove this person. Check your connection.")
                    )
                }
            busy.value = false
        }
    }

    private fun build(
        uid: String?,
        group: Conversation?,
        profileMap: Map<String, ParticipantProfile>,
        isBusy: Boolean,
        isLoading: Boolean
    ): GroupInfoUiState {

        if (isLoading) return GroupInfoUiState(isLoading = true)

        if (uid == null || group == null ||
            group.type != ConversationType.GROUP ||
            uid !in group.participantIds
        ) {
            return GroupInfoUiState(isLoading = false, unavailable = true, isBusy = isBusy)
        }

        val members = group.participantIds
            .map { memberUid ->
                val profile = profileMap[memberUid]
                val name = profile?.displayName?.takeIf { it.isNotBlank() }
                    ?: profile?.username?.takeIf { it.isNotBlank() }
                    ?: "Unknown user"

                GroupMemberRowUi(
                    uid = memberUid,
                    name = name,
                    initials = initialsOf(name),
                    username = profile?.username?.takeIf { it.isNotBlank() },
                    photoUrl = profile?.photoUrl,
                    isYou = memberUid == uid,
                    isCreator = memberUid == group.createdBy,
                    isAdmin = group.isAdmin(memberUid)
                )
            }
            .sortedWith(
                compareByDescending<GroupMemberRowUi> { it.isYou }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.uid }
            )

        return GroupInfoUiState(
            isLoading = false,
            name = group.name ?: "Group",
            memberCount = group.participantIds.size,
            members = members,
            canRename = group.isAdmin(uid),
            canManage = group.isAdmin(uid),
            isBusy = isBusy
        )
    }

    private fun initialsOf(name: String): String =
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

    private companion object {
        const val TAG = "QEVIN_GROUP_INFO"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}