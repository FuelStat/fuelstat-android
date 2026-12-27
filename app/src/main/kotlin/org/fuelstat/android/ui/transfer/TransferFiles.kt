package org.fuelstat.android.ui.transfer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream

const val MIME_CSV = "text/csv"
const val MIME_PDF = "application/pdf"

/**
 * Exported files on their way to the share sheet, a document or the printer. They live in the cache folder
 * `exports/` that the FileProvider shares, and only until the next export starts: an app that received a file may
 * still be reading it after the share sheet closed.
 */
class TransferFiles(private val context: Context) {
    private val folder = File(context.cacheDir, "exports")

    fun file(name: String): File = File(folder, safeName(name))

    suspend fun write(name: String, content: (OutputStream) -> Unit): File = withContext(Dispatchers.IO) {
        folder.deleteRecursively()
        folder.mkdirs()
        file(name).also { it.outputStream().buffered().use(content) }
    }

    /** False when the file is gone or the target cannot be written. */
    suspend fun copyTo(name: String, target: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            // "wt" cuts an existing longer file, plain "w" may leave its end in place
            context.contentResolver.openOutputStream(target, "wt")?.use { out ->
                file(name).inputStream().use { it.copyTo(out) }
            } != null
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun uri(name: String): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file(name))

    companion object {
        /** The name may come from the server, so it must not lead out of the folder. */
        fun safeName(name: String): String = name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").trimStart('.').take(100).ifBlank { "export" }
    }
}

enum class FileUse { SAVE, SHARE, PRINT }

/** A finished file and what the user asked to do with it. */
data class ReadyFile(val name: String, val mimeType: String, val use: FileUse)

/** Hands [ready] to the system once. [onHandled] clears it in the ViewModel, [onSaved] tells whether saving worked. */
@Composable
fun FileUseEffect(ready: ReadyFile?, onHandled: () -> Unit, onSaved: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = TransferFiles(context)
    // Survives the time in the system's file picker, even if the app is stopped meanwhile
    var saving by rememberSaveable { mutableStateOf<String?>(null) }
    val saved: (Uri?) -> Unit = { target ->
        val name = saving
        saving = null
        if (target != null && name != null) scope.launch { onSaved(files.copyTo(name, target)) }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_CSV), saved)
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_PDF), saved)

    LaunchedEffect(ready) {
        if (ready == null) return@LaunchedEffect
        onHandled()
        when (ready.use) {
            FileUse.SHARE -> context.shareFile(files.uri(ready.name), ready.mimeType, ready.name)
            FileUse.PRINT -> context.printPdf(files.file(ready.name), ready.name)
            FileUse.SAVE -> try {
                saving = TransferFiles.safeName(ready.name)
                (if (ready.mimeType == MIME_PDF) pdf else csv).launch(TransferFiles.safeName(ready.name))
            } catch (_: ActivityNotFoundException) {
                saving = null
                onSaved(false)
            }
        }
    }
}

private fun Context.shareFile(uri: Uri, mimeType: String, name: String) {
    val send = Intent(Intent.ACTION_SEND).setType(mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TITLE, name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The share sheet reads the permission for its preview from the clip data
    send.clipData = ClipData.newRawUri(name, uri)
    startActivity(Intent.createChooser(send, null))
}
