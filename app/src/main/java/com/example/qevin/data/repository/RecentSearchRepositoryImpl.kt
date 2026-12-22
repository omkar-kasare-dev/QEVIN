package com.example.qevin.data.repository

import android.content.Context
import com.example.qevin.domain.repository.RecentSearchRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import javax.inject.Inject
import javax.inject.Singleton

/** Search words are kept on this device only. Never logged. */
@Singleton
class RecentSearchRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : RecentSearchRepository {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    }

    private val lock = Any()

    // Bumped after every write so observers read again.
    private val changes = MutableStateFlow(0)

    override fun observe(uid: String): Flow<List<String>> =
        changes
            .map { read(uid) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    override suspend fun add(uid: String, term: String) {
        val clean = term.trim().take(MAX_LENGTH)
        if (clean.length < MIN_LENGTH) return

        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val updated = listOf(clean) +
                        read(uid).filterNot { it.equals(clean, ignoreCase = true) }
                write(uid, updated.take(MAX_ENTRIES))
            }
        }
        changes.update { it + 1 }
    }

    override suspend fun remove(uid: String, term: String) {
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                write(uid, read(uid).filterNot { it == term })
            }
        }
        changes.update { it + 1 }
    }

    override suspend fun clear(uid: String) {
        withContext(Dispatchers.IO) {
            synchronized(lock) { prefs.edit().remove(key(uid)).commit() }
        }
        changes.update { it + 1 }
    }

    private fun read(uid: String): List<String> {
        val raw = prefs.getString(key(uid), null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length())
                .mapNotNull { array.optString(it).takeIf { value -> value.isNotBlank() } }
        } catch (exception: JSONException) {
            emptyList()
        }
    }

    private fun write(uid: String, terms: List<String>) {
        prefs.edit().putString(key(uid), JSONArray(terms).toString()).commit()
    }

    private fun key(uid: String) = "recent_$uid"

    private companion object {
        const val PREFS_FILE = "qevin_recent_searches"
        const val MAX_ENTRIES = 8
        const val MIN_LENGTH = 2
        const val MAX_LENGTH = 40
    }
}