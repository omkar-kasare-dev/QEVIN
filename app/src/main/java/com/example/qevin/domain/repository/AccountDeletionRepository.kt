package com.example.qevin.domain.repository

import com.example.qevin.domain.model.DeletionResult
import com.example.qevin.domain.model.DeletionStep
import com.example.qevin.domain.model.PasswordCheck
import kotlinx.coroutines.flow.StateFlow

interface AccountDeletionRepository {
    /** The account whose deletion has started and is not finished. Survives restarts. */
    val pending: StateFlow<String?>

    /** The step in progress, or null when nothing is running. */
    val step: StateFlow<DeletionStep?>

    /** Re-checks the password. Changes nothing. Always call before [delete]. */
    suspend fun verifyPassword(password: String): PasswordCheck

    /** Runs or resumes the deletion. Every step can be repeated safely. */
    suspend fun delete(uid: String): DeletionResult

    /** Finishes the phone cleanup when the login was already deleted. Call at app start. */
    suspend fun finishPhoneCleanupIfNeeded()

    /** Drops a pending deletion that has not removed the login yet. */
    fun cancel(uid: String)
}