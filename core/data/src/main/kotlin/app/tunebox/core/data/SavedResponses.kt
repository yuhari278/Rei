package app.tunebox.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * YouTube's responses for a page, kept on the phone so the page can show at once next
 * time while it loads afresh. Saved as received and read with the same parsers, so a
 * saved copy can't drift from what the app understands.
 */
class SavedResponses(private val dir: File) {
    suspend fun save(name: String, responses: List<JsonObject>) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        // Written beside, then moved over: a crash mid-write leaves the old copy whole.
        val temp = File(dir, "$name.tmp")
        temp.writeText(JsonArray(responses).toString())
        temp.renameTo(File(dir, "$name.json"))
    }

    /** The responses saved as [name]; null if there are none or they can't be read. */
    suspend fun load(name: String): List<JsonObject>? = withContext(Dispatchers.IO) {
        val file = File(dir, "$name.json")
        if (!file.exists()) return@withContext null
        try {
            Json.parseToJsonElement(file.readText()).jsonArray.map { it.jsonObject }
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    /** Delete every saved page whose name contains [part]. */
    suspend fun delete(part: String) = withContext(Dispatchers.IO) {
        dir.listFiles()?.filter { part in it.name }?.forEach { it.delete() }
    }
}
