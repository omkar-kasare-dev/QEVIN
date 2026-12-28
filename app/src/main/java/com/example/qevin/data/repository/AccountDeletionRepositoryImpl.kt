package com.example.qevin.data.repository

import android.content.Context
import android.util.Log
import com.example.qevin.data.crypto.BackupUnlockStore
import com.example.qevin.data.crypto.TinkKeysetStore
import com.example.qevin.data.local.BackupReminderStore
import com.example.qevin.data.outbox.OutboxDao
import com.example.qevin.data.outbox.OutboxScheduler
import com.example.qevin.data.remote.FirebaseAuthDataSource
import com.example.qevin.data.remote.FirestoreAccountDataSource
import com.example.qevin.data.remote.FirestoreGroupDataSource
import com.example.qevin.domain.model.DeletionFailure
import com.example.qevin.domain.model.DeletionResult
import com.example.qevin.domain.model.DeletionStep
import com.example.qevin.domain.model.PasswordCheck
import com.example.qevin.domain.repository.AccountDeletionRepository
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.MessageRepository
import com.example.qevin.domain.repository.PresenceRepository
import com.example.qevin.domain.repository.RecentSearchRepository
import com.example.qevin.domain.repository.SafetyNumberRepository
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import com.example.qevin.data.outbox.HiddenMessageDao
import com.example.qevin.domain.repository.PrivacySettingsRepository

/** Never logs ids, names or passwords. Only class names and Firestore codes. */
@Singleton
class AccountDeletionRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val authDataSource: FirebaseAuthDataSource,
    private val accountData: FirestoreAccountDataSource,
    private val groupData: FirestoreGroupDataSource,
    private val presenceRepository: PresenceRepository,
    private val outboxDao: OutboxDao,
    private val hiddenMessageDao: HiddenMessageDao,
    private val outboxScheduler: OutboxScheduler,
    private val keyStore: TinkKeysetStore,
    private val unlockStore: BackupUnlockStore,
    private val reminders: BackupReminderStore,
    private val recentSearches: RecentSearchRepository,
    private val safetyNumbers: SafetyNumberRepository,
    private val messages: MessageRepository,
    private val keyRepository: EncryptionKeyRepository,
    private val privacySettings: PrivacySettingsRepository

) : AccountDeletionRepository {

    private val prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private val _pending = MutableStateFlow(prefs.getString(KEY_UID, null))
    override val pending: StateFlow<String?> = _pending.asStateFlow()

    private val _step = MutableStateFlow<DeletionStep?>(null)
    override val step: StateFlow<DeletionStep?> = _step.asStateFlow()

    // --------------------------------------------------
    // CHECK
    // --------------------------------------------------

    override suspend fun verifyPassword(password: String): PasswordCheck =
        try {
            when {
                authDataSource.currentFirebaseUser == null -> PasswordCheck.Failed
                !authDataSource.hasPasswordSignIn() -> PasswordCheck.NoPassword
                else -> {
                    authDataSource.reauthenticateWithPassword(password)
                    PasswordCheck.Ok
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: FirebaseAuthInvalidCredentialsException) {
            PasswordCheck.WrongPassword
        } catch (exception: FirebaseTooManyRequestsException) {
            PasswordCheck.TooManyAttempts
        } catch (exception: FirebaseNetworkException) {
            PasswordCheck.Offline
        } catch (exception: Exception) {
            Log.w(TAG, "Password check failed: ${describe(exception)}")
            PasswordCheck.Failed
        }

    // --------------------------------------------------
    // DELETE
    // --------------------------------------------------

    override suspend fun delete(uid: String): DeletionResult = mutex.withLock {
        val signedIn = authDataSource.currentFirebaseUser?.uid
        val stored = prefs.getString(KEY_UID, null)

        if (stored != null && stored != uid) {
            return@withLock DeletionResult.Failed(DeletionStep.STOPPING_SENDS, DeletionFailure.BUSY)
        }
        val phase = if (stored == uid) prefs.getInt(KEY_PHASE, PHASE_STARTED) else PHASE_STARTED

        if (phase < PHASE_ACCOUNT_DELETED && signedIn != uid) {
            return@withLock DeletionResult.Failed(
                DeletionStep.STOPPING_SENDS, DeletionFailure.NOT_SIGNED_IN
            )
        }
        if (stored == null) {
            val saved = prefs.edit().putString(KEY_UID, uid).putInt(KEY_PHASE, PHASE_STARTED).commit()
            if (!saved) {
                return@withLock DeletionResult.Failed(DeletionStep.STOPPING_SENDS, DeletionFailure.UNKNOWN)
            }
        }
        _pending.value = uid

        var current = DeletionStep.STOPPING_SENDS
        try {
            if (phase < PHASE_ACCOUNT_DELETED) {
                current = DeletionStep.REMOVING_ACCOUNT
                _step.value = current
                check(prefs.edit().putBoolean(KEY_REMOVING, true).commit()) {
                    "Could not save progress."
                }
                try {
                    authDataSource.deleteCurrentUser()
                    //****
                   // android.os.Process.killProcess(android.os.Process.myPid())
                } catch (exception: Exception) {
                    // Offline or cancelled: the result is unknown, so keep the note.
                    if (exception !is FirebaseNetworkException &&
                        exception !is CancellationException
                    ) {
                        prefs.edit().remove(KEY_REMOVING).commit()
                    }
                    throw exception
                }
                setPhase(PHASE_ACCOUNT_DELETED)
            }

            if (phase < PHASE_ACCOUNT_DELETED) {
                current = DeletionStep.REMOVING_ACCOUNT
                _step.value = current
                authDataSource.deleteCurrentUser()
                //***
               // android.os.Process.killProcess(android.os.Process.myPid())
                setPhase(PHASE_ACCOUNT_DELETED)
            }

            current = DeletionStep.CLEANING_PHONE
            _step.value = current
            wipePhone(uid)
            keyRepository.clear()
            clearMarker()
            DeletionResult.Done
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Account deletion failed at $current: ${describe(exception)}")
            DeletionResult.Failed(current, classify(exception))
        } finally {
            _step.value = null
        }
    }

    override suspend fun finishPhoneCleanupIfNeeded() {
        mutex.withLock {
            val uid = prefs.getString(KEY_UID, null) ?: return
            try {
                if (prefs.getInt(KEY_PHASE, PHASE_STARTED) < PHASE_ACCOUNT_DELETED) {
                    if (!prefs.getBoolean(KEY_REMOVING, false)) return
                    if (authDataSource.accountStillExists(uid)) {
                        prefs.edit().remove(KEY_REMOVING).commit()
                        return
                    }
                    setPhase(PHASE_ACCOUNT_DELETED)
                }
                wipePhone(uid)
                keyRepository.clear()
                clearMarker()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "Phone cleanup failed: ${describe(exception)}")
            }
        }
    }

    override fun cancel(uid: String) {
        if (_step.value != null) return
        if (prefs.getString(KEY_UID, null) != uid) return
        if (prefs.getInt(KEY_PHASE, PHASE_STARTED) >= PHASE_ACCOUNT_DELETED) return
        clearMarker()
    }

    // --------------------------------------------------

    private suspend fun wipePhone(uid: String) = withContext(Dispatchers.IO) {
        keyStore.delete(uid)
        unlockStore.clear(uid)
        reminders.clear(uid)
        recentSearches.clear(uid)
        safetyNumbers.clearAllVerified(uid)
        outboxDao.deleteAllFor(uid)
        hiddenMessageDao.deleteAllFor(uid)
        privacySettings.clear(uid)
        messages.clearLocalCaches()
    }

    private fun setPhase(phase: Int) {
        check(prefs.edit().putInt(KEY_PHASE, phase).commit()) { "Could not save progress." }
    }

    private fun clearMarker() {
        prefs.edit().clear().commit()
        _pending.value = null
    }

    private fun classify(exception: Exception): DeletionFailure = when (exception) {
        is FirebaseAuthRecentLoginRequiredException -> DeletionFailure.REQUIRES_RECENT_LOGIN
        is FirebaseNetworkException -> DeletionFailure.OFFLINE
        is FirebaseFirestoreException -> when (exception.code) {
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> DeletionFailure.OFFLINE
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> DeletionFailure.PERMISSION
            else -> DeletionFailure.UNKNOWN
        }
        else -> DeletionFailure.UNKNOWN
    }

    private fun describe(exception: Exception): String =
        if (exception is FirebaseFirestoreException) {
            "Firestore ${exception.code}"
        } else {
            exception.javaClass.simpleName
        }

    private companion object {
        const val TAG = "QEVIN_DELETE"
        const val PREFS_FILE = "qevin_account_deletion"
        const val KEY_UID = "uid"
        const val KEY_PHASE = "phase"
        const val PHASE_STARTED = 0
        const val PHASE_SERVER_DONE = 1
        const val PHASE_ACCOUNT_DELETED = 2

        const val KEY_REMOVING = "removing_account"
    }
}