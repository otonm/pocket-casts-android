package au.com.shiftyjelly.pocketcasts.selfupdate

/**
 * Compares dot-separated numeric version strings, e.g. a GitHub release tag
 * ("v8.26.5") against the installed [android BuildConfig.VERSION_NAME] ("8.26.4").
 *
 * Comparison is segment-wise and numeric, not lexicographic: "8.26.10" is newer
 * than "8.26.5". A leading "v"/"V" is ignored. Segments with a suffix compare
 * by their leading integer ("27-rc-3" → 27), so an rc-suffixed installed
 * version can still be offered a numeric release. Unparseable or blank input
 * never counts as newer (so a malformed release can't trigger a bogus update).
 */
object VersionComparator {

    /** True only when [releaseVersion] is strictly newer than [installedVersion]. */
    fun isNewer(releaseVersion: String, installedVersion: String): Boolean {
        val release = parse(releaseVersion) ?: return false
        val installed = parse(installedVersion) ?: return false
        val length = maxOf(release.size, installed.size)
        for (index in 0 until length) {
            val releaseSegment = release.getOrElse(index) { 0 }
            val installedSegment = installed.getOrElse(index) { 0 }
            if (releaseSegment != installedSegment) {
                return releaseSegment > installedSegment
            }
        }
        return false
    }

    /** Splits into numeric segments, or null when blank/unparseable. */
    private fun parse(version: String): List<Int>? {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isEmpty()) return null
        return cleaned.split(".").map { segment ->
            segment.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: return null
        }
    }
}
