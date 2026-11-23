package com.autonoumus.ai.aitutormathhelpertimeline.domain.model

/** YouTube links typed or pasted by the student (YouTube Summary). */
object YoutubeLink {
    /** youtube.com/watch?v=..., youtu.be/..., youtube.com/shorts/..., youtube.com/live/... */
    private val PATTERN = Regex(
        """(https?://)?(www\.|m\.)?(youtube\.com/(watch\?v=|shorts/|live/)|youtu\.be/)[A-Za-z0-9_\-]{6,}[^\s]*""",
    )

    /** First YouTube link in [text], as an https link (what the backend expects), or null. */
    fun find(text: String): String? {
        val found = PATTERN.find(text)?.value ?: return null
        return "https://" + found.removePrefix("https://").removePrefix("http://")
    }
}
