package au.com.shiftyjelly.pocketcasts.selfupdate

/**
 * Compares dot-separated version strings, e.g. a GitHub release tag
 * ("v8.26.5") against the installed [android BuildConfig.VERSION_NAME] ("8.26.4").
 *
 * Comparison is segment-wise and numeric, not lexicographic: "8.26.10" is newer
 * than "8.26.5". A leading "v"/"V" is ignored. Each segment is a plain integer or
 * an integer with an "-rc-N" suffix (the fork's release grammar): segments with
 * equal integers order by suffix — no suffix ranks highest, then rc-N by N — so
 * "8.27-rc-4" is newer than "8.27-rc-3" and "8.27" newer than "8.27-rc-3".
 * A segment that doesn't match that grammar makes the whole version unparseable,
 * which never counts as newer (so a malformed release can't trigger a bogus update).
 */
object VersionComparator {

    private val segmentPattern = Regex("""(\d+)(?:-rc-(\d+))?""")

    /** True only when [releaseVersion] is strictly newer than [installedVersion]. */
    fun isNewer(releaseVersion: String, installedVersion: String): Boolean {
        val release = parse(releaseVersion) ?: return false
        val installed = parse(installedVersion) ?: return false
        val length = maxOf(release.size, installed.size)
        for (index in 0 until length) {
            val releaseSegment = release.getOrElse(index) { Segment(0, null) }
            val installedSegment = installed.getOrElse(index) { Segment(0, null) }
            val byNumber = releaseSegment.number.compareTo(installedSegment.number)
            if (byNumber != 0) return byNumber > 0
            val byRc = compareRc(releaseSegment.rc, installedSegment.rc)
            if (byRc != 0) return byRc > 0
        }
        return false
    }

    /** Splits into segments, or null when blank/unparseable. */
    private fun parse(version: String): List<Segment>? {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isEmpty()) return null
        return cleaned.split(".").map { segment ->
            val match = segmentPattern.matchEntire(segment.trim()) ?: return null
            val rc = match.groupValues[2]
            Segment(
                number = match.groupValues[1].toIntOrNull() ?: return null,
                rc = if (rc.isEmpty()) null else rc.toIntOrNull() ?: return null,
            )
        }
    }

    /** Null (no rc suffix) ranks highest; rc-N orders by N. */
    private fun compareRc(releaseRc: Int?, installedRc: Int?): Int = when {
        releaseRc == null && installedRc == null -> 0
        releaseRc == null -> 1
        installedRc == null -> -1
        else -> releaseRc.compareTo(installedRc)
    }
}

private data class Segment(val number: Int, val rc: Int?)
