package app.tunebox.core.innertube

import kotlinx.serialization.json.JsonObject

/** The signed-in account's name, handle and photo, from `account/account_menu`. */
data class AccountMenu(val name: String, val handle: String?, val photoUrl: String?)

object AccountParser {
    /** Null when the response has no active account: the session isn't signed in. */
    fun accountMenu(response: JsonObject): AccountMenu? {
        val header = response.path(
            "actions", 0, "openPopupAction", "popup", "multiPageMenuRenderer", "header", "activeAccountHeaderRenderer",
        ) ?: return null
        val name = header.path("accountName").runsText().ifBlank { return null }
        return AccountMenu(
            name = name,
            handle = (header.path("channelHandle").runsText().ifBlank { header.path("email").runsText() }).ifBlank { null },
            photoUrl = header.path("accountPhoto").largestThumbnail(),
        )
    }
}
