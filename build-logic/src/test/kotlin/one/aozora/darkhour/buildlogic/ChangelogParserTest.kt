package one.aozora.darkhour.buildlogic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ChangelogParserTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun extractsStandardVersionSection() {
        val changelog = """
            # Changelog

            ## 1.4.1

            - First change
            - Second change

            ## 1.4.0

            - Older change
        """.trimIndent()

        val notes = ChangelogParser.extractReleaseNotes(changelog, "1.4.1")
        assertEquals("- First change\n- Second change", notes)
    }

    @Test
    fun extractsBracketedDatedHeadingAndNormalizesCrlf() {
        val changelog = "# Changelog\r\n\r\n## [1.4.1] - 2026-12-18\r\n\r\n- Fix A\r\n- Fix B\r\n\r\n## 1.4.0\r\n- Old\r\n"

        val notes = ChangelogParser.extractReleaseNotes(changelog, "1.4.1")
        assertEquals("- Fix A\n- Fix B", notes)
    }

    @Test
    fun throwsWhenVersionMissing() {
        val changelog = "## 1.4.0\n\n- Older change\n"

        val error = assertThrows(IllegalArgumentException::class.java) {
            ChangelogParser.extractReleaseNotes(changelog, "1.4.1")
        }
        assertTrue(error.message.orEmpty().contains("1.4.1"))
    }

    @Test
    fun throwsWhenSectionEmpty() {
        val changelog = "## 1.4.1\n\n## 1.4.0\n\n- Older change\n"

        val error = assertThrows(IllegalArgumentException::class.java) {
            ChangelogParser.extractReleaseNotes(changelog, "1.4.1")
        }
        assertTrue(error.message.orEmpty().contains("empty"))
    }

    @Test
    fun allowsExact500CharactersAndRejects501() {
        val exact500 = "a".repeat(500)
        val okChangelog = "## 1.4.1\n\n$exact500\n"
        assertEquals(exact500, ChangelogParser.extractReleaseNotes(okChangelog, "1.4.1"))

        val tooLong501 = "a".repeat(501)
        val badChangelog = "## 1.4.1\n\n$tooLong501\n"
        val error = assertThrows(IllegalArgumentException::class.java) {
            ChangelogParser.extractReleaseNotes(badChangelog, "1.4.1")
        }
        assertTrue(error.message.orEmpty().contains("501"))
        assertTrue(error.message.orEmpty().contains("500"))
    }

    @Test
    fun detectsSignedAndUnsignedBundles() {
        val unsignedZip = createZip("unsigned.aab", listOf("base/manifest/AndroidManifest.xml", "META-INF/MANIFEST.MF"))
        assertFalse(PlayPublisherClient.isSignedBundle(unsignedZip))

        val nestedSigZip = createZip(
            "nested.aab",
            listOf("META-INF/sub/CERT.SF", "META-INF/sub/CERT.RSA"),
        )
        assertFalse(PlayPublisherClient.isSignedBundle(nestedSigZip))

        val signedZip = createZip(
            "signed.aab",
            listOf("META-INF/MANIFEST.MF", "META-INF/UPLOAD.SF", "META-INF/UPLOAD.RSA"),
        )
        assertTrue(PlayPublisherClient.isSignedBundle(signedZip))
    }

    private fun createZip(name: String, entryNames: List<String>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(file.outputStream()).use { zos ->
            entryNames.forEach { entryName ->
                zos.putNextEntry(ZipEntry(entryName))
                zos.write("test".toByteArray())
                zos.closeEntry()
            }
        }
        return file
    }
}
