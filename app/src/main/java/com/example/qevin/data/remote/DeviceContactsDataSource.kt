package com.example.qevin.data.remote

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.example.qevin.domain.model.DeviceContact
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceContactsDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private class Entry(val name: String) {
        val numbers = LinkedHashSet<String>()
    }

    suspend fun readContacts(): List<DeviceContact> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            Phone.CONTACT_ID,
            Phone.DISPLAY_NAME_PRIMARY,
            Phone.NUMBER,
            Phone.NORMALIZED_NUMBER
        )

        val byContact = LinkedHashMap<Long, Entry>()

        context.contentResolver.query(
            Phone.CONTENT_URI,
            projection,
            null,
            null,
            "${Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(Phone.CONTACT_ID)
            val nameIndex = cursor.getColumnIndexOrThrow(Phone.DISPLAY_NAME_PRIMARY)
            val numberIndex = cursor.getColumnIndexOrThrow(Phone.NUMBER)
            val normalizedIndex = cursor.getColumnIndexOrThrow(Phone.NORMALIZED_NUMBER)

            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIndex)?.trim().orEmpty()
                if (name.isEmpty()) continue

                val number = normalize(
                    normalized = cursor.getString(normalizedIndex),
                    raw = cursor.getString(numberIndex)
                ) ?: continue

                byContact
                    .getOrPut(cursor.getLong(idIndex)) { Entry(name) }
                    .numbers += number
            }
        }

        byContact.map { (id, entry) ->
            DeviceContact(id = id, name = entry.name, numbers = entry.numbers.toList())
        }
    }

    /**
     * Returns "+<digits>" or null. Never guesses a country code: a local
     * number with no normalised value and no "+" or "00" is dropped.
     */
    private fun normalize(normalized: String?, raw: String?): String? {
        fun clean(value: String?): String? {
            val text = value?.trim().orEmpty()
            val digits = text.filter { it.isDigit() }
            val international = when {
                text.startsWith("+") -> "+$digits"
                text.startsWith("00") -> "+${digits.removePrefix("00")}"
                else -> return null
            }
            // "+" plus 8 to 15 digits.
            return international.takeIf { it.length in 9..16 }
        }

        return clean(normalized) ?: clean(raw)
    }
}