package org.fuelstat.android.ui.vehicles

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.fuelstat.android.ui.invalidField
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.DeviceInfo
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.RegisterResult
import org.fuelstat.core.api.TokenPair
import org.fuelstat.core.api.TokenSource
import org.fuelstat.core.api.VehiclePatch
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStatus
import org.fuelstat.core.api.acceptInvitation
import org.fuelstat.core.api.createVehicle
import org.fuelstat.core.api.deleteVehicle
import org.fuelstat.core.api.health
import org.fuelstat.core.api.invitations
import org.fuelstat.core.api.inviteToVehicle
import org.fuelstat.core.api.leaveVehicle
import org.fuelstat.core.api.reactivateVehicle
import org.fuelstat.core.api.register
import org.fuelstat.core.api.updateVehicle
import org.fuelstat.core.api.uploadVehiclePhoto
import org.fuelstat.core.api.removeVehiclePhoto
import org.fuelstat.core.api.vehicle
import org.fuelstat.core.api.vehicleMembers
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.net.URI
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Form values, photo, status and sharing against a real backend when `BIAZU_TEST_API` names a local one. */
@RunWith(RobolectricTestRunner::class)
class LiveVehicleTest {
    private val baseUrl = System.getenv("BIAZU_TEST_API").orEmpty()

    private suspend fun account(email: String): FuelstatApi {
        var tokens: TokenPair? = null
        val source = object : TokenSource {
            override suspend fun accessToken() = tokens?.accessToken
            override suspend fun renew(rejected: String): String? = null
        }
        val api = FuelstatApi(baseUrl, OkHttpClient(), clientName = "android/0.1.0", tokens = source)
        val answer = api.register(email, "Startwert-4711", api.health().termsVersion, DeviceInfo("Live-Test", "0.1.0"))
        tokens = (answer as RegisterResult.SignedIn).tokens
        return api
    }

    @Test
    fun `vehicle life cycle`() = runBlocking {
        if (baseUrl.isEmpty()) return@runBlocking
        check(URI(baseUrl).host in setOf("127.0.0.1", "localhost")) { "Only a local backend is allowed" }
        val owner = account("live-${UUID.randomUUID()}@example.org")
        val guestMail = "live-${UUID.randomUUID()}@example.org"
        val guest = account(guestMail)

        val typed = mapOf(
            "name" to "Ioniq", "fuelType" to "electric", "fuels" to "electricity", "defaultFuel" to "electricity",
            "tankCapacity" to "58,2", "electricityCo2Factor" to "0,03", "purchasePrice" to "31250,5", "year" to "2023",
            "residualValue" to "24000", "firstRegistration" to "2023-04-01", "insuranceDueMonth" to "1",
        )
        val created = owner.createVehicle(typed.toPatch(), UUID.randomUUID().toString())
        val loaded = owner.vehicle(created.id).toFormValues()
        assertEquals(typed, loaded.filterKeys { it in typed })

        val changes = (loaded + ("residualValue" to "23500") + ("year" to "")).changedFrom(loaded)
        val changed = owner.updateVehicle(created.id, changes.toPatch(), created.updatedAt)
        assertEquals(23500.0, changed.residualValue)
        assertNull(changed.year)
        val conflict = assertFailsWith<ApiException.Http> {
            owner.updateVehicle(created.id, mapOf("brand" to "Hyundai").toPatch(), created.updatedAt)
        }
        assertEquals("conflict", conflict.code)
        val invalid = assertFailsWith<ApiException.Http> {
            owner.updateVehicle(created.id, mapOf("oilIntervalKm" to "5").toPatch())
        }
        assertEquals(FormSection.INTERVALS, FormSection.of(invalid.invalidField.orEmpty()))

        val app = RuntimeEnvironment.getApplication()
        val file = File(app.cacheDir, "photo.png")
        file.outputStream().use { createBitmap(300, 200).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val withPhoto = owner.uploadVehiclePhoto(created.id, PhotoFile.toJpeg(app.contentResolver, Uri.fromFile(file)))
        assertNotNull(withPhoto.imageUrl)
        assertNull(owner.removeVehiclePhoto(created.id).imageUrl)

        val sold = VehiclePatch().apply {
            status = VehicleStatus.SOLD
            saleDate = "2026-12-01"
            salePrice = null
            saleOdometerKm = 41000
        }
        assertEquals("2026-12-01", owner.updateVehicle(created.id, sold).saleDate?.take(10))
        assertEquals(
            "vehicle_archived",
            assertFailsWith<ApiException.Http> { owner.updateVehicle(created.id, mapOf("brand" to "X").toPatch()) }.code,
        )
        assertEquals(VehicleStatus.ACTIVE, owner.reactivateVehicle(created.id).status)

        owner.inviteToVehicle(created.id, guestMail, VehicleRole.VIEWER)
        val invitation = guest.invitations().data.single()
        assertEquals(created.id, guest.acceptInvitation(invitation.id))
        assertEquals(VehicleRole.VIEWER, guest.vehicle(created.id).role)
        assertEquals(1, owner.vehicleMembers(created.id).members.size)
        guest.leaveVehicle(created.id)
        assertTrue(owner.vehicleMembers(created.id).members.isEmpty())
        owner.deleteVehicle(created.id)
        assertEquals(404, assertFailsWith<ApiException.Http> { owner.vehicle(created.id) }.status)
    }
}
