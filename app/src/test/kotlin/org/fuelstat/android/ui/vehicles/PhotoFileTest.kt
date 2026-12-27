package org.fuelstat.android.ui.vehicles

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.core.graphics.createBitmap
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PhotoFileTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val resolver = RuntimeEnvironment.getApplication().contentResolver

    /** Left half red, right half blue. */
    private fun photo(width: Int, height: Int, orientation: Int? = null): Uri {
        val file: File = folder.newFile()
        val bitmap = createBitmap(width, height)
        for (x in 0 until width) for (y in 0 until height) bitmap.setPixel(x, y, if (x < width / 2) Color.RED else Color.BLUE)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        if (orientation != null) {
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
        }
        return Uri.fromFile(file)
    }

    private fun convert(uri: Uri): Bitmap = PhotoFile.toJpeg(resolver, uri, 200).let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    @Test
    fun `large photos are scaled, small ones keep their size`() {
        convert(photo(900, 300)).let { assertEquals(200 to 67, it.width to it.height) }
        convert(photo(120, 80)).let { assertEquals(120 to 80, it.width to it.height) }
    }

    @Test
    fun `a photo taken upright is turned`() {
        val result = convert(photo(400, 200, ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(100 to 200, result.width to result.height)
        // Turned clockwise, the left half comes to the top.
        assertTrue(Color.red(result.getPixel(50, 30)) > 200)
        assertTrue(Color.blue(result.getPixel(50, 170)) > 200)
    }

    @Test
    fun `other files are refused`() {
        val file = folder.newFile().apply { writeText("no image") }
        assertFailsWith<IOException> { PhotoFile.toJpeg(resolver, Uri.fromFile(file)) }
    }
}
