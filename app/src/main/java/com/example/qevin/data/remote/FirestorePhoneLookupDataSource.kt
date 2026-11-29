package com.example.qevin.data.remote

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