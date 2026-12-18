package one.aozora.darkhour.buildlogic

/** Parses and validates release notes sections from CHANGELOG.md. */
object ChangelogParser {
    const val MAX_PLAY_RELEASE_NOTES_LENGTH: Int = 500

    /** Extracts and validates the changelog section for [versionName] against [maxLength]. */
    fun extractReleaseNotes(
        changelogText: String,
        versionName: String,
        maxLength: Int = MAX_PLAY_RELEASE_NOTES_LENGTH,
    ): String {
        val trimmedVersion = versionName.trim()
        require(trimmedVersion.isNotEmpty()) { "versionName must not be blank" }

        val normalized = changelogText.replace("\r\n", "\n").replace("\r", "\n")
        val heading = Regex(
            "^##[ \\t]+\\[?${Regex.escape(trimmedVersion)}\\]?(?:[ \\t]+-[ \\t]+.*)?[ \\t]*$",
            RegexOption.MULTILINE,
        )
        val match = heading.find(normalized)
            ?: throw IllegalArgumentException("No changelog section found for '$trimmedVersion' in CHANGELOG.md")

        val start = match.range.last + 1
        val nextHeading = Regex("^##[ \\t]+", RegexOption.MULTILINE).find(normalized, startIndex = start)
        val body = if (nextHeading != null) {
            normalized.substring(start, nextHeading.range.first)
        } else {
            normalized.substring(start)
        }.trim()

        if (body.isEmpty()) {
            throw IllegalArgumentException("Changelog section for '$trimmedVersion' in CHANGELOG.md is empty")
        }
        if (body.length > maxLength) {
            throw IllegalArgumentException(
                "Release notes for '$trimmedVersion' are ${body.length} characters, " +
                    "exceeding Google Play's $maxLength-character limit by ${body.length - maxLength} characters.",
            )
        }
        return body
    }
}
