package com.example.qevin.presentation.conversation

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.Conversation
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.model.Message
import com.example.qevin.domain.model.MessageType
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.ConversationRepository
import com.example.qevin.domain.repository.MessagePaging
import com.example.qevin.domain.repository.MessageRepository
import com.example.qevin.domain.repository.PresenceRepository
import com.example.qevin.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import javax.inject.Inject

/**
 * What the conversation header needs. [title] is null while it is still
 * loading, or when the ID is a local sample (not a real conversation); the
 * screen then falls back to its sample-name lookup.
 */
data class ConversationUiState(
    val isLoading: Boolean = true,
    val title: String? = null,
    val initials: String = "",
    val photoUrl: String? = null,
    val isGroup: Boolean = false,
    val isOnline: Boolean = false,
    // "Online", "Offline", "3 members". Null hides the status line.
    val statusLabel: String? = null
)

/** State of a message you sent. */
enum class MessageStatus {
    // Not confirmed by the server yet (sending).
    PENDING,
    // Stored on the server.
    SENT,
    // Read by the other person (in groups: by every other member).
    READ,
    // Could not be sent. Can be retried or discarded.
    FAILED
}

data class MessageUiModel(
    val id: String,
    val text: String,
    val timeLabel: String,
    val isSent: Boolean,
    // Shown above received messages in groups. Null everywhere else.
    val senderName: String? = null,
    // Meaningful for messages you sent.
    val status: MessageStatus = MessageStatus.SENT
)

/** One row of the chat list: a day header or a message bubble. */
sealed interface ChatItem {
    val key: String

    data class DateHeader(
        val label: String,
        override val key: String
    ) : ChatItem

    data class Bubble(val message: MessageUiModel) : ChatItem {
        override val key: String get() = message.id
    }
}

/** Whether older messages can be loaded. */
enum class OlderState {
    // The start of the conversation is loaded.
    NONE,
    // More exist. Loading starts when the user scrolls to the top.
    AVAILABLE,
    LOADING,
    // The last attempt failed. Tapping the pill retries.
    FAILED
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ConversationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
    private val messageRepository: MessageRepository,
    private val conversationRepository: ConversationRepository,
    private val profileRepository: ProfileRepository,
    private val presenceRepository: PresenceRepository
) : ViewModel() {

    /** A lookup that has either not finished yet ([done] = false) or finished with [value]. */
    private data class Lookup<T>(val done: Boolean, val value: T? = null)

    private enum class OutState { SENDING, FAILED, SENT }

    /** A message you sent that the live list does not contain yet. */
    private data class OutgoingMessage(
        val localId: String,
        val text: String,
        val createdAt: Long,
        val state: OutState,
        // Set once the server confirmed it, so the bubble can be swapped for
        // the real message without a gap or a duplicate.
        val serverId: String? = null
    )

    private val conversationId: String =
        savedStateHandle.get<String>("conversationId").orEmpty()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    // After a failed mark-as-read, stop retrying automatically. A rejected
    // write reverts the local count, which would otherwise trigger a retry loop.
    private var markReadFailed = false

    // True once the conversation document exists. The security rules deny
    // reading messages of a missing conversation, so the message listener
    // waits for this. Fed by the header's conversation listener.
    private val conversationExists = MutableStateFlow(false)

    private val isGroupChat = MutableStateFlow(false)

    // Latest conversation document, used to work out read receipts.
    private val currentConversation = MutableStateFlow<Conversation?>(null)

    // uid -> display name, for labelling received messages in groups.
    private val senderNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val requestedSenders = mutableSetOf<String>()

    // --- Outgoing messages ------------------------------------------------

    private val outbox = MutableStateFlow<List<OutgoingMessage>>(emptyList())

    // Sends one at a time, so messages keep the order they were typed in.
    private val sendMutex = Mutex()

    // --- Pagination state -------------------------------------------------

    // Everything confirmed by the server that this screen has seen: older
    // pages plus messages that slid out of the live window. Keeps the list
    // free of gaps as new messages arrive.
    private val archive = MutableStateFlow<Map<String, Message>>(emptyMap())
    private var archiveOwner: String? = null
    private var latestLive: List<Message> = emptyList()

    // The live window is full, so older messages may exist.
    private val liveWindowFull = MutableStateFlow(false)
    private val reachedStart = MutableStateFlow(false)
    private val loadingOlder = MutableStateFlow(false)
    private val olderFailed = MutableStateFlow(false)

    private val messageOrder = compareBy<Message>(
        { it.sentAt ?: Long.MAX_VALUE },
        { it.id }
    )

    val olderState: StateFlow<OlderState> = combine(
        liveWindowFull, reachedStart, loadingOlder, olderFailed
    ) { full, reached, loading, failed ->
        when {
            loading -> OlderState.LOADING
            failed -> OlderState.FAILED
            full && !reached -> OlderState.AVAILABLE
            else -> OlderState.NONE
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = OlderState.NONE
    )

    val uiState: StateFlow<ConversationUiState> = authRepository.currentUser
        .distinctUntilChangedBy { it?.id }
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(ConversationUiState(isLoading = false))
            } else {
                observeHeader(user.id)
            }
        }
        .stateIn(
            scope = viewModelScope,
            // Stops listening (and marking as read) shortly after the screen
            // leaves the foreground.
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ConversationUiState()
        )

    val messages: StateFlow<List<ChatItem>> = authRepository.currentUser
        .distinctUntilChangedBy { it?.id }
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(emptyList<ChatItem>())
            } else {
                observeMessages(user.id)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    // --------------------------------------------------
    // SENDING
    // --------------------------------------------------

    fun sendMessage(text: String) {
        val body = text.trim()
        if (body.isEmpty()) return

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id

            if (uid == null) {
                _errors.tryEmit("You are signed out.")
                return@launch
            }

            // Allowed: a valid direct chat (created by its first message) or
            // any conversation that exists, including groups. Local sample
            // IDs such as "rahul" are neither, so they stay blocked.
            val isDirect = ConversationIds.otherParticipant(conversationId, uid) != null
            if (!isDirect && !conversationExists.value) {
                Log.d(TAG, "Sending not supported for '$conversationId'.")
                _errors.tryEmit("Sending messages isn't available in this conversation.")
                return@launch
            }

            if (body.length > MAX_MESSAGE_LENGTH) {
                _errors.tryEmit("Message is too long.")
                return@launch
            }

            val entry = OutgoingMessage(
                localId = "local_${UUID.randomUUID()}",
                text = body,
                createdAt = System.currentTimeMillis(),
                state = OutState.SENDING
            )
            outbox.update { it + entry }

            deliver(uid, entry.localId)
        }
    }

    /** Tries again to send a message that failed. */
    fun retry(localId: String) {
        val failed = outbox.value.firstOrNull {
            it.localId == localId && it.state == OutState.FAILED
        } ?: return

        updateEntry(failed.localId) { it.copy(state = OutState.SENDING) }

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                updateEntry(failed.localId) { it.copy(state = OutState.FAILED) }
                _errors.tryEmit("You are signed out.")
                return@launch
            }

            deliver(uid, failed.localId)
        }
    }

    /** Removes a message that failed to send. */
    fun discard(localId: String) {
        outbox.update { list ->
            list.filterNot { it.localId == localId && it.state == OutState.FAILED }
        }
    }

    private suspend fun deliver(uid: String, localId: String) {
        val text = outbox.value.firstOrNull { it.localId == localId }?.text ?: return

        sendMutex
            .withLock { messageRepository.sendTextMessage(conversationId, uid, text) }
            .onSuccess { serverId ->
                Log.d(TAG, "Message sent to $conversationId")
                updateEntry(localId) { it.copy(state = OutState.SENT, serverId = serverId) }

                // Normally the live list shows the real message first and
                // hides this entry. This removes it if that never happens.
                delay(SENT_LINGER_MS)
                outbox.update { list -> list.filterNot { it.localId == localId } }
            }
            .onFailure { error ->
                Log.e(TAG, "Send failed", error)
                updateEntry(localId) { it.copy(state = OutState.FAILED) }
            }
    }

    private fun updateEntry(
        localId: String,
        change: (OutgoingMessage) -> OutgoingMessage
    ) {
        outbox.update { list ->
            list.map { if (it.localId == localId) change(it) else it }
        }
    }

    // --------------------------------------------------
    // MESSAGES
    // --------------------------------------------------

    /** Loads the next page of older messages. Safe to call repeatedly. */
    fun loadOlder() {
        if (loadingOlder.value || reachedStart.value || !liveWindowFull.value) return

        val oldest = (archive.value.values + latestLive)
            .filter { !it.isPending }
            .minWithOrNull(messageOrder)
            ?: return

        olderFailed.value = false
        loadingOlder.value = true

        viewModelScope.launch {
            messageRepository
                .loadOlderMessages(conversationId, oldest.id, MessagePaging.PAGE_SIZE)
                .onSuccess { page ->
                    if (page.size < MessagePaging.PAGE_SIZE) reachedStart.value = true
                    archive.update { it + page.associateBy { message -> message.id } }
                }
                .onFailure { error ->
                    Log.w(TAG, "Loading older messages failed", error)
                    olderFailed.value = true
                }
            loadingOlder.value = false
        }
    }

    private fun observeMessages(uid: String): Flow<List<ChatItem>> {
        // A different user starts clean. The same user keeps what was loaded,
        // even after the screen was in the background.
        if (archiveOwner != uid) {
            archiveOwner = uid
            archive.value = emptyMap()
            latestLive = emptyList()
            reachedStart.value = false
            olderFailed.value = false
            liveWindowFull.value = false
            outbox.value = emptyList()
        }

        return conversationExists
            .flatMapLatest { exists ->
                // Without a conversation document there is nothing to read
                // yet, but messages you are sending must still show.
                val server: Flow<List<Message>> = if (!exists) {
                    flowOf(emptyList())
                } else {
                    combine(
                        messageRepository.observeMessages(conversationId)
                            .onEach { live ->
                                latestLive = live
                                liveWindowFull.value = live.size >= MessagePaging.LIVE_WINDOW
                                remember(live)
                            },
                        archive
                    ) { live, older -> merge(older, live) }
                }

                combine(
                    server,
                    senderNames,
                    isGroupChat,
                    currentConversation,
                    outbox
                ) { list, names, isGroup, conversation, pending ->
                    val serverIds = list.mapTo(HashSet()) { it.id }

                    val confirmed: List<Pair<Long?, MessageUiModel>> = list.mapNotNull { message ->
                        toUiModel(message, uid, isGroup, names, conversation)
                            ?.let { model -> message.sentAt to model }
                    }

                    // Entries the live list already contains are hidden, so
                    // a confirmed message never shows twice.
                    val outgoing: List<Pair<Long?, MessageUiModel>> = pending
                        .filterNot { it.serverId != null && it.serverId in serverIds }
                        .map { entry -> entry.createdAt to entry.toUiModel() }

                    buildItems(confirmed + outgoing)
                }.catch { error ->
                    Log.w(TAG, "Message listener failed", error)
                    emit(emptyList())
                }
            }
    }

    private fun OutgoingMessage.toUiModel(): MessageUiModel = MessageUiModel(
        id = localId,
        text = text,
        timeLabel = formatTime(createdAt),
        isSent = true,
        senderName = null,
        status = when (state) {
            OutState.SENDING -> MessageStatus.PENDING
            OutState.FAILED -> MessageStatus.FAILED
            OutState.SENT -> MessageStatus.SENT
        }
    )

    /** Keeps confirmed live messages, so they survive sliding out of the window. */
    private fun remember(live: List<Message>) {
        val known = archive.value
        val fresh = live.filter { !it.isPending && known[it.id] != it }
        if (fresh.isNotEmpty()) {
            archive.update { it + fresh.associateBy { message -> message.id } }
        }
    }

    /** Archive plus the live window. Live wins, so pending and updated states show. */
    private fun merge(older: Map<String, Message>, live: List<Message>): List<Message> {
        val all = LinkedHashMap(older)
        live.forEach { all[it.id] = it }
        return all.values.sortedWith(messageOrder)
    }

    /** Inserts a date header before the first message of each day. */
    private fun buildItems(entries: List<Pair<Long?, MessageUiModel>>): List<ChatItem> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        val items = ArrayList<ChatItem>(entries.size + 8)
        var lastDate: LocalDate? = null

        for ((sentAt, model) in entries) {
            // A message with no time yet (pending) belongs to the current day.
            val date = sentAt
                ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                ?: lastDate
                ?: today

            if (date != lastDate) {
                items += ChatItem.DateHeader(
                    label = DateLabelFormatter.format(date, today),
                    key = "date_$date"
                )
                lastDate = date
            }

            items += ChatItem.Bubble(model)
        }

        return items
    }

    private fun toUiModel(
        message: Message,
        uid: String,
        isGroup: Boolean,
        names: Map<String, String>,
        conversation: Conversation?
    ): MessageUiModel? {
        val body = when (message.type) {
            MessageType.TEXT -> message.text.trim().ifEmpty { return null }
            MessageType.IMAGE -> "📷 Photo"
            MessageType.VOICE -> "🎤 Voice message"
            MessageType.UNKNOWN -> "Message unavailable"
        }

        val isMine = message.senderId == uid

        return MessageUiModel(
            id = message.id,
            text = body,
            timeLabel = message.sentAt?.let(::formatTime).orEmpty(),
            isSent = isMine,
            senderName = if (isGroup && !isMine) names[message.senderId] else null,
            status = if (isMine) statusOf(message, uid, conversation) else MessageStatus.SENT
        )
    }

    /**
     * READ when every other participant's readAt is at or after the message's
     * sentAt. Conversations with no recorded readAt simply stay SENT.
     */
    private fun statusOf(
        message: Message,
        uid: String,
        conversation: Conversation?
    ): MessageStatus {
        val sentAt = message.sentAt
        if (message.isPending || sentAt == null) return MessageStatus.PENDING

        val others = conversation?.otherParticipantIds(uid).orEmpty()
        if (others.isEmpty()) return MessageStatus.SENT

        val readAt = conversation?.readAt.orEmpty()
        val readByAll = others.all { other ->
            val readTime = readAt[other]
            readTime != null && readTime >= sentAt
        }

        return if (readByAll) MessageStatus.READ else MessageStatus.SENT
    }

    private fun formatTime(epochMillis: Long): String =
        DateTimeFormatter
            .ofLocalizedTime(FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMillis))

    /** Fetches each member's profile once, in the background. */
    private fun loadSenderNames(uid: String, conversation: Conversation) {
        val missing = conversation.participantIds
            .filter { it != uid }
            .toSet() - requestedSenders

        if (missing.isEmpty()) return

        requestedSenders += missing

        viewModelScope.launch {
            profileRepository.getParticipantProfiles(missing)
                .onSuccess { fetched ->
                    // Members without a profile still get a label.
                    val names = missing.associateWith { UNKNOWN_NAME } +
                            fetched.associate { it.uid to nameOf(it) }
                    senderNames.update { it + names }
                }
                .onFailure { error ->
                    Log.w(TAG, "Member profile fetch failed", error)
                    requestedSenders -= missing
                }
        }
    }

    private fun nameOf(profile: ParticipantProfile): String =
        profile.displayName.takeIf { it.isNotBlank() }
            ?: profile.username?.takeIf { it.isNotBlank() }
            ?: UNKNOWN_NAME

    // --------------------------------------------------
    // HEADER
    // --------------------------------------------------

    private fun observeHeader(uid: String): Flow<ConversationUiState> {
        // Direct IDs are deterministic, so the other person is known without
        // reading the document. Null for groups and for sample IDs.
        val otherUid = ConversationIds.otherParticipant(conversationId, uid)

        return combine(
            conversationFlow(uid),
            profileFlow(otherUid),
            presenceFlow(otherUid)
        ) { conversation, profile, online ->
            buildState(otherUid, conversation, profile, online)
        }
    }

    private fun conversationFlow(uid: String): Flow<Lookup<Conversation>> {
        if (conversationId.isBlank()) return flowOf(Lookup<Conversation>(done = true))

        return conversationRepository.observeConversation(conversationId)
            .onEach { conversation ->
                conversationExists.value = conversation != null
                currentConversation.value = conversation

                val isGroup = conversation?.type == ConversationType.GROUP
                isGroupChat.value = isGroup
                if (conversation != null && isGroup) loadSenderNames(uid, conversation)

                markReadIfNeeded(uid, conversation)
            }
            .map { Lookup(done = true, value = it) }
            .catch { error ->
                Log.w(TAG, "Conversation listener failed", error)
                emit(Lookup<Conversation>(done = true))
            }
            .onStart { emit(Lookup<Conversation>(done = false)) }
    }

    private fun profileFlow(otherUid: String?): Flow<Lookup<ParticipantProfile>> {
        if (otherUid == null) return flowOf(Lookup<ParticipantProfile>(done = true))

        return flow {
            emit(Lookup<ParticipantProfile>(done = false))

            val result = profileRepository.getParticipantProfiles(setOf(otherUid))
            result.exceptionOrNull()?.let { Log.w(TAG, "Profile fetch failed", it) }

            emit(
                Lookup(
                    done = true,
                    value = result.getOrNull()?.firstOrNull()
                )
            )
        }
    }

    private fun presenceFlow(otherUid: String?): Flow<Map<String, Boolean>> =
        if (otherUid == null) {
            flowOf(emptyMap())
        } else {
            presenceRepository.observeOnline(setOf(otherUid))
        }

    private fun buildState(
        otherUid: String?,
        conversation: Lookup<Conversation>,
        profile: Lookup<ParticipantProfile>,
        online: Map<String, Boolean>
    ): ConversationUiState {

        val loaded = conversation.value

        if (loaded != null && loaded.type == ConversationType.GROUP) {
            val name = loaded.name ?: "Group"
            val count = loaded.participantIds.size

            return ConversationUiState(
                isLoading = false,
                title = name,
                initials = initialsOf(name),
                photoUrl = loaded.photoUrl?.takeIf(::isRemote),
                isGroup = true,
                statusLabel = if (count == 1) "1 member" else "$count members"
            )
        }

        if (otherUid != null) {
            val other = profile.value
            val title = when {
                other != null ->
                    other.displayName.takeIf { it.isNotBlank() }
                        ?: other.username?.takeIf { it.isNotBlank() }
                        ?: "Unknown user"
                profile.done -> "Unknown user"
                else -> null // still loading
            }
            val isOnline = online[otherUid] == true

            return ConversationUiState(
                isLoading = title == null,
                title = title,
                initials = title?.let(::initialsOf).orEmpty(),
                photoUrl = other?.photoUrl,
                isGroup = false,
                isOnline = isOnline,
                statusLabel = if (isOnline) "Online" else "Offline"
            )
        }

        // Not a real conversation (a local sample ID, or a group that has not
        // loaded yet). The screen decides what to show.
        return ConversationUiState(isLoading = !conversation.done)
    }

    // --------------------------------------------------
    // MARK AS READ
    // --------------------------------------------------

    /**
     * Runs on every conversation snapshot while the screen is visible.
     * The write updates the local cache immediately, so the next snapshot
     * shows 0 and this does not repeat. A message that arrives while the
     * chat is open raises the count again and is cleared the same way.
     * The same write records readAt, which drives the read receipts.
     */
    private fun markReadIfNeeded(uid: String, conversation: Conversation?) {
        if (conversation == null || markReadFailed) return
        if (uid !in conversation.participantIds) return
        if (conversation.unreadCountFor(uid) <= 0) return

        viewModelScope.launch {
            messageRepository.markConversationRead(conversationId, uid)
                .onFailure { error ->
                    Log.w(TAG, "Mark-as-read failed", error)
                    markReadFailed = true
                }
        }
    }

    private fun isRemote(url: String) =
        url.startsWith("http://") || url.startsWith("https://")

    private fun initialsOf(name: String): String =
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

    private companion object {
        const val TAG = "QEVIN_SEND"
        const val STOP_TIMEOUT_MS = 5_000L
        const val SENT_LINGER_MS = 5_000L
        const val MAX_MESSAGE_LENGTH = 4_000
        const val UNKNOWN_NAME = "Unknown user"
    }
}