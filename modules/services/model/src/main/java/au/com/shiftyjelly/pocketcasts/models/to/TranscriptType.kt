package au.com.shiftyjelly.pocketcasts.models.to

enum class TranscriptType(
    private val associatedMimeTypes: Set<String>,
) {
    Vtt(
        associatedMimeTypes = setOf("text/vtt"),
    ),
    Srt(
        associatedMimeTypes = setOf("application/srt", "application/x-subrip"),
    ),
    Json(
        associatedMimeTypes = setOf("application/json"),
    ),
    Html(
        associatedMimeTypes = setOf("text/html"),
    ),
    ;

    companion object {
        fun fromMimeType(value: String): TranscriptType? {
            val lowercaseValue = value.lowercase()
            return entries.firstOrNull { lowercaseValue in it.associatedMimeTypes }
        }
    }
}
