package app.tunebox.core.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

// Null-safe walking of InnerTube's deeply nested JSON: a missing key gives null, not an error.

internal fun JsonElement?.path(vararg keys: Any): JsonElement? =
    keys.fold(this) { element, key ->
        when (key) {
            is String -> (element as? JsonObject)?.get(key)
            is Int -> (element as? JsonArray)?.getOrNull(key)
            else -> null
        }
    }

internal fun JsonElement?.array(): List<JsonElement> = (this as? JsonArray).orEmpty()

internal fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.contentOrNull

internal fun JsonElement.text(): String = path("text")?.jsonPrimitive?.contentOrNull.orEmpty()

/** All the `runs` of a text object joined: `{"runs":[{"text":"a"},{"text":"b"}]}` → "ab". */
internal fun JsonElement?.runsText(): String = path("runs").array().joinToString("") { it.text() }

/** The largest thumbnail's URL from a `thumbnails` array's parent. */
internal fun JsonElement?.largestThumbnail(): String? =
    path("thumbnails").array().lastOrNull()?.path("url")?.string()

/** A run or endpoint's `browseEndpoint` page type, e.g. MUSIC_PAGE_TYPE_ALBUM. */
internal fun JsonElement?.pageType(): String? = path(
    "browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType",
).string()
