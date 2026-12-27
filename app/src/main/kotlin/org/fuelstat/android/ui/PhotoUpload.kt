package org.fuelstat.android.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decode(resolver, uri) else decodeLegacy(resolver, uri)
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

    /** Largest power of two that still leaves at least [maxEdge] pixels, to save memory while decoding. */
    internal fun sampleSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxEdge) sample *= 2
        return sample
    }

    // ImageDecoder applies the EXIF rotation itself.
    @RequiresApi(Build.VERSION_CODES.P)
    private fun decode(resolver: ContentResolver, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (width, height) = targetSize(info.size.width, info.size.height)
            decoder.setTargetSize(width, height)
            // Hardware bitmaps cannot be drawn or compressed everywhere.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    private fun decodeLegacy(resolver: ContentResolver, uri: Uri): Bitmap {
        fun open() = resolver.openInputStream(uri) ?: throw IOException("Cannot open the image")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Not an image")
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        val sampled = open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("Not an image")
        val (width, height) = targetSize(sampled.width, sampled.height)
        val scaled = sampled.scale(width, height)
        val matrix = open().use { rotation(ExifInterface(it)) } ?: return scaled
        return Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, matrix, true)
    }

    private fun rotation(exif: ExifInterface): Matrix? {
        val matrix = Matrix()
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> matrix.apply { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> matrix.apply { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return null
        }
        return matrix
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
