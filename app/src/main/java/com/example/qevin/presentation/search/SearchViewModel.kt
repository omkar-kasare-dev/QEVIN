package com.example.qevin.presentation.search

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.DeviceContact
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.ContactSyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val contactSyncRepository: ContactSyncRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var syncJob: Job? = null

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
                Log.w(TAG, "Reading contacts failed", error)
                fail("Couldn't read your contacts.")
                return@launch
            }

            val numbers = contacts.flatMap { it.numbers }
            val registered = if (numbers.isEmpty()) {
                emptyMap()
            } else {
                contactSyncRepository.findRegistered(numbers, uid).getOrElse { error ->
                    Log.w(TAG, "Contact lookup failed", error)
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
    }
}