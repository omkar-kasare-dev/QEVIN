package com.example.qevin.data.repository

import android.content.Context
import com.example.qevin.domain.repository.PrivacySettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PrivacySettingsRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context
) : PrivacySettingsRepository {

    private val prefs = context.getSharedPreferences("qevin_privacy", Context.MODE_PRIVATE)
    private val changes = MutableStateFlow(0)

    override fun readReceiptsEnabled(uid: String): Boolean =
        prefs.getBoolean(receiptsKey(uid), true)

    override fun observeReadReceipts(uid: String): Flow<Boolean> =
        changes.map { readReceiptsEnabled(uid) }.distinctUntilChanged()

    override fun setReadReceipts(uid: String, enabled: Boolean) {
        prefs.edit().putBoolean(receiptsKey(uid), enabled).apply()
        changes.update { it + 1 }
    }

    override fun onlineStatusEnabled(uid: String): Boolean =
        prefs.getBoolean(onlineKey(uid), true)

    override fun observeOnlineStatus(uid: String): Flow<Boolean> =
        changes.map { onlineStatusEnabled(uid) }.distinctUntilChanged()

    override fun setOnlineStatus(uid: String, enabled: Boolean) {
        prefs.edit().putBoolean(onlineKey(uid), enabled).apply()
        changes.update { it + 1 }
    }

    override fun clear(uid: String) {
        prefs.edit().remove(receiptsKey(uid)).remove(onlineKey(uid)).commit()
        changes.update { it + 1 }
    }

    private fun onlineKey(uid: String) = "online_status_$uid"

    private fun receiptsKey(uid: String) = "read_receipts_$uid"
}