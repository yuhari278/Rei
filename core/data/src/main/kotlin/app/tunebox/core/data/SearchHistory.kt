package app.tunebox.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.searchHistoryStore: DataStore<Preferences> by preferencesDataStore(name = "search_history")

/**
 * Recent searches, newest first, kept on the device. A small list in DataStore for now;
 * it moves into the Library database when that's built.
 */
class SearchHistory(context: Context) {
    private val store = context.applicationContext.searchHistoryStore

    val queries: Flow<List<String>> = store.data.map { decode(it[QUERIES]) }

    /** Put [query] first, dropping an older copy (any letter case) and anything past the limit. */
    suspend fun add(query: String) {
        val clean = query.trim().replace('\n', ' ')
        if (clean.isEmpty()) return
        store.edit { prefs ->
            val rest = decode(prefs[QUERIES]).filterNot { it.equals(clean, ignoreCase = true) }
            prefs[QUERIES] = encode(listOf(clean) + rest.take(MAX - 1))
        }
    }

    suspend fun remove(query: String) {
        store.edit { prefs -> prefs[QUERIES] = encode(decode(prefs[QUERIES]) - query) }
    }

    suspend fun clear() {
        store.edit { it.remove(QUERIES) }
    }

    private companion object {
        const val MAX = 20
        val QUERIES = stringPreferencesKey("queries")

        // One query per line; queries never contain line breaks (add() replaces them).
        fun encode(queries: List<String>): String = queries.joinToString("\n")
        fun decode(value: String?): List<String> = value?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
    }
}
