package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

/** Saved per account on this phone. */
interface PrivacySettingsRepository {
    fun readReceiptsEnabled(uid: String): Boolean
    fun observeReadReceipts(uid: String): Flow<Boolean>
    fun setReadReceipts(uid: String, enabled: Boolean)
    fun clear(uid: String)
}