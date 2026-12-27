package org.fuelstat.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A changed record. [json] is what the API sent, so the local copy keeps fields this app version does not know. */
@Serializable(with = SyncRecordSerializer::class)
public data class SyncRecord(val id: String, val json: JsonObject) {
    /** Null for vehicles. */
    val vehicleId: String? get() = text("vehicle_id")

    /** For `expectedUpdatedAt` of a later change. */
    val updatedAt: String? get() = text("updated_at")

    private fun text(key: String): String? = (json[key] as? JsonPrimitive)?.contentOrNull
}

internal object SyncRecordSerializer : KSerializer<SyncRecord> {
    private val delegate = JsonObject.serializer()
    override val descriptor: SerialDescriptor = SerialDescriptor("SyncRecord", delegate.descriptor)

    override fun deserialize(decoder: Decoder): SyncRecord {
        val json = delegate.deserialize(decoder)
        val id = (json["id"] as? JsonPrimitive)?.contentOrNull ?: throw SerializationException("Record without id")
        return SyncRecord(id, json)
    }

    override fun serialize(encoder: Encoder, value: SyncRecord): Unit = delegate.serialize(encoder, value.json)
}

/** A record deleted on the server; [type] is `vehicle`, `fillup`, `entry` or `trip`. */
@Serializable
public data class DeletedRecord(
    val type: String,
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
)

/**
 * `GET /sync/changes`. With [full] the answer is the complete state: drop local records it does not contain.
 * Records can arrive twice because [nextSince] overlaps on purpose; overwrite them by id.
 */
@Serializable
public data class SyncChanges(
    @SerialName("server_time") val serverTime: String? = null,
    @SerialName("next_since") val nextSince: String,
    val since: String? = null,
    val full: Boolean,
    val vehicles: List<SyncRecord> = emptyList(),
    val fillups: List<SyncRecord> = emptyList(),
    val entries: List<SyncRecord> = emptyList(),
    val trips: List<SyncRecord> = emptyList(),
    val deleted: List<DeletedRecord> = emptyList(),
)

/** Changes since [since], the `nextSince` of the last call; null loads everything. */
public suspend fun FuelstatApi.syncChanges(since: String? = null): SyncChanges =
    get("sync/changes", SyncChanges.serializer(), mapOf("since" to since))
