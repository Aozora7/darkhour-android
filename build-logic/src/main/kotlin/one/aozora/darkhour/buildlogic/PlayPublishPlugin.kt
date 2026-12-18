package one.aozora.darkhour.buildlogic

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

/** Registers Play Store changelog validation and release publishing tasks for the release variant. */
class PlayPublishPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.plugins.withId("com.android.application") {
            val androidComponents = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
            androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
                val mainOutput = variant.outputs.singleOrNull()
                    ?: variant.outputs.firstOrNull()
                    ?: error("No variant output found for ${variant.name}")

                val releaseVersionName = mainOutput.versionName.map { name ->
                    name?.takeIf(String::isNotBlank)
                        ?: error("versionName must be set on ${variant.name} variant")
                }
                val releaseVersionCode = mainOutput.versionCode.map { code ->
                    code ?: error("versionCode must be set on ${variant.name} variant")
                }

                val changelogFile = project.rootProject.layout.projectDirectory.file("CHANGELOG.md")

                val validateTask = project.tasks.register(
                    "validateReleaseNotes",
                    ValidateReleaseNotesTask::class.java,
                ) {
                    group = "verification"
                    description =
                        "Validates that CHANGELOG.md has a release notes section matching versionName within Google Play's 500-character limit."
                    versionName.set(releaseVersionName)
                    this.changelogFile.set(changelogFile)
                }

                val playTrack = project.providers.gradleProperty("playTrack").orElse("production")
                val playLocale = project.providers.gradleProperty("playLocale").orElse("en-US")
                val playStatus = project.providers.gradleProperty("playStatus").orElse(
                    project.providers.gradleProperty("playDraft")
                        .map { if (it.equals("true", ignoreCase = true)) "draft" else "completed" }
                        .orElse("completed"),
                )
                val playChangesNotSentForReview = project.providers
                    .gradleProperty("playChangesNotSentForReview")
                    .map { it.equals("true", ignoreCase = true) }
                    .orElse(false)
                val playDryRun = project.providers
                    .gradleProperty("playDryRun")
                    .map { it.equals("true", ignoreCase = true) }
                    .orElse(false)
                val playServiceAccount = project.providers
                    .gradleProperty("playServiceAccount")
                    .orElse(project.providers.environmentVariable("PLAY_SERVICE_ACCOUNT_FILE"))
                    .orElse("keys/play-service-account.json")

                project.tasks.register(
                    "publishPlayRelease",
                    PublishPlayReleaseTask::class.java,
                ) {
                    group = "publishing"
                    description =
                        "Runs unit tests, validates release notes, builds the signed release AAB, and submits it to Google Play."
                    dependsOn(validateTask, "testDebugUnitTest", ":core:test")
                    packageName.set(variant.applicationId)
                    versionName.set(releaseVersionName)
                    versionCode.set(releaseVersionCode)
                    this.changelogFile.set(changelogFile)
                    bundleFile.set(variant.artifacts.get(SingleArtifact.BUNDLE))
                    mappingFile.set(variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE))
                    track.set(playTrack)
                    locale.set(playLocale)
                    releaseStatus.set(playStatus)
                    changesNotSentForReview.set(playChangesNotSentForReview)
                    dryRun.set(playDryRun)
                    serviceAccountPath.set(playServiceAccount)
                    rootDir.set(project.rootProject.layout.projectDirectory)
                }
            }
        }
    }
}
