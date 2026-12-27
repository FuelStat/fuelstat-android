package org.fuelstat.android.ui.vehicles

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_EDGE = 2000
private const val JPEG_QUALITY = 85

/** Reads and shrinks photos before the upload; call it off the main thread. */
internal object PhotoFile {
    private fun folder(context: Context) = File(context.cacheDir, "photos")

    /** Empty file the camera app may write to. */
    fun newCameraTarget(context: Context): Uri {
        val file = File(folder(context).apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    fun deleteCameraFiles(context: Context) {
        folder(context).listFiles()?.forEach { it.delete() }
    }

    /**
     * Upright JPEG with at most [maxEdge] pixels per side. Encoding anew also drops the metadata of the camera,
     * such as the place where the photo was taken. Throws [IOException] if the file is not a readable image.
     */
    fun toJpeg(resolver: ContentResolver, uri: Uri, maxEdge: Int = MAX_EDGE): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.open(uri) { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = max(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) throw IOException("not an image")

        var sample = 1
        while (longest / (sample * 2) >= maxEdge) sample *= 2
        val source = resolver.open(uri) {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("not an image")

        val scale = minOf(1f, maxEdge / max(source.width, source.height).toFloat())
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        val (rotation, mirrored) = orientation(resolver, uri)
        val turned = rotation % 180 != 0
        val target = createBitmap(if (turned) height else width, if (turned) width else height)
        val matrix = Matrix().apply {
            setScale(width / source.width.toFloat(), height / source.height.toFloat())
            postTranslate(-width / 2f, -height / 2f)
            if (mirrored) postScale(-1f, 1f)
            postRotate(rotation.toFloat())
            postTranslate(target.width / 2f, target.height / 2f)
        }
        Canvas(target).apply {
            // JPEG has no transparency; without this, transparent areas would turn black.
            drawColor(Color.WHITE)
            drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        source.recycle()
        return ByteArrayOutputStream().use { out ->
            target.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            target.recycle()
            out.toByteArray()
        }
    }

    /** Clockwise rotation in degrees and whether the image is mirrored horizontally before that. */
    private fun orientation(resolver: ContentResolver, uri: Uri): Pair<Int, Boolean> {
        val value = try {
            resolver.open(uri) { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) }
        } catch (_: IOException) {
            0 // Formats without EXIF data are upright.
        }
        return when (value) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0 to true
            ExifInterface.ORIENTATION_ROTATE_180 -> 180 to false
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180 to true
            ExifInterface.ORIENTATION_TRANSPOSE -> 270 to true
            ExifInterface.ORIENTATION_ROTATE_90 -> 90 to false
            ExifInterface.ORIENTATION_TRANSVERSE -> 90 to true
            ExifInterface.ORIENTATION_ROTATE_270 -> 270 to false
            else -> 0 to false
        }
    }

    private inline fun <T> ContentResolver.open(uri: Uri, block: (java.io.InputStream) -> T): T =
        (openInputStream(uri) ?: throw IOException("no stream")).use(block)
}
