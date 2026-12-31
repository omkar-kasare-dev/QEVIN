package com.example.qevin

import android.app.Application
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.qevin.core.logging.logSafely
import com.example.qevin.data.outbox.NetworkMonitor
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.KeyBackupRepository
import com.example.qevin.domain.repository.MessageRepository
import com.example.qevin.domain.repository.PresenceRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.example.qevin.domain.repository.RecentSearchRepository
import com.example.qevin.domain.repository.SafetyNumberRepository
import kotlinx.coroutines.CancellationException
import com.example.qevin.domain.repository.AccountDeletionRepository
import com.example.qevin.domain.repository.ContactSyncRepository
import kotlinx.coroutines.flow.Flow
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.repository.BlockRepository
import com.example.qevin.domain.repository.ConversationRepository
@HiltAndroidApp
class QEVINApplication : Application() {

    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var presenceRepository: PresenceRepository
    @Inject lateinit var encryptionKeyRepository: EncryptionKeyRepository
    @Inject lateinit var keyBackupRepository: KeyBackupRepository
    @Inject lateinit var networkMonitor: NetworkMonitor
    @Inject lateinit var messageRepository: MessageRepository
    @Inject lateinit var recentSearchRepository: RecentSearchRepository
    @Inject lateinit var safetyNumberRepository: SafetyNumberRepository

    @Inject lateinit var accountDeletion: AccountDeletionRepository

    @Inject lateinit var contactSync: ContactSyncRepository

    @Inject lateinit var conversationRepository: ConversationRepository
    @Inject lateinit var blockRepository: BlockRepository

    // Lives as long as the process. Main.immediate because lifecycle observers
    // must be registered on the main thread.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate() // Hilt injects the fields above here.
        startPresenceTracking()
        startPresenceAccess()
        startEncryptionKeyBootstrap()
        appScope.launch { accountDeletion.finishPhoneCleanupIfNeeded() }
        startSignOutWipe()
    }

    // The signed-in user, except while that user's account is being deleted.
    // Presence, key setup and backup sync follow this, so they can't undo a deletion.
    private val activeUid: Flow<String?> by lazy {
        combine(
            authRepository.currentUser.map { it?.id },
            accountDeletion.pending
        ) { uid, pending -> if (uid != null && uid == pending) null else uid }
            .distinctUntilChanged()
    }

    /**
     * Presence is active only while a user is signed in AND the app is in the
     * foreground. Any change (background, sign-out, user switch) cancels the
     * previous run, which marks that user offline and closes the connection.
     */
    private fun startPresenceTracking() {
        val isForeground = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) }
            .distinctUntilChanged()

        val signedInUid = activeUid

        appScope.launch {
            combine(signedInUid, isForeground) { uid, foreground ->
                if (foreground) uid else null
            }
                .distinctUntilChanged()
                .catch { logSafely("QEVIN_PRESENCE", "Presence coordinator failed", it) }
                .collectLatest { activeUid ->
                    if (activeUid != null) {
                        presenceRepository.runOwnPresence(activeUid)
                    }
                }
        }
    }

    /**
     * Checks the signed-in user's encryption key whenever a user is signed in
     * and the device is online. It only creates a key for an account that has
     * none; replacing an existing key always needs the user's confirmation.
     * Once the key is ready, the key backup (if automatic updates are on) is
     * brought up to date.
     */
    private fun startEncryptionKeyBootstrap() {
        val signedInUid = authRepository.currentUser
            .map { it?.id }
            .distinctUntilChanged()

        // Sign-out or user switch: drop in-memory state, including decrypted text.
        appScope.launch {
            signedInUid
                .catch { logSafely("QEVIN_E2EE", "Key sign-out watcher failed", it) }
                .collect { uid ->
                    if (uid == null) encryptionKeyRepository.clear()
                    messageRepository.clearLocalCaches()
                }
        }

        appScope.launch {
            combine(activeUid, networkMonitor.isOnline) { uid, online ->
                if (online) uid else null
            }
                .distinctUntilChanged()
                .catch { logSafely("QEVIN_E2EE", "Key bootstrap failed", it) }
                .collectLatest { uid ->
                    if (uid != null) encryptionKeyRepository.ensureKeys(uid)
                }
        }


        //------
        appScope.launch {
            combine(activeUid, networkMonitor.isOnline) { uid, online ->
                if (online) uid else null
            }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    if (uid != null) {
                        contactSync.publishMyContact(uid).onFailure {
                            Log.w("QEVIN_PRIVACY", "Contact publish failed: ${it.javaClass.simpleName}")
                        }
                    }
                }
        }

        // Keeps the backup current: runs when the key becomes ready or changes,
        // and again when the connection returns.
        appScope.launch {
            combine(
                activeUid,
                encryptionKeyRepository.status,
                networkMonitor.isOnline
            ) { uid, status, online ->
                val fingerprint = (status as? KeyStatus.Ready)?.fingerprint
                if (uid != null && fingerprint != null && online) uid to fingerprint else null
            }
                .distinctUntilChanged()
                .catch { logSafely("QEVIN_E2EE", "Backup watcher failed", it) }
                .collectLatest { ready ->
                    if (ready != null) keyBackupRepository.syncIfNeeded(ready.first)
                }
        }
    }


    //--------------
    /**
     * When a signed-in user signs out (or the account changes), removes that
     * user's search history and verified marks from this device. Only acts on
     * a change away from a user seen in this process, so a start-up with no
     * user yet never deletes anything. Encryption keys are not touched.
     */
    private fun startSignOutWipe() {
        appScope.launch {
            var previous: String? = null

            authRepository.currentUser
                .map { it?.id }
                .distinctUntilChanged()
                .catch { Log.w("QEVIN_PRIVACY", "Sign-out watcher failed: ${it.javaClass.simpleName}") }
                .collect { uid ->
                    val old = previous
                    previous = uid

                    if (old != null && old != uid) {
                        try {
                            recentSearchRepository.clear(old)
                            safetyNumberRepository.clearAllVerified(old)
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            Log.w("QEVIN_PRIVACY", "Local wipe failed: ${exception.javaClass.simpleName}")
                        }
                    }
                }
        }
    }

    //----
    private fun startPresenceAccess() {
        val isForeground = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) }
            .distinctUntilChanged()

        appScope.launch {
            combine(activeUid, isForeground) { uid, foreground ->
                if (foreground) uid else null
            }
                .distinctUntilChanged()
                .collectLatest { uid ->
                    if (uid == null) return@collectLatest
                    combine(
                        conversationRepository.observeConversations(uid),
                        blockRepository.observeBlocked(uid)
                    ) { snapshot, blocked ->
                        if (snapshot.conversations.isEmpty()) {
                            null
                        } else {
                            snapshot.conversations
                                .filter { it.type == ConversationType.DIRECT }
                                .flatMap { it.otherParticipantIds(uid) }
                                .toSet() - blocked
                        }
                    }
                        .distinctUntilChanged()
                        // On an error, leave the last list rather than guess.
                        .catch { Log.w("QEVIN_PRESENCE", "Access sync failed: ${it.javaClass.simpleName}") }
                        .collect { viewers ->
                            if (viewers != null) presenceRepository.setPresenceViewers(uid, viewers)
                        }
                }
        }
    }


}