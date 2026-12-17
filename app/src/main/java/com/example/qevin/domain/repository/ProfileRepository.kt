package com.example.qevin.domain.repository

import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

interface ProfileRepository {

    suspend fun createProfile(
        profile: UserProfile
    ): Result<Unit>


    suspend fun ensureProfile(
        profile: UserProfile
    ): Result<Boolean>

    suspend fun getProfile(
        uid: String
    ): Result<UserProfile?>

    fun observeProfile(
        uid: String
    ): Flow<UserProfile?>

    suspend fun updateProfile(
        profile: UserProfile
    ): Result<Unit>

    suspend fun isUsernameAvailable(
        username: String,
        currentUid: String
    ): Result<Boolean>

    //----------
    suspend fun getParticipantProfiles(uids: Collection<String>): Result<List<ParticipantProfile>>

    /**
     * Live profiles for [uids], keyed by uid. A uid with no profile is absent.
     * The flow throws on Firestore errors; collectors should use .catch.
     */
    fun observeParticipantProfiles(uids: Collection<String>): Flow<Map<String, ParticipantProfile>>
}
