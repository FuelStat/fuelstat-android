package org.fuelstat.android.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

/** A photo ready for upload: JPEG, upright, at most [PhotoUpload.MAX_EDGE] pixels on the long side. */
class UploadPhoto(val fileName: String, val bytes: ByteArray) {
    val contentType: String get() = "image/jpeg"
}

object PhotoUpload {
    const val MAX_EDGE = 1600
    private const val QUALITY = 85

    /**
     * Reads the picked image off the main thread, scales it down and applies the rotation of the camera. The new JPEG
     * has no EXIF data, so the place where the photo was taken never leaves the device.
     *
     * @throws IOException when the file cannot be read or is not an image
     */
    suspend fun prepare(resolver: ContentResolver, uri: Uri, name: String = "foto"): UploadPhoto =
        withContext(Dispatchers.IO) {
            val bitmap = try {
                decode(resolver, uri)
            } catch (e: SecurityException) {
                throw IOException("No access to the image", e)
            }
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.withoutAlpha().compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
                out.toByteArray()
            }
            UploadPhoto("$name.jpg", bytes)
        }

    /** Size with the long side at [maxEdge]; smaller images keep their size. */
    internal fun targetSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Pair<Int, Int> {
        val longEdge = maxOf(width, height)
        if (longEdge <= maxEdge) return width to height
        val factor = maxEdge.toDouble() / longEdge
        return (width * factor).roundToInt().coerceAtLeast(1) to (height * factor).roundToInt().coerceAtLeast(1)
    }

    // ImageDecoder applies the EXIF rotation itself.
    private fun decode(resolver: ContentResolver, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (width, height) = targetSize(info.size.width, info.size.height)
            decoder.setTargetSize(width, height)
            // Hardware bitmaps cannot be drawn or compressed everywhere.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** JPEG knows no transparency and would turn it black. */
    private fun Bitmap.withoutAlpha(): Bitmap {
        if (!hasAlpha()) return this
        val source = this
        return createBitmap(width, height).also { target ->
            Canvas(target).apply {
                drawColor(Color.WHITE)
                drawBitmap(source, 0f, 0f, null)
            }
        }
    }
}

/** Opens the photo picker of the system, which needs no permission. Prepare the result with [PhotoUpload.prepare]. */
@Composable
fun rememberPhotoPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val current by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) current(uri) }
    return { launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
}
