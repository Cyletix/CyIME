package com.kingzcheung.xime.ui.caption

/**
 * How the caption page lays out the words, chosen in 「更多 → 显示」 and remembered (user 2026-11-30:
 * the layout must not follow the screen turning; landscape lanes left a tablet nearly empty).
 * Turning the screen only reflows the chosen layout. Display names live in CaptionStrings.
 */
enum class CaptionDisplay(val key: String) {
    /** Full-width running text; a name appears only when the speaker changes. */
    CONTINUOUS("continuous"),
    /** One bubble per message, like a chat. */
    CHAT("chat"),
    /** One single-line lane per speaker on a time axis (who talked over whom). */
    TIMELINE("timeline");

    companion object {
        val DEFAULT = CONTINUOUS
        fun fromKey(key: String?): CaptionDisplay = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
