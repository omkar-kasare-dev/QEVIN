package com.example.qevin.data.remote
/*
import com.example.qevin.domain.model.ParticipantProfile
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestorePhoneLookupDataSource @Inject constructor(
    firestore: FirebaseFirestore
) {

    private val usersCollection = firestore.collection("users")

    /** phone number -> profile, for registered users other than [currentUid]. */
    suspend fun findRegistered(
        phoneNumbers: Collection<String>,
        currentUid: String
    ): Map<String, ParticipantProfile> = coroutineScope {

        val limiter = Semaphore(MAX_PARALLEL)

        phoneNumbers
            .distinct()
            .take(MAX_NUMBERS)
            .chunked(WHERE_IN_LIMIT) // whereIn accepts at most 30 values
            .map { chunk ->
                async {
                    limiter.withPermit {
                        usersCollection
                            .whereIn("phoneNumber", chunk)
                            .get()
                            .await()
                            .documents
                    }
                }
            }
            .awaitAll()
            .flatten()
            .mapNotNull { document ->
                if (document.id == currentUid) return@mapNotNull null

                val phone = document.getString("phoneNumber")
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null

                phone to ParticipantProfile(
                    uid = document.id,
                    displayName = document.getString("displayName").orEmpty(),
                    username = document.getString("username")?.takeIf { it.isNotBlank() },
                    photoUrl = document.getString("photoUrl")?.takeIf {
                        it.startsWith("http://") || it.startsWith("https://")
                    }
                )
            }
            .toMap()
    }

    private companion object {
        const val WHERE_IN_LIMIT = 30
        const val MAX_PARALLEL = 5
        const val MAX_NUMBERS = 1_500
    }
}

 */

import com.example.qevin.domain.model.ParticipantProfile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestorePhoneLookupDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    private val users = firestore.collection("users")
    private val phoneIndex = firestore.collection("phoneIndex")

    /** Saves your email and phone privately, and indexes your verified number. */
    suspend fun publishMyContact(uid: String) {
        val user = auth.currentUser?.takeIf { it.uid == uid } ?: return
        // A fresh token carries a newly verified phone number.
        user.getIdToken(true).await()
        val phone = user.phoneNumber?.takeIf { it.isNotBlank() }

        val batch = firestore.batch()
        batch.set(
            users.document(uid).collection("private").document("account"),
            mapOf("email" to user.email, "phoneNumber" to phone)
        )
        if (phone != null) batch.set(phoneIndex.document(phone), mapOf("uid" to uid))
        batch.commit().await()
    }

    /** phone number -> profile, for registered users other than [currentUid]. */
    suspend fun findRegistered(
        phoneNumbers: Collection<String>,
        currentUid: String
    ): Map<String, ParticipantProfile> = coroutineScope {

        val limiter = Semaphore(MAX_PARALLEL)

        val owners: Map<String, String> = phoneNumbers
            .distinct()
            .take(MAX_NUMBERS)
            .map { phone ->
                async {
                    limiter.withPermit {
                        phoneIndex.document(phone).get().await()
                            .getString("uid")
                            ?.let { phone to it }
                    }
                }
            }
            .awaitAll()
            .filterNotNull()
            .filter { it.second != currentUid }
            .toMap()

        val profiles = owners.values.distinct()
            .chunked(WHERE_IN_LIMIT)
            .flatMap { chunk ->
                users.whereIn(FieldPath.documentId(), chunk).get().await().documents
            }
            .associate { document ->
                document.id to ParticipantProfile(
                    uid = document.id,
                    displayName = document.getString("displayName").orEmpty(),
                    username = document.getString("username")?.takeIf { it.isNotBlank() },
                    photoUrl = document.getString("photoUrl")?.takeIf {
                        it.startsWith("http://") || it.startsWith("https://")
                    }
                )
            }

        owners.mapNotNull { (phone, uid) -> profiles[uid]?.let { phone to it } }.toMap()
    }

    private companion object {
        const val WHERE_IN_LIMIT = 30
        const val MAX_PARALLEL = 10
        const val MAX_NUMBERS = 1_500
    }
}