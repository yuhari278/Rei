package app.tunebox.core.model

/** How good (and how big) the audio streams are. Roughly YouTube Music's own levels. */
enum class AudioQuality(val label: String, val description: String) {
    HIGH("High", "Up to 160 kbps, about 1.2 MB a minute"),
    NORMAL("Normal", "About 70 kbps, about 0.5 MB a minute"),
    LOW("Low", "About 50 kbps, about 0.4 MB a minute"),
}
