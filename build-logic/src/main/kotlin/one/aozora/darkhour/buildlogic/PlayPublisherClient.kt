package one.aozora.darkhour.buildlogic

import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.FileContent
import com.google.api.client.http.HttpRequestInitializer
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.androidpublisher.AndroidPublisher
import com.google.api.services.androidpublisher.AndroidPublisherScopes
import com.google.api.services.androidpublisher.model.LocalizedText
import com.google.api.services.androidpublisher.model.Track
import com.google.api.services.androidpublisher.model.TrackRelease
import com.google.auth.http.HttpCredentialsAdapter
import com.google.auth.oauth2.GoogleCredentials
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

/** Parameters required to upload and commit a release on Google Play. */
data class PlayReleaseRequest(
    val packageName: String,
    val versionName: String,
    val expectedVersionCode: Int,
    val track: String,
    val locale: String,
    val releaseStatus: String,
    val releaseNotes: String,
    val changesNotSentForReview: Boolean,
    val bundleFile: File,
    val mappingFile: File?,
    val serviceAccountFile: File,
)

/** Uploads Android App Bundles and release metadata via the Google Play Developer API. */
object PlayPublisherClient {
    private const val APPLICATION_NAME = "Dark Hour Gradle Publisher"
    private const val CONNECT_TIMEOUT_MS = 2 * 60 * 1000
    private const val READ_TIMEOUT_MS = 5 * 60 * 1000

    /** Returns true if [bundleFile] contains a JAR signature under META-INF/. */
    fun isSignedBundle(bundleFile: File): Boolean {
        if (!bundleFile.isFile) return false
        var hasSf = false
        var hasSigBlock = false
        ZipFile(bundleFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name
                if (!name.startsWith("META-INF/")) continue
                if (name.indexOf('/', startIndex = "META-INF/".length) != -1) continue
                val lower = name.lowercase(Locale.ROOT)
                if (lower.endsWith(".sf")) {
                    hasSf = true
                } else if (lower.endsWith(".rsa") || lower.endsWith(".ec") || lower.endsWith(".dsa")) {
                    hasSigBlock = true
                }
                if (hasSf && hasSigBlock) return true
            }
        }
        return false
    }

    /** Executes the full edit transaction to upload, assign to track, and commit [request]. */
    fun publish(request: PlayReleaseRequest, logger: (String) -> Unit) {
        val credentials = request.serviceAccountFile.inputStream().use { stream ->
            GoogleCredentials.fromStream(stream)
                .createScoped(listOf(AndroidPublisherScopes.ANDROIDPUBLISHER))
        }
        val credentialsAdapter = HttpCredentialsAdapter(credentials)
        val requestInitializer = HttpRequestInitializer { httpRequest ->
            credentialsAdapter.initialize(httpRequest)
            httpRequest.connectTimeout = CONNECT_TIMEOUT_MS
            httpRequest.readTimeout = READ_TIMEOUT_MS
        }

        val publisher = AndroidPublisher.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            requestInitializer,
        ).setApplicationName(APPLICATION_NAME).build()

        val editId = publisher.edits().insert(request.packageName, null).execute().id
        logger("Created Google Play edit '$editId' for ${request.packageName}.")

        try {
            val bundle = publisher.edits().bundles().upload(
                request.packageName,
                editId,
                FileContent("application/octet-stream", request.bundleFile),
            ).execute()
            logger("Uploaded bundle versionCode=${bundle.versionCode}.")

            if (bundle.versionCode != request.expectedVersionCode) {
                throw IllegalStateException(
                    "Uploaded bundle versionCode (${bundle.versionCode}) does not match expected " +
                        "versionCode (${request.expectedVersionCode}).",
                )
            }

            val mapping = request.mappingFile
            if (mapping != null && mapping.isFile && mapping.length() > 0L) {
                publisher.edits().deobfuscationfiles().upload(
                    request.packageName,
                    editId,
                    bundle.versionCode,
                    "proguard",
                    FileContent("application/octet-stream", mapping),
                ).execute()
                logger("Uploaded ProGuard/R8 mapping file (${mapping.name}).")
            }

            val trackRelease = TrackRelease()
                .setName(request.versionName)
                .setStatus(request.releaseStatus)
                .setVersionCodes(listOf(bundle.versionCode.toLong()))
                .setReleaseNotes(
                    listOf(
                        LocalizedText()
                            .setLanguage(request.locale)
                            .setText(request.releaseNotes),
                    ),
                )

            publisher.edits().tracks().update(
                request.packageName,
                editId,
                request.track,
                Track()
                    .setTrack(request.track)
                    .setReleases(listOf(trackRelease)),
            ).execute()
            logger("Updated track '${request.track}' (${request.releaseStatus}) for ${request.versionName}.")

            try {
                val commit = publisher.edits().commit(request.packageName, editId)
                if (request.changesNotSentForReview) {
                    commit.changesNotSentForReview = true
                }
                commit.execute()
            } catch (e: GoogleJsonResponseException) {
                val apiMessage = e.details?.message ?: e.message.orEmpty()
                if (!request.changesNotSentForReview && apiMessage.contains("changesNotSentForReview")) {
                    throw IllegalStateException(
                        "Google Play rejected automatic review submission: $apiMessage\n" +
                            "Retry with -PplayChangesNotSentForReview=true and send for review from Play Console Publishing overview.",
                        e,
                    )
                }
                throw e
            }

            if (request.changesNotSentForReview) {
                logger("Committed edit '$editId' with changesNotSentForReview=true. Send for review in Play Console Publishing overview.")
            } else {
                logger("Committed edit '$editId' and submitted ${request.versionName} for review on track '${request.track}'.")
            }
        } catch (t: Throwable) {
            runCatching { publisher.edits().delete(request.packageName, editId).execute() }
            throw t
        }
    }
}
