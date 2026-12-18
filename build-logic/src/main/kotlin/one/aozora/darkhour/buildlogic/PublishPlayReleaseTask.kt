package one.aozora.darkhour.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/** Uploads the signed release AAB, mapping file, and CHANGELOG notes to Google Play. */
abstract class PublishPlayReleaseTask : DefaultTask() {
    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val versionName: Property<String>

    @get:Input
    abstract val versionCode: Property<Int>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val changelogFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val bundleFile: RegularFileProperty

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mappingFile: RegularFileProperty

    @get:Input
    abstract val track: Property<String>

    @get:Input
    abstract val locale: Property<String>

    @get:Input
    abstract val releaseStatus: Property<String>

    @get:Input
    abstract val changesNotSentForReview: Property<Boolean>

    @get:Input
    abstract val dryRun: Property<Boolean>

    @get:Input
    abstract val serviceAccountPath: Property<String>

    @get:Internal
    abstract val rootDir: DirectoryProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun publish() {
        val targetTrack = track.get().trim()
        if (targetTrack.isEmpty()) {
            throw GradleException("Play track (-PplayTrack) must not be blank.")
        }

        val status = releaseStatus.get().trim()
        if (status !in VALID_RELEASE_STATUSES) {
            throw GradleException(
                "Invalid release status '$status'. Expected one of: ${VALID_RELEASE_STATUSES.joinToString(", ")}.",
            )
        }

        val version = versionName.get()
        val notes = try {
            ChangelogParser.extractReleaseNotes(
                changelogText = changelogFile.get().asFile.readText(Charsets.UTF_8),
                versionName = version,
            )
        } catch (e: IllegalArgumentException) {
            throw GradleException(e.message ?: "Failed to extract release notes", e)
        }

        val aab = bundleFile.get().asFile
        if (!aab.isFile) {
            throw GradleException("Release bundle not found at ${aab.absolutePath}.")
        }
        if (!PlayPublisherClient.isSignedBundle(aab)) {
            throw GradleException(
                "Release bundle at ${aab.absolutePath} is unsigned. Configure keystore.properties before publishing to Google Play.",
            )
        }

        val mapping = mappingFile.orNull?.asFile?.takeIf { it.isFile && it.length() > 0L }

        val configuredPath = serviceAccountPath.get().trim()
        val serviceAccountFile = File(configuredPath).let { candidate ->
            if (candidate.isAbsolute) candidate else rootDir.get().asFile.resolve(configuredPath)
        }

        logger.lifecycle("Google Play release summary:")
        logger.lifecycle("  Package:       ${packageName.get()}")
        logger.lifecycle("  Version:       $version (${versionCode.get()})")
        logger.lifecycle("  Track:         $targetTrack ($status)")
        logger.lifecycle("  Locale:        ${locale.get()}")
        logger.lifecycle("  Auto-review:   ${!changesNotSentForReview.get()}")
        logger.lifecycle("  Bundle:        ${aab.absolutePath} (${aab.length()} bytes)")
        logger.lifecycle(
            "  Mapping:       ${mapping?.let { "${it.absolutePath} (${it.length()} bytes)" } ?: "none"}",
        )
        logger.lifecycle(
            "  Release notes (${notes.length}/${ChangelogParser.MAX_PLAY_RELEASE_NOTES_LENGTH} chars):\n$notes",
        )

        if (dryRun.get()) {
            logger.lifecycle("Dry run enabled (-PplayDryRun=true); skipping Google Play upload.")
            return
        }

        if (!serviceAccountFile.isFile) {
            throw GradleException(
                "Google Play service account key not found at ${serviceAccountFile.absolutePath}. " +
                    "Place it at keys/play-service-account.json, pass -PplayServiceAccount=/path/to/key.json, " +
                    "or set PLAY_SERVICE_ACCOUNT_FILE.",
            )
        }

        try {
            PlayPublisherClient.publish(
                request = PlayReleaseRequest(
                    packageName = packageName.get(),
                    versionName = version,
                    expectedVersionCode = versionCode.get(),
                    track = targetTrack,
                    locale = locale.get().trim(),
                    releaseStatus = status,
                    releaseNotes = notes,
                    changesNotSentForReview = changesNotSentForReview.get(),
                    bundleFile = aab,
                    mappingFile = mapping,
                    serviceAccountFile = serviceAccountFile,
                ),
                logger = { message -> logger.lifecycle(message) },
            )
        } catch (e: Exception) {
            throw GradleException("Google Play publish failed: ${e.message}", e)
        }
    }

    private companion object {
        val VALID_RELEASE_STATUSES = setOf("completed", "draft", "halted", "inProgress")
    }
}
