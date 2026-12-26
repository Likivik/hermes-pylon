package com.m57.hermescontrol.data.remote

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

internal fun <T> requireWire(
    value: T?,
    field: String,
): T = value ?: throw SerializationException("response is missing required field '$field'")

internal fun Long.wireInt(field: String): Int =
    if (this < Int.MIN_VALUE || this > Int.MAX_VALUE) {
        throw SerializationException("field '$field' is outside Int range: $this")
    } else {
        toInt()
    }

internal fun Long?.wireInt(field: String): Int? = this?.wireInt(field)

internal fun Double.wireDoubleToInt(field: String): Int {
    if (!isFinite() || this % 1.0 != 0.0 || this < Int.MIN_VALUE || this > Int.MAX_VALUE) {
        throw SerializationException("field '$field' is not an Int: $this")
    }
    return toInt()
}

internal fun Double?.wireDoubleToIntOrNull(field: String): Int? = this?.wireDoubleToInt(field)

internal fun JsonElement?.wireStringOrNull(field: String): String? =
    when (this) {
        null, JsonNull -> null
        is JsonPrimitive ->
            if (isString) {
                content
            } else {
                throw SerializationException("field '$field' expected a string")
            }
        else -> throw SerializationException("field '$field' expected a string")
    }

internal fun JsonElement?.wireIntOrNull(field: String): Int? {
    if (this == null || this == JsonNull) return null
    val primitive = this as? JsonPrimitive ?: throw SerializationException("field '$field' expected an integer")
    val value = primitive.longOrNull ?: throw SerializationException("field '$field' expected an integer")
    return value.wireInt(field)
}

internal fun JsonElement?.wireDoubleOrNull(field: String): Double? {
    if (this == null || this == JsonNull) return null
    val primitive = this as? JsonPrimitive ?: throw SerializationException("field '$field' expected a number")
    return primitive.doubleOrNull ?: throw SerializationException("field '$field' expected a number")
}

internal fun JsonElement?.wireBooleanOrNull(field: String): Boolean? {
    if (this == null || this == JsonNull) return null
    val primitive = this as? JsonPrimitive ?: throw SerializationException("field '$field' expected a boolean")
    return primitive.booleanOrNull ?: throw SerializationException("field '$field' expected a boolean")
}

internal fun JsonElement?.wireStringListOrNull(field: String): List<String>? {
    if (this == null || this == JsonNull) return null
    val array = this as? JsonArray ?: throw SerializationException("field '$field' expected an array")
    return array.map { it.wireStringOrNull("$field[]") ?: throw SerializationException("field '$field' contains null") }
}

internal fun List<JsonElement>?.wireStringListOrNull(field: String): List<String>? =
    this?.map { it.wireStringOrNull("$field[]") ?: throw SerializationException("field '$field' contains null") }

internal fun List<String>?.wireStringListAsJsonOrNull(): JsonElement? =
    this?.let { values -> JsonArray(values.map { JsonPrimitive(it) }) }
