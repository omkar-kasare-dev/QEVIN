package com.example.qevin.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remembers which safety number you confirmed for each contact, on this device
 * only. Holds public data (the number), no secrets.
 */
@Singleton
class VerifiedContactStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    }

    fun get(myUid: String, otherUid: String): String? =
        prefs.getString(entry(myUid, otherUid), null)

    fun save(myUid: String, otherUid: String, digits: String) {
        prefs.edit().putString(entry(myUid, otherUid), digits).commit()
    }

    fun clear(myUid: String, otherUid: String) {
        prefs.edit().remove(entry(myUid, otherUid)).commit()
    }

    private fun entry(myUid: String, otherUid: String) = "verified_${myUid}_$otherUid"

    private companion object {
        const val PREFS_FILE = "qevin_verified_contacts"
    }
}