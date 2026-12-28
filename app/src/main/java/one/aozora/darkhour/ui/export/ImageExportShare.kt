package one.aozora.darkhour.ui.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

private const val SHARED_EXPORTS_DIR_NAME = "shared_exports"

internal fun sharedImageExportsDir(context: Context): File =
    File(context.cacheDir, SHARED_EXPORTS_DIR_NAME)

internal fun cleanupSharedImageExports(context: Context) {
    val dir = sharedImageExportsDir(context)
    if (!dir.isDirectory) return
    dir.listFiles()?.forEach { file ->
        runCatching { file.delete() }
    }
}

internal fun prepareSharedImageExportFile(context: Context, fileName: String): File {
    val dir = sharedImageExportsDir(context)
    if (!dir.exists() && !dir.mkdirs()) {
        error("Could not create temporary share directory")
    }
    cleanupSharedImageExports(context)
    val sanitized = fileName.replace(Regex("""[^\p{Alnum}._-]+"""), "-").ifBlank { "darkhour-export.png" }
    return File(dir, sanitized)
}

internal fun buildShareImageIntent(context: Context, file: File): Intent {
    val authority = "${context.packageName}.fileprovider"
    val contentUri = FileProvider.getUriForFile(context, authority, file)
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, contentUri)
        clipData = ClipData.newRawUri("Dark Hour image export", contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(sendIntent, "Share image").apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
