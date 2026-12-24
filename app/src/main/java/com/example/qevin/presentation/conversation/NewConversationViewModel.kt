package com.example.qevin.presentation.conversation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.UserSearchRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import com.example.qevin.domain.repository.RecipientKeyCheckRepository
import com.example.qevin.domain.repository.RecipientKeyStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.example.qevin.domain.repository.BlockRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Shortest query that is searched. Shared with the screen. */
internal const val MIN_QUERY_LENGTH = 2

enum class SearchStatus { IDLE, SEARCHING, RESULTS, EMPTY, ERROR }

data class UserSearchResultUi(
    val uid: String,
    // Deterministic direct conversation with this user.
    val conversationId: String,
    val name: String,
    val initials: String,
    val username: String?,
    val photoUrl: String?,
    // True when the account has no name and no username yet.
    val isProfileIncomplete: Boolean = false
)

data class RecipientPrompt(
    val conversationId: String,
    val name: String,
    // True when their key exists but can't be used.
    val isInvalidKey: Boolean
)

data class NewConversationUiState(
    val status: SearchStatus = SearchStatus.IDLE,
    val results: List<UserSearchResultUi> = emptyList(),
    val errorMessage: String? = null,
    // False when trying again cannot help (for example, no permission).
    val canRetry: Boolean = true
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class NewConversationViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val userSearchRepository: UserSearchRepository,
    private val recipientKeyCheck: RecipientKeyCheckRepository,
    private val blockRepository: BlockRepository
) : ViewModel() {

    private data class SearchInput(val query: String, val uid: String?)

    private class SearchProblem(val message: String, val canRetry: Boolean)

    private val query = MutableStateFlow("")
    private val retryTrigger = MutableStateFlow(0)

    // Kept while a newer search runs, so the list doesn't flash empty
    // between keystrokes.
    private var lastResults: List<UserSearchResultUi> = emptyList()

    val uiState: StateFlow<NewConversationUiState> = combine(
        query
            .map(::normalize)
            .distinctUntilChanged()
            // Too-short input clears immediately; real searches wait for a pause.
            .debounce { text -> if (text.length < MIN_QUERY_LENGTH) 0L else DEBOUNCE_MS },
        authRepository.currentUser
            .map { it?.id }
            .distinctUntilChanged(),
        retryTrigger
    ) { text, uid, _ -> SearchInput(text, uid) }
        .flatMapLatest(::search)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = NewConversationUiState()
        )

    fun onQueryChange(text: String) {
        query.value = text
    }

    fun retry() {
        retryTrigger.update { it + 1 }
    }

    // --------------------------------------------------
    // OPENING A RESULT (checks that they can receive encrypted messages)
    // --------------------------------------------------

    private val _prompt = MutableStateFlow<RecipientPrompt?>(null)
    val prompt: StateFlow<RecipientPrompt?> = _prompt.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _openChat = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val openChat: SharedFlow<String> = _openChat.asSharedFlow()

    /** Call when a result is tapped. Opens the chat, or asks first if they can't receive yet. */
    fun onResultTapped(result: UserSearchResultUi) {
        if (_checking.value || _prompt.value != null) return
        _checking.value = true

        viewModelScope.launch {
            val status = withTimeoutOrNull(KEY_CHECK_TIMEOUT_MS) {
                recipientKeyCheck.check(result.uid)
            } ?: RecipientKeyStatus.UNKNOWN
            _checking.value = false

            when (status) {
                RecipientKeyStatus.MISSING, RecipientKeyStatus.INVALID ->
                    _prompt.value = RecipientPrompt(
                        conversationId = result.conversationId,
                        name = result.name,
                        isInvalidKey = status == RecipientKeyStatus.INVALID
                    )
                // If it can't be checked, open anyway: the check only warns.
                RecipientKeyStatus.AVAILABLE, RecipientKeyStatus.UNKNOWN ->
                    _openChat.tryEmit(result.conversationId)
            }
        }
    }

    fun confirmOpen() {
        val shown = _prompt.value ?: return
        _prompt.value = null
        _openChat.tryEmit(shown.conversationId)
    }

    fun dismissPrompt() {
        _prompt.value = null
    }

    private fun search(input: SearchInput): Flow<NewConversationUiState> = flow {
        val uid = input.uid

        if (uid == null || input.query.length < MIN_QUERY_LENGTH) {
            lastResults = emptyList()
            emit(NewConversationUiState())
            return@flow
        }

        emit(NewConversationUiState(status = SearchStatus.SEARCHING, results = lastResults))

        val outcome = userSearchRepository.searchUsers(input.query, uid)
        val profiles = outcome.getOrNull()

        if (profiles == null) {
            val error = outcome.exceptionOrNull()
            // Class name or Firestore code only: never the search text.
            Log.w(TAG, "User search failed: ${describe(error)}")
            val problem = problemFor(error)
            lastResults = emptyList()
            emit(
                NewConversationUiState(
                    status = SearchStatus.ERROR,
                    errorMessage = problem.message,
                    canRetry = problem.canRetry
                )
            )
            return@flow
        }

        val blocked = blockedUids(uid)
        val results = profiles
            .filter { it.uid !in blocked }
            .mapNotNull { toUi(it, uid) }
        lastResults = results

        emit(
            NewConversationUiState(
                status = if (results.isEmpty()) SearchStatus.EMPTY else SearchStatus.RESULTS,
                results = results
            )
        )
    }

    private fun problemFor(error: Throwable?): SearchProblem =
        when ((error as? FirebaseFirestoreException)?.code) {
            Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> SearchProblem(
                "You seem to be offline. Check your connection and try again.",
                canRetry = true
            )
            Code.PERMISSION_DENIED, Code.UNAUTHENTICATED -> SearchProblem(
                "Search isn't available for your account right now. " +
                        "Try signing out and back in.",
                canRetry = false
            )
            Code.RESOURCE_EXHAUSTED -> SearchProblem(
                "Search is busy right now. Please try again in a little while.",
                canRetry = true
            )
            Code.FAILED_PRECONDITION -> SearchProblem(
                "Search isn't available right now. Please try again later.",
                canRetry = false
            )
            else -> SearchProblem(
                "Couldn't search right now. Please try again.",
                canRetry = true
            )
        }

    private fun describe(error: Throwable?): String = when (error) {
        null -> "unknown"
        is FirebaseFirestoreException -> "Firestore ${error.code}"
        else -> error.javaClass.simpleName
    }

    private fun toUi(profile: ParticipantProfile, myUid: String): UserSearchResultUi? {
        // Fails only for yourself or a blank UID, which are never valid chats.
        val conversationId = runCatching {
            ConversationIds.direct(myUid, profile.uid)
        }.getOrNull() ?: return null

        val displayName = profile.displayName.takeIf { it.isNotBlank() }
        val username = profile.username?.takeIf { it.isNotBlank() }
        val name = displayName ?: username ?: "Unknown user"

        return UserSearchResultUi(
            uid = profile.uid,
            conversationId = conversationId,
            name = name,
            initials = initialsOf(name),
            username = username,
            photoUrl = profile.photoUrl,
            isProfileIncomplete = displayName == null && username == null
        )
    }

    private fun normalize(text: String): String =
        text.trim().removePrefix("@").trim()

    // Read once per search. If it can't be read, nothing is hidden (fail open).
    private suspend fun blockedUids(uid: String): Set<String> =
        try {
            withTimeoutOrNull(BLOCK_READ_TIMEOUT_MS) {
                blockRepository.observeBlocked(uid).first()
            } ?: emptySet()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Block list unavailable: ${exception.javaClass.simpleName}")
            emptySet()
        }

    private fun initialsOf(name: String): String =
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }

    private companion object {
        const val TAG = "QEVIN_USER_SEARCH"
        const val DEBOUNCE_MS = 300L
        const val STOP_TIMEOUT_MS = 5_000L
        const val KEY_CHECK_TIMEOUT_MS = 4_000L
        const val BLOCK_READ_TIMEOUT_MS = 2_000L
    }
}