package com.example.qevin.presentation.conversation

import kotlinx.coroutines.flow.asStateFlow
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

import javax.inject.Inject
import com.google.firebase.firestore.FirebaseFirestoreException

import com.example.qevin.domain.model.OutboxMessage
import com.example.qevin.domain.model.OutboxStatus
import com.example.qevin.domain.repository.OutboxRepository

import android.os.SystemClock
import com.example.qevin.domain.repository.TypingRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.example.qevin.domain.repository.HiddenMessageRepository

import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.repository.EncryptionKeyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.emptyFlow
import com.example.qevin.domain.model.OutboxFailureReason
import com.example.qevin.domain.repository.PrivacySettingsRepository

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
    // Not confirmed by the server yet (sending, or waiting for a connection).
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
    val status: MessageStatus = MessageStatus.SENT,
    val isDeleted: Boolean = false,
    // Your own confirmed, not-yet-deleted messages.
    val canDelete: Boolean = false,
    // Any confirmed message can be removed from your own view.
    val canHideForMe: Boolean = false,
    // A notice such as "Asha added Ravi". Shown centred, with no bubble or ticks.
    val isSystem: Boolean = false,
    // Why a message you sent could not be sent. Null unless it failed.
    val failureText: String? = null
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
    private val presenceRepository: PresenceRepository,
    private val outboxRepository: OutboxRepository,
    private val typingRepository: TypingRepository,
    private val hiddenMessageRepository: HiddenMessageRepository,
    private val encryptionKeyRepository: EncryptionKeyRepository,
    private val privacySettings: PrivacySettingsRepository
) : ViewModel() {

    /** A lookup that has either not finished yet ([done] = false) or finished with [value]. */
    private data class Lookup<T>(val done: Boolean, val value: T? = null)

    private val conversationId: String =
        savedStateHandle.get<String>("conversationId").orEmpty()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    // After a failed mark-as-read, stop retrying automatically. A rejected
    // write reverts the local count, which would otherwise trigger a retry loop.
    private var markReadFailedAt = 0L

    // True once the conversation document exists. The security rules deny
    // reading messages of a missing conversation, so the message listener
    // waits for this. Fed by the header's conversation listener.
    private val conversationExists = MutableStateFlow(false)

    private val isGroupChat = MutableStateFlow(false)

    // True once you are no longer a member of this group (an admin removed
    // you while the chat was open).
    private val removedFromGroup = MutableStateFlow(false)
    val isRemoved: StateFlow<Boolean> = removedFromGroup.asStateFlow()

    // Header of the group as it was before access was lost.
    private var lastGroupState: ConversationUiState? = null

    // Latest conversation document, used to work out read receipts.
    private val currentConversation = MutableStateFlow<Conversation?>(null)

    // uid -> display name, for labelling received messages in groups.

    private val requestedSenders = mutableSetOf<String>()

    // uid -> display name, for labelling messages and notices. Live: a rename
    // shows up without reopening the chat.
    private val senderNames = MutableStateFlow<Map<String, String>>(emptyMap())

    // Whose names are being watched. Only grows while the chat is open.
    private val watchedNameUids = MutableStateFlow<Set<String>>(emptySet())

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

    init {
        // Also started from Home. Repeated calls are ignored.
        outboxRepository.start()

        // Keeps senderNames current. Lives as long as this screen's ViewModel.
        viewModelScope.launch {
            watchedNameUids
                .flatMapLatest { uids ->
                    if (uids.isEmpty()) {
                        emptyFlow()
                    } else {
                        profileRepository.observeParticipantProfiles(uids)
                            .map { fetched -> uids to fetched }
                            .catch { error -> logFailure("Name listener failed", error) }
                    }
                }
                .collect { (uids, fetched) ->
                    senderNames.update { current ->
                        // Members without a profile still get a label. A known
                        // name is never replaced by a blank one.
                        current + uids.associateWith { id ->
                            fetched[id]?.let(::nameOf) ?: current[id] ?: UNKNOWN_NAME
                        }
                    }
                }
        }
    }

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
    // TYPING
    // --------------------------------------------------

    // Set while the typing listener below is active (the screen is visible).
    private var myUid: String? = null
    private var typingActive = false
    private var lastTypingSentAt = 0L
    private var typingStopJob: Job? = null

    private val typingUids: Flow<Set<String>> = authRepository.currentUser
        .distinctUntilChangedBy { it?.id }
        .flatMapLatest { user ->
            myUid = user?.id
            if (user == null || conversationId.isBlank()) {
                flowOf(emptySet())
            } else {
                typingRepository.observeTyping(conversationId, user.id)
            }
        }

    /** "typing…", "Priya is typing…", "3 people are typing…", or null. */
    val typingLabel: StateFlow<String?> = combine(
        typingUids, senderNames, isGroupChat
    ) { uids, names, isGroup ->
        when {
            uids.isEmpty() -> null
            !isGroup -> "typing…"
            uids.size == 1 -> {
                val name = names[uids.first()]
                    ?.substringBefore(' ')
                    ?.takeIf { it.isNotBlank() }
                    ?: "Someone"
                "$name is typing…"
            }
            else -> "${uids.size} people are typing…"
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = null
    )

    /** Call on every change of the message box. */
    fun onTextChanged(text: String) {
        messageRepository.saveDraft(conversationId, text)
        if (removedFromGroup.value) return
        val uid = myUid ?: return

        // Same rule as sending: a valid direct chat or an existing conversation.
        val allowed = ConversationIds.otherParticipant(conversationId, uid) != null ||
                conversationExists.value
        if (!allowed) return

        if (text.isBlank()) {
            stopTyping()
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (!typingActive || now - lastTypingSentAt >= TYPING_REFRESH_MS) {
            typingRepository.setTyping(conversationId, uid, true)
            typingActive = true
            lastTypingSentAt = now
        }

        typingStopJob?.cancel()
        typingStopJob = viewModelScope.launch {
            delay(TYPING_IDLE_MS)
            stopTyping()
        }
    }

    /** Clears your typing flag. Safe to call repeatedly. */
    fun stopTyping() {
        typingStopJob?.cancel()
        typingStopJob = null

        val uid = myUid ?: return
        if (!typingActive) return

        typingActive = false
        typingRepository.setTyping(conversationId, uid, false)
    }

    override fun onCleared() {
        stopTyping()
        super.onCleared()
    }

    // --------------------------------------------------
    // SENDING
    // --------------------------------------------------

    /**
     * Saves the message locally and hands it to the outbox, which sends it
     * (now, or when the connection returns).
     */
    fun sendMessage(text: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        stopTyping()
        messageRepository.saveDraft(conversationId, "")

        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id

            if (uid == null) {
                _errors.tryEmit("You are signed out.")
                return@launch
            }

            if (removedFromGroup.value) {
                _errors.tryEmit("You're no longer a member of this group.")
                return@launch
            }
           // Encryption


            if (encryptionKeyRepository.status.value is KeyStatus.ResetRequired) {
                _errors.tryEmit("Reset encryption to send messages.")
                return@launch
            }
            //----------------------------------------------------
            // Allowed: a valid direct chat (created by its first message) or
            // any conversation that exists, including groups. Local sample
            // IDs such as "rahul" are neither, so they stay blocked.
            val isDirect = ConversationIds.otherParticipant(conversationId, uid) != null
            if (!isDirect && !conversationExists.value) {
                _errors.tryEmit("Sending messages isn't available in this conversation.")
                return@launch
            }

            if (body.length > MAX_MESSAGE_LENGTH) {
                _errors.tryEmit("Message is too long.")
                return@launch
            }

            try {
                outboxRepository.enqueue(
                    conversationId = conversationId,
                    senderUid = uid,
                    text = body
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "Could not save message: ${exception.javaClass.simpleName}")
                _errors.tryEmit("Couldn't save the message. Please try again.")
            }
        }
    }

    /** Queues a message that failed to be sent. */
    fun retry(localId: String) {
        viewModelScope.launch { outboxRepository.retry(localId) }
    }

    /** Removes a message that failed to send. */
    fun discard(localId: String) {
        viewModelScope.launch { outboxRepository.discard(localId) }
    }

    /** Deletes one of your own confirmed messages for everyone. */
    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _errors.tryEmit("You are signed out.")
                return@launch
            }

            messageRepository.deleteMessage(conversationId, messageId, uid)
                .onFailure { error ->
                    logFailure("Delete failed", error)
                    _errors.tryEmit(
                        when ((error as? FirebaseFirestoreException)?.code) {
                            FirebaseFirestoreException.Code.UNAVAILABLE ->
                                "You need a connection to delete a message."
                            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                                "You can't delete this message."
                            else -> "Couldn't delete the message."
                        }
                    )
                }
        }
    }

    /** Removes a message from your own view only. Nothing changes for others. */
    fun hideMessage(messageId: String) {
        viewModelScope.launch {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                _errors.tryEmit("You are signed out.")
                return@launch
            }

            hiddenMessageRepository.hide(uid, conversationId, messageId)
                .onFailure { error ->
                    logFailure("Hide failed", error)
                    _errors.tryEmit("Couldn't remove the message.")
                }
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
                    archiveOwner?.let { requestSystemNames(page, it) }
                }
                .onFailure { error ->
                    logFailure("Loading older messages failed", error)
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
                                requestSystemNames(live, uid)
                            },
                        archive
                    ) { live, older -> merge(older, live) }
                }

                combine(
                    server,
                    senderNames,
                    isGroupChat,
                    currentConversation,
                    combine(
                        outboxRepository.observe(conversationId, uid),
                        hiddenMessageRepository.observeHidden(uid, conversationId),
                        privacySettings.observeReadReceipts(uid)
                    ) { pending, hidden, receipts -> Triple(pending, hidden, receipts)}
                ) { list, names, isGroup, conversation, local ->
                    val (pending, hidden, receiptsOn) = local
                    val serverIds = list.mapTo(HashSet()) { it.id }
                    val now = System.currentTimeMillis()

                    val confirmed: List<Pair<Long?, MessageUiModel>> = list.mapNotNull { message ->
                        if (message.id in hidden) return@mapNotNull null
                        toUiModel(message, uid, isGroup, names, conversation.takeIf { receiptsOn })
                            ?.let { model -> message.sentAt to model }
                    }

                    // The message ID equals the local ID, so anything the live
                    // list already contains is hidden: no duplicates, no gap.
                    val outgoing: List<Pair<Long?, MessageUiModel>> = pending
                        .filterNot { entry ->
                            entry.localId in serverIds ||
                                    entry.localId in hidden ||
                                    (entry.status == OutboxStatus.SENT &&
                                            now - (entry.sentAt ?: entry.createdAt) > SENT_VISIBLE_MS)
                        }
                        .map { entry -> entry.createdAt to entry.toUiModel() }

                    // Stable sort: equal times keep their order. Messages with
                    // no time yet (server timestamp pending) stay last.
                    buildItems(
                        (confirmed + outgoing).sortedBy { it.first ?: Long.MAX_VALUE }
                    )
                }.catch { error ->
                    logFailure("Message listener failed", error)
                    emit(emptyList())
                }
            }
    }

    private fun OutboxMessage.toUiModel(): MessageUiModel = MessageUiModel(
        id = localId,
        text = text,
        timeLabel = formatTime(createdAt),
        isSent = true,
        senderName = null,
        status = when (status) {
            OutboxStatus.FAILED -> MessageStatus.FAILED
            OutboxStatus.SENT -> MessageStatus.SENT
            OutboxStatus.QUEUED -> MessageStatus.PENDING
        },
        failureText = if (status == OutboxStatus.FAILED) failureTextFor(failureReason) else null
    )

    private fun failureTextFor(reason: OutboxFailureReason?): String = when (reason) {
        OutboxFailureReason.RECIPIENT_NO_KEY ->
            "They haven't set up encryption yet. Ask them to open QEVIN, then tap Retry."
        OutboxFailureReason.MEMBERS_NO_KEY ->
            "Some members haven't set up encryption yet. Ask them to open QEVIN, then tap Retry."
        OutboxFailureReason.RECIPIENT_KEY_INVALID ->
            "Their encryption key can't be used. Ask them to reset encryption in Settings, then tap Retry."
        OutboxFailureReason.NOT_ALLOWED ->
            "You can't send to this chat anymore."
        OutboxFailureReason.UNSUPPORTED ->
            "Messages can't be sent in this chat."
        OutboxFailureReason.UNREADABLE_LOCALLY ->
            "This message can't be read on this device any more. Discard it and write it again."
        OutboxFailureReason.UNKNOWN, null ->
            "Something went wrong. Tap Retry, or discard the message."
    }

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

        if (message.type == MessageType.SYSTEM) {
            return MessageUiModel(
                id = message.id,
                text = systemText(message, uid, names),
                timeLabel = message.sentAt?.let(::formatTime).orEmpty(),
                isSent = false,
                status = MessageStatus.SENT,
                canHideForMe = !message.isPending,
                isSystem = true
            )
        }

        // Sent before this person joined: there is no key for them. Not shown.
        if (message.sentBeforeJoining) return null
        val isMine = message.senderId == uid
        val senderName = if (isGroup && !isMine) names[message.senderId] else null

        if (message.isDeleted) {
            return MessageUiModel(
                id = message.id,
                text = DELETED_TEXT,
                timeLabel = message.sentAt?.let(::formatTime).orEmpty(),
                isSent = isMine,
                senderName = senderName,
                status = MessageStatus.SENT,
                isDeleted = true,
                canHideForMe = true
            )
        }

        val body = if (message.decryptFailed) {
            DECRYPT_FAILED_TEXT
        } else when (message.type) {
            MessageType.TEXT -> message.text.trim().ifEmpty { return null }
            MessageType.IMAGE -> "📷 Photo"
            MessageType.VOICE -> "🎤 Voice message"
            MessageType.SYSTEM -> return null
            MessageType.UNKNOWN -> "Message unavailable"
        }

        val status = if (isMine) statusOf(message, uid, conversation) else MessageStatus.SENT

        return MessageUiModel(
            id = message.id,
            text = body,
            timeLabel = message.sentAt?.let(::formatTime).orEmpty(),
            isSent = isMine,
            senderName = senderName,
            status = status,
            canDelete = isMine && !message.isPending &&
                    (status == MessageStatus.SENT || status == MessageStatus.READ),
            canHideForMe = !message.isPending
        )
    }

    private fun systemText(
        message: Message,
        uid: String,
        names: Map<String, String>
    ): String {
        fun nameOf(id: String?): String = when {
            id == null -> "Someone"
            else -> names[id] ?: "Someone"
        }

        val actorIsMe = message.senderId == uid
        val targetIsMe = message.targetUid == uid
        val actor = nameOf(message.senderId)
        val target = nameOf(message.targetUid)

        return when (message.action) {
            "added" -> when {
                actorIsMe -> "You added $target"
                targetIsMe -> "$actor added you"
                else -> "$actor added $target"
            }
            "removed" -> if (actorIsMe) "You removed $target" else "$actor removed $target"
            "made_admin" -> when {
                actorIsMe -> "You made $target an admin"
                targetIsMe -> "$actor made you an admin"
                else -> "$actor made $target an admin"
            }
            else -> "Group updated"
        }
    }

    /**
     * System messages name people who may not be in the group any more (a
     * removed member), so their profiles are fetched here, once each.
     */
    /**
     * System messages name people who may not be in the group any more (a
     * removed member), so their names are watched too.
     */
    private fun requestSystemNames(messages: Collection<Message>, uid: String) {
        val ids = messages.asSequence()
            .filter { it.type == MessageType.SYSTEM }
            .flatMap { sequenceOf(it.senderId, it.targetUid) }
            .filterNotNull()
            .filter { it.isNotBlank() && it != uid }
            .toSet()

        if (ids.isNotEmpty()) watchedNameUids.update { it + ids }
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
    /** Watches each other member's name, so received messages can be labelled. */
    private fun loadSenderNames(uid: String, conversation: Conversation) {
        val others = conversation.participantIds.filter { it != uid }
        if (others.isNotEmpty()) watchedNameUids.update { it + others }
    }


    private fun nameOf(profile: ParticipantProfile): String =
        profile.displayName.takeIf { it.isNotBlank() }
            ?: profile.username?.takeIf { it.isNotBlank() }
            ?: UNKNOWN_NAME

    // Log failure
    /** Logs only the exception class and, for Firestore, the error code. */
    private fun logFailure(what: String, error: Throwable) {
        val code = (error as? FirebaseFirestoreException)?.code
        val suffix = code?.let { " ($it)" }.orEmpty()
        Log.w(TAG, "$what: ${error.javaClass.simpleName}$suffix")
    }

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
        }.combine(privacySettings.observeOnlineStatus(uid)) { state, share ->
            if (share || state.isGroup) state
            else state.copy(isOnline = false, statusLabel = null)
        }
    }

    private fun conversationFlow(uid: String): Flow<Lookup<Conversation>> {
        if (conversationId.isBlank()) return flowOf(Lookup<Conversation>(done = true))

        return conversationRepository.observeConversation(conversationId)
            .onEach { conversation ->
                conversationExists.value = conversation != null
                currentConversation.value = conversation

                if (conversation != null && uid !in conversation.participantIds) {
                    removedFromGroup.value = true
                }

                val isGroup = conversation?.type == ConversationType.GROUP
                isGroupChat.value = isGroup
                if (conversation != null && isGroup) loadSenderNames(uid, conversation)

                markReadIfNeeded(uid, conversation)
            }
            .map { Lookup(done = true, value = it) }
            .catch { error ->
                val denied = (error as? FirebaseFirestoreException)?.code ==
                        FirebaseFirestoreException.Code.PERMISSION_DENIED
                if (denied && isGroupChat.value) {
                    Log.i(TAG, "Access to the group was lost: removed")
                    removedFromGroup.value = true
                } else {
                    logFailure("Conversation listener failed", error)
                }
                emit(Lookup<Conversation>(done = true))
            }
            .onStart { emit(Lookup<Conversation>(done = false)) }
    }

    private fun profileFlow(otherUid: String?): Flow<Lookup<ParticipantProfile>> {
        if (otherUid == null) return flowOf(Lookup<ParticipantProfile>(done = true))

        return profileRepository.observeParticipantProfiles(setOf(otherUid))
            .map { profiles -> Lookup(done = true, value = profiles[otherUid]) }
            .catch { error ->
                logFailure("Profile listener failed", error)
                emit(Lookup<ParticipantProfile>(done = true))
            }
            .onStart { emit(Lookup<ParticipantProfile>(done = false)) }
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

            val groupState = ConversationUiState(
                isLoading = false,
                title = name,
                initials = initialsOf(name),
                photoUrl = loaded.photoUrl?.takeIf(::isRemote),
                isGroup = true,
                statusLabel = if (count == 1) "1 member" else "$count members"
            )
            lastGroupState = groupState
            return groupState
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

        if (removedFromGroup.value) {
            lastGroupState?.let { return it.copy(statusLabel = null) }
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
        if (conversation == null || isMarkReadPaused()) return
        if (uid !in conversation.participantIds) return
        if (conversation.unreadCountFor(uid) <= 0) return

        viewModelScope.launch {
            messageRepository.markConversationRead(conversationId, uid)
                .onSuccess { markReadFailedAt = 0L }
                .onFailure { error ->
                    logFailure("Mark-as-read failed", error)
                    markReadFailedAt = SystemClock.elapsedRealtime()
                }
        }
    }

    private fun isMarkReadPaused(): Boolean =
        markReadFailedAt != 0L &&
                SystemClock.elapsedRealtime() - markReadFailedAt < MARK_READ_RETRY_MS

    private fun isRemote(url: String) =
        url.startsWith("http://") || url.startsWith("https://")

    fun savedDraft(): String = messageRepository.draft(conversationId)

    private fun initialsOf(name: String): String =
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

    private companion object {
        const val TAG = "QEVIN_SEND"
        const val STOP_TIMEOUT_MS = 5_000L
        const val SENT_VISIBLE_MS = 60_000L
        const val MAX_MESSAGE_LENGTH = 4_000
        const val UNKNOWN_NAME = "Unknown user"
        const val DELETED_TEXT = "This message was deleted"
        const val TYPING_REFRESH_MS = 3_000L
        const val TYPING_IDLE_MS = 4_000L
        const val MARK_READ_RETRY_MS = 30_000L
        const val DECRYPT_FAILED_TEXT = "Can't decrypt this message"
    }
}