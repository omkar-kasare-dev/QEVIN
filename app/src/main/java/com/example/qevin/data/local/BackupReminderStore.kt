package com.example.qevin.data.local


import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** When to ask again about backing up. Holds no secrets, only counts and times. */
@Singleton
class BackupReminderStore @Inject constructor(
    @ApplicationContext context: Context
) {

    private val prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    fun isDue(uid: String, now: Long = System.currentTimeMillis()): Boolean {
        val count = prefs.getInt("count_$uid", 0)
        if (count == 0) return true

        val elapsed = now - prefs.getLong("last_$uid", 0L)
        // A clock set back counts as due rather than blocking the reminder.
        return elapsed < 0 || elapsed >= intervalFor(count)
    }

    fun snooze(uid: String, now: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putInt("count_$uid", prefs.getInt("count_$uid", 0) + 1)
            .putLong("last_$uid", now)
            .apply()
    }


    fun clear(uid: String) {
        prefs.edit().remove("count_$uid").remove("last_$uid").commit()
    }

    private fun intervalFor(dismissals: Int): Long = when (dismissals) {
        1 -> DAY_MS
        2 -> 3 * DAY_MS
        else -> 7 * DAY_MS
    }

    private companion object {
        const val PREFS_FILE = "qevin_backup_reminder"
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}