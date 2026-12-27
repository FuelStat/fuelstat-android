package org.fuelstat.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Fields of a create or change request. The API tells "not sent" (unchanged) from `null` (cleared), so only properties
 * that were assigned are sent, and an assigned null is sent as `null`.
 */
public abstract class ApiFields internal constructor() {
    private val values = linkedMapOf<String, JsonElement>()
    private val raw = mutableMapOf<String, Any?>()

    /** No field was set: the API would answer `nothing_to_update`. */
    public val isEmpty: Boolean get() = values.isEmpty()

    internal fun toJson(vararg extra: Pair<String, String?>): JsonObject =
        JsonObject(values + extra.mapNotNull { (key, value) -> value?.let { key to JsonPrimitive(it) } })

    /** Removes every field that has the same value in [other], e.g. the values the form started with. */
    internal fun removeSame(other: ApiFields) {
        values.keys.filter { values[it] == other.values[it] }.forEach {
            values.remove(it)
            raw.remove(it)
        }
    }

    protected fun <T : Any> field(toJson: (T) -> JsonElement): ReadWriteProperty<ApiFields, T?> =
        object : ReadWriteProperty<ApiFields, T?> {
            @Suppress("UNCHECKED_CAST")
            override fun getValue(thisRef: ApiFields, property: KProperty<*>): T? = raw[property.name] as T?

            override fun setValue(thisRef: ApiFields, property: KProperty<*>, value: T?) {
                raw[property.name] = value
                values[property.name] = value?.let(toJson) ?: JsonNull
            }
        }

    protected fun text(): ReadWriteProperty<ApiFields, String?> = field(::JsonPrimitive)
    protected fun number(): ReadWriteProperty<ApiFields, Double?> = field(::JsonPrimitive)
    protected fun integer(): ReadWriteProperty<ApiFields, Int?> = field(::JsonPrimitive)
    protected fun flag(): ReadWriteProperty<ApiFields, Boolean?> = field(::JsonPrimitive)
    protected fun texts(): ReadWriteProperty<ApiFields, List<String>?> = field { list -> JsonArray(list.map(::JsonPrimitive)) }
}

/** Keeps only the fields that differ from [original]; send the result if it is not [ApiFields.isEmpty]. */
public fun <F : ApiFields> F.changedFrom(original: F): F = apply { removeSame(original) }

/** Enum with a value from the API; unknown values of newer servers must not break decoding. */
internal abstract class ApiEnumSerializer<E : Enum<E>>(
    name: String,
    private val entries: List<E>,
    private val fallback: E,
    private val apiValue: (E) -> String,
) : KSerializer<E> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): E {
        val value = decoder.decodeString()
        return entries.firstOrNull { apiValue(it) == value } ?: fallback
    }

    override fun serialize(encoder: Encoder, value: E): Unit =
        encoder.encodeString(apiValue(value))
}

internal fun idempotency(id: String?): Map<String, String> = if (id == null) emptyMap() else mapOf("Idempotency-Key" to id)
