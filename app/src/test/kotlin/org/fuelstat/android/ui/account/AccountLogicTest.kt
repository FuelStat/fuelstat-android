package org.fuelstat.android.ui.account

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.fuelstat.android.ui.PhotoUpload
import org.fuelstat.core.api.DeviceInfo
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.PlanFeatures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class AccountLogicTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    // ---------- password before deleting the account ----------

    private fun check(vararg answers: Pair<Int, String>, block: (Boolean, MockWebServer) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            answers.forEach { (code, body) -> server.enqueue(MockResponse(code = code, body = body)) }
            val url = server.url("/api/v1").toString()
            val client = OkHttpClient()
            val ok = runBlocking {
                checkPassword("a@example.test", "geheim", DeviceInfo("Test", "1"), FuelstatApi(url, client)) {
                    FuelstatApi(url, client, tokens = it)
                }
            }
            block(ok, server)
        }
    }

    @Test
    fun `right password ends the extra session again`() =
        check(200 to """{"token":"extra","user":{"id":"1","email":"a@example.test"}}""", 204 to "") { ok, server ->
            assertTrue(ok)
            assertEquals("/api/v1/auth/login", server.takeRequest().url.encodedPath)
            val end = server.takeRequest()
            assertEquals("DELETE /api/v1/auth/sessions/current", "${end.method} ${end.url.encodedPath}")
            assertEquals("Bearer extra", end.headers["Authorization"])
        }

    @Test
    fun `two-factor question means the password was right`() =
        check(401 to """{"error":"mfa_required","mfaToken":"t"}""") { ok, server ->
            assertTrue(ok)
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `wrong password`() = check(401 to """{"error":"invalid_credentials"}""") { ok, _ -> assertFalse(ok) }

    @Test
    fun `other errors never count as a right password`() {
        assertFailsWith<org.fuelstat.core.api.ApiException.Http> { check(429 to """{"error":"too_many_attempts"}""") { _, _ -> } }
    }

    // ---------- what is new ----------

    @Test
    fun `hint only after an update and only once`() {
        val noted = listOf("0.2.0", "0.1.0")
        assertFalse(showWhatsNew(null, "0.2.0", updated = false, noted))
        assertTrue(showWhatsNew(null, "0.2.0", updated = true, noted))
        assertTrue(showWhatsNew("0.1.0", "0.2.0", updated = true, noted))
        assertFalse(showWhatsNew("0.2.0", "0.2.0", updated = true, noted))
        assertFalse(showWhatsNew("0.2.0", "0.2.1", updated = true, noted))
    }

    // ---------- plan ----------

    @Test
    fun `null is unlimited and zero is not included`() {
        val rights = planRights(PlanFeatures(maxVehicles = null, maxArchivedVehicles = 1, customCategories = 0, sharing = true))
        assertEquals(true to null, rights[0].included to rights[0].limit)
        assertEquals(true to 1, rights[1].included to rights[1].limit)
        assertFalse(rights[2].included)
        assertEquals(1, rights.count { !it.isLimit && it.included })
    }

    // ---------- QR code ----------

    @Test
    fun `QR code contains the link`() {
        val link = "otpauth://totp/Biazu:a%40example.test?secret=JBSWY3DPEHPK3PXP&issuer=Biazu"
        val small = qrBitmap(link)!!
        val qr = Bitmap.createScaledBitmap(small, small.width * 6, small.height * 6, false)
        val pixels = IntArray(qr.width * qr.height).also { qr.getPixels(it, 0, qr.width, 0, 0, qr.width, qr.height) }
        val source = RGBLuminanceSource(qr.width, qr.height, pixels)
        assertEquals(link, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
    }

    // ---------- photo ----------

    @Test
    fun `photo sizes`() {
        assertEquals(1600 to 1200, PhotoUpload.targetSize(4000, 3000))
        assertEquals(900 to 1600, PhotoUpload.targetSize(2160, 3840))
        assertEquals(800 to 600, PhotoUpload.targetSize(800, 600))
        assertEquals(1600 to 1, PhotoUpload.targetSize(20_000, 2))
        assertEquals(2, PhotoUpload.sampleSize(4000, 3000))
        assertEquals(1, PhotoUpload.sampleSize(3000, 2000))
    }

    @Test
    fun `photo is scaled, upright and free of EXIF data`() = runBlocking {
        val file = File(app.cacheDir, "in.jpg")
        val bitmap = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        file.writeBytes(withOrientation(file.readBytes(), 6))
        val photo = PhotoUpload.prepare(app.contentResolver, Uri.fromFile(file))
        val result = BitmapFactory.decodeByteArray(photo.bytes, 0, photo.bytes.size)
        assertEquals(800 to 1600, result.width to result.height)
        assertFalse(String(photo.bytes, Charsets.ISO_8859_1).contains("Exif"))
    }

    @Test
    fun `a file that is no image fails cleanly`() {
        val file = File(app.cacheDir, "in.txt").apply { writeText("kein Bild") }
        assertFailsWith<IOException> { runBlocking { PhotoUpload.prepare(app.contentResolver, Uri.fromFile(file)) } }
    }

    /** Puts an EXIF block with only the orientation tag behind the start marker of a JPEG. */
    private fun withOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
        val tiff = byteArrayOf(0x4D, 0x4D, 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0)
        val exif = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val length = exif.size + 2
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + exif
        return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
    }
}
