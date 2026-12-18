package one.aozora.darkhour.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Validates that CHANGELOG.md has a release notes section within Play Console's character limit. */
abstract class ValidateReleaseNotesTask : DefaultTask() {
    @get:Input
    abstract val versionName: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val changelogFile: RegularFileProperty

    @TaskAction
    fun validate() {
        val version = versionName.get()
        val changelogText = changelogFile.get().asFile.readText(Charsets.UTF_8)
        val notes = try {
            ChangelogParser.extractReleaseNotes(changelogText, version)
        } catch (e: IllegalArgumentException) {
            throw GradleException(e.message ?: "Failed to validate release notes", e)
        }
        logger.lifecycle(
            "Validated release notes for $version (${notes.length}/${ChangelogParser.MAX_PLAY_RELEASE_NOTES_LENGTH} chars).",
        )
    }
}
