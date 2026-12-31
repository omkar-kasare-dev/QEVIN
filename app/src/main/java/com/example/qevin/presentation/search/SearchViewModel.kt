package com.example.qevin.presentation.search

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.qevin.core.logging.logSafely
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.DeviceContact
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.ContactSyncRepository
import com.example.qevin.domain.repository.UserSearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.example.qevin.domain.repository.RecentSearchRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.example.qevin.domain.model.Conversation
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.repository.ConversationRepository
import com.example.qevin.domain.repository.ProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import com.example.qevin.domain.model.MessageSearchHit
import com.example.qevin.domain.repository.HiddenMessageRepository
import com.example.qevin.domain.repository.MessageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.mapLatest
import com.example.qevin.domain.repository.BlockRepository
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val contactSyncRepository: ContactSyncRepository,
    private val userSearchRepository: UserSearchRepository,
    private val recentSearchRepository: RecentSearchRepository,
    private val conversationRepository: ConversationRepository,
    private val profileRepository: ProfileRepository,
    private val messageRepository: MessageRepository,
    private val hiddenMessageRepository: HiddenMessageRepository,
    private val blockRepository: BlockRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()


    // Separate from uiState: a contact sync resets uiState and must not wipe these.
    private val _people = MutableStateFlow(PeopleSearchUiState())
    val people: StateFlow<PeopleSearchUiState> = _people.asStateFlow()

    private var syncJob: Job? = null
    private var peopleJob: Job? = null

    // --------------------------------------------------
    // CHAT SEARCH (names only; messages are encrypted)
    // --------------------------------------------------

    private val searchTerm = MutableStateFlow("")

    //------
    // Direct chats with people you blocked. Hidden from every search section.
    val blockedChatIds: StateFlow<Set<String>> = authRepository.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(emptySet())
            } else {
                blockRepository.observeBlocked(uid)
                    .map { blocked ->
                        blocked.mapNotNull { other ->
                            runCatching { ConversationIds.direct(uid, other) }.getOrNull()
                        }.toSet()
                    }
                    .catch { emit(emptySet()) }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptySet()
        )

    // Listens to your chats only while a search of 2+ characters is active.
    private val chatIndex: Flow<List<ChatResultUi>> = searchTerm
        .map { it.length >= MIN_SEARCH_LENGTH }
        .distinctUntilChanged()
        .flatMapLatest { active ->
            if (!active) {
                flowOf(emptyList())
            } else {
                authRepository.currentUser
                    .map { it?.id }
                    .distinctUntilChanged()
                    .flatMapLatest { uid ->
                        if (uid == null) flowOf(emptyList()) else observeChatIndex(uid)
                    }
            }
        }

    //-------------------
    // One shared chat listener for both chat search and message search.
    // One shared chat listener for both chat search and message search,
    // without chats with people you blocked.
    private val chatIndexState: StateFlow<List<ChatResultUi>> =
        combine(chatIndex, blockedChatIds) { index, blocked ->
            index.filter { it.conversationId !in blocked }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )
    //------------------


    val chats: StateFlow<List<ChatResultUi>> = combine(chatIndexState, searchTerm){ index, term ->
        if (term.length < MIN_SEARCH_LENGTH) {
            emptyList()
        } else {
            val needle = term.lowercase()
            index.filter { it.searchText.contains(needle) }
                .sortedByDescending { it.lastActivityAt }
                .take(MAX_CHAT_RESULTS)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    //-----------------
    // --------------------------------------------------
    // MESSAGE SEARCH (decrypted text already in memory)
    // --------------------------------------------------

    val messageHits: StateFlow<List<MessageHitUi>> =
        combine(chatIndexState, searchTerm) { index, term -> index to term }
            .mapLatest { (index, term) ->
                if (term.length < MIN_MESSAGE_SEARCH_LENGTH || index.isEmpty()) {
                    emptyList<MessageHitUi>()
                } else {
                    delay(MESSAGE_DEBOUNCE_MS)
                    findMessages(term, index)
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = emptyList()
            )

    private suspend fun findMessages(
        term: String,
        index: List<ChatResultUi>
    ): List<MessageHitUi> {
        val uid = authRepository.currentUser.first()?.id ?: return emptyList()
        val chatById = index.associateBy { it.conversationId }

        val raw: List<MessageSearchHit> =
            messageRepository.searchLoadedMessages(uid, term, RAW_MESSAGE_LIMIT)
                .filter { it.conversationId in chatById }

        // "Delete for me" messages must not show up here.
        val hiddenByChat = raw.map { it.conversationId }.distinct().associateWith { chatId ->
            val hidden: Collection<String> = try {
                hiddenMessageRepository.observeHidden(uid, chatId).first()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                emptySet()
            }
            hidden
        }

        return raw
            .filter { hit -> hit.messageId !in hiddenByChat[hit.conversationId].orEmpty() }
            .take(MAX_MESSAGE_RESULTS)
            .mapNotNull { hit ->
                val chat = chatById[hit.conversationId] ?: return@mapNotNull null
                val prefix = if (hit.senderId == uid) "You: " else ""
                MessageHitUi(
                    key = "msg_${hit.conversationId}_${hit.messageId}",
                    chat = chat.copy(subtitle = prefix + snippet(hit.text, term))
                )
            }
    }

    private fun snippet(text: String, term: String): String {
        val flat = text.replace('\n', ' ').trim()
        val at = flat.indexOf(term, ignoreCase = true)
        if (at < 0) return flat.take(80)

        val start = (at - 20).coerceAtLeast(0)
        val end = (at + term.length + 50).coerceAtMost(flat.length)
        return (if (start > 0) "…" else "") +
                flat.substring(start, end) +
                (if (end < flat.length) "…" else "")
    }
    //----------------------

    private fun observeChatIndex(uid: String): Flow<List<ChatResultUi>> =
        conversationRepository.observeConversations(uid)
            .flatMapLatest { snapshot ->
                val others = snapshot.conversations
                    .filter { it.type == ConversationType.DIRECT }
                    .flatMap { it.otherParticipantIds(uid) }
                    .toSet()

                val profiles: Flow<Map<String, ParticipantProfile>> =
                    if (others.isEmpty()) {
                        flowOf(emptyMap())
                    } else {
                        profileRepository.observeParticipantProfiles(others)
                            .catch { emit(emptyMap()) }
                    }

                profiles.map { byUid -> buildChatIndex(uid, snapshot.conversations, byUid) }
            }
            .catch { error ->
                Log.w(TAG, "Chat search failed: ${error.javaClass.simpleName}")
                emit(emptyList())
            }

    private fun buildChatIndex(
        uid: String,
        conversations: List<Conversation>,
        profiles: Map<String, ParticipantProfile>
    ): List<ChatResultUi> = conversations.mapNotNull { conversation ->
        if (conversation.type == ConversationType.GROUP) {
            val name = conversation.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            ChatResultUi(
                conversationId = conversation.id,
                name = name,
                initials = initialsOf(name),
                subtitle = "${conversation.participantIds.size} members",
                photoUrl = conversation.photoUrl?.takeIf { it.startsWith("http") },
                isGroup = true,
                lastActivityAt = conversation.lastActivityAt,
                searchText = name.lowercase()
            )
        } else {
            val otherUid = conversation.otherParticipantIds(uid).firstOrNull()
                ?: return@mapNotNull null
            val profile = profiles[otherUid] ?: return@mapNotNull null
            val username = profile.username?.takeIf { it.isNotBlank() }
            val name = profile.displayName.takeIf { it.isNotBlank() }
                ?: username
                ?: return@mapNotNull null
            ChatResultUi(
                conversationId = conversation.id,
                name = name,
                initials = initialsOf(name),
                subtitle = username?.let { "@$it" },
                photoUrl = profile.photoUrl,
                isGroup = false,
                lastActivityAt = conversation.lastActivityAt,
                searchText = (name + " " + (username ?: "")).lowercase()
            )
        }
    }



    // --------------------------------------------------
    // RECENT SEARCHES
    // --------------------------------------------------

    val recent: StateFlow<List<String>> = authRepository.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) flowOf(emptyList()) else recentSearchRepository.observe(uid)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    /** Call when the user opens a result. Phone-number-like text is never saved. */
    fun rememberSearch(text: String) {
        val term = text.trim()
        if (term.length < MIN_SEARCH_LENGTH) return
        if (term.count { it.isDigit() } >= 7) return

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            recentSearchRepository.add(uid, term)
        }
    }

    fun removeRecent(term: String) {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            recentSearchRepository.remove(uid, term)
        }
    }

    fun clearRecent() {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id ?: return@launch
            recentSearchRepository.clear(uid)
        }
    }
    // --------------------------------------------------
    // PEOPLE SEARCH
    // --------------------------------------------------

    /** Call whenever the search box changes. Waits for a pause in typing. */
    fun onQueryChange(text: String) {
        searchTerm.value = text.trim().removePrefix("@").trim()
        val term = text.trim().removePrefix("@").trim()
        peopleJob?.cancel()

        if (term.length < MIN_SEARCH_LENGTH) {
            _people.value = PeopleSearchUiState()
            return
        }

        _people.update { it.copy(status = PeopleStatus.SEARCHING) }

        peopleJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)

            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _people.value = PeopleSearchUiState(status = PeopleStatus.FAILED)
                return@launch
            }

            userSearchRepository.searchUsers(term, uid)
                .onSuccess { profiles ->
                    _people.value = PeopleSearchUiState(
                        status = PeopleStatus.DONE,
                        results = profiles.mapNotNull { toPerson(uid, it) }
                    )
                }
                .onFailure { error ->
                    // Class name only: never the search text.
                    Log.w(TAG, "People search failed: ${error.javaClass.simpleName}")
                    _people.value = PeopleSearchUiState(status = PeopleStatus.FAILED)
                }
        }
    }

    private fun toPerson(myUid: String, profile: ParticipantProfile): PersonResultUi? {
        val conversationId = runCatching {
            ConversationIds.direct(myUid, profile.uid)
        }.getOrNull() ?: return null

        val name = profile.displayName.takeIf { it.isNotBlank() }
            ?: profile.username?.takeIf { it.isNotBlank() }
            ?: "Unknown user"

        return PersonResultUi(
            uid = profile.uid,
            name = name,
            initials = initialsOf(name),
            username = profile.username?.takeIf { it.isNotBlank() },
            photoUrl = profile.photoUrl,
            conversationId = conversationId
        )
    }

    // --------------------------------------------------
    // CONTACT SYNC (unchanged)
    // --------------------------------------------------

    /** Syncs once. Does nothing if a sync already ran or is running. */
    fun ensureSynced() {
        if (_uiState.value.status == SyncStatus.IDLE) sync()
    }

    /** Forces a new sync (retry). */
    fun sync() {
        if (syncJob?.isActive == true) return

        syncJob = viewModelScope.launch {
            _uiState.update { SearchUiState(status = SyncStatus.SYNCING) }

            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                fail("You are signed out.")
                return@launch
            }

            val contacts = contactSyncRepository.readDeviceContacts().getOrElse { error ->
                logSafely(TAG, "Reading contacts failed", error)
                fail("Couldn't read your contacts.")
                return@launch
            }

            val numbers = contacts.flatMap { it.numbers }
            val registered = if (numbers.isEmpty()) {
                emptyMap()
            } else {
                contactSyncRepository.findRegistered(numbers, uid).getOrElse { error ->
                    logSafely(TAG, "Contact lookup failed", error)
                    fail("Couldn't check who is on QEVIN. Check your connection.")
                    return@launch
                }
            }

            _uiState.value = SearchUiState(
                status = SyncStatus.DONE,
                contacts = build(uid, contacts, registered)
            )
        }
    }

    private fun fail(message: String) {
        _uiState.value = SearchUiState(status = SyncStatus.ERROR, errorMessage = message)
    }

    private fun build(
        uid: String,
        contacts: List<DeviceContact>,
        registered: Map<String, ParticipantProfile>
    ): List<DeviceContactUi> {

        val rows = contacts.mapNotNull { contact ->
            val match = contact.numbers.firstNotNullOfOrNull { registered[it] }

            if (match != null) {
                val conversationId = runCatching {
                    ConversationIds.direct(uid, match.uid)
                }.getOrNull() ?: return@mapNotNull null

                DeviceContactUi(
                    key = "c${contact.id}",
                    name = contact.name,
                    initials = initialsOf(contact.name),
                    phoneLabel = contact.numbers.first(),
                    isRegistered = true,
                    conversationId = conversationId,
                    username = match.username,
                    photoUrl = match.photoUrl,
                    invitePhone = null
                )
            } else {
                DeviceContactUi(
                    key = "c${contact.id}",
                    name = contact.name,
                    initials = initialsOf(contact.name),
                    phoneLabel = contact.numbers.first(),
                    isRegistered = false,
                    conversationId = null,
                    username = null,
                    photoUrl = null,
                    invitePhone = contact.numbers.first()
                )
            }
        }

        // The same person can be saved twice; keep one registered row per chat.
        return rows
            .distinctBy { it.conversationId ?: it.key }
            .sortedWith(
                compareByDescending<DeviceContactUi> { it.isRegistered }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.key }
            )
    }

    private fun initialsOf(name: String): String =
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

    private companion object {
        const val TAG = "QEVIN_CONTACT_SYNC"
        const val MIN_SEARCH_LENGTH = 2
        const val DEBOUNCE_MS = 300L

        const val MAX_CHAT_RESULTS = 20
        const val MIN_MESSAGE_SEARCH_LENGTH = 3
        const val MESSAGE_DEBOUNCE_MS = 250L
        const val RAW_MESSAGE_LIMIT = 60
        const val MAX_MESSAGE_RESULTS = 20
    }
}