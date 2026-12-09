package app.tunebox.core.model

/** How the mini player (the song playing, above the tabs) looks. */
enum class MiniPlayerStyle(val label: String, val description: String) {
    PILLS("Two pills", "The song in its own floating pill above the tabs"),
    CARD("One card", "The song and the tabs together in one floating card"),
    BUBBLE("Bubble", "A round cover beside the tabs: tap to open the player, hold to pause"),
}
