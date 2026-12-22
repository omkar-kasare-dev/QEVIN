package com.example.qevin.data.repository

import android.util.Log
import com.example.qevin.domain.repository.RecipientKeyCheckRepository
import com.example.qevin.domain.repository.RecipientKeyStatus
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecipientKeyCheckRepositoryImpl @Inject constructor(
    private val directory: PublicKeyDirectory
) : RecipientKeyCheckRepository {

    override suspend fun check(uid: String): RecipientKeyStatus =
        try {
            when (directory.lookup(listOf(uid), maxAgeMs = 0L)[uid]) {
                is KeyLookup.Found -> RecipientKeyStatus.AVAILABLE
                KeyLookup.Missing -> RecipientKeyStatus.MISSING
                KeyLookup.Invalid -> RecipientKeyStatus.INVALID
                null -> RecipientKeyStatus.UNKNOWN
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w("QEVIN_E2EE", "Recipient key check failed: ${exception.javaClass.simpleName}")
            RecipientKeyStatus.UNKNOWN
        }
}