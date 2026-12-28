package com.example.qevin.data.remote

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
import com.google.firebase.firestore.FieldValue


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

        // Remove copies left on the public profile by older versions.
        val profile = users.document(uid).get().await()
        if (profile.getString("email") != null || profile.getString("phoneNumber") != null) {
            users.document(uid).update(
                mapOf("email" to FieldValue.delete(), "phoneNumber" to FieldValue.delete())
            ).await()
        }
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