package com.lagradost.cloudstream3.utils

import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import com.keyif.tv.cloudstream.CloudStreamRuntimeHost
import kotlin.reflect.typeOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializerOrNull

object AppUtils {
    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    inline fun <reified T> parseJson(value: String): T {
        val serializer = runCatching { serializerOrNull(typeOf<T>()) }.getOrNull()
        if (serializer != null) {
            @Suppress("UNCHECKED_CAST")
            val decoded = runCatching { json.decodeFromString(serializer, value) as T }.getOrNull()
            if (decoded != null) return decoded
        }
        return CloudStreamRuntimeHost.jacksonMapper.readValue(value, jacksonTypeRef<T>())
    }

    inline fun <reified T> tryParseJson(value: String?): T? {
        if (value.isNullOrBlank()) return null
        return runCatching { parseJson<T>(value) }.getOrNull()
    }

    inline fun <reified T> toJson(value: T): String {
        val serializer = runCatching { serializerOrNull(typeOf<T>()) }.getOrNull()
        if (serializer != null) {
            @Suppress("UNCHECKED_CAST")
            val encoded = runCatching {
                json.encodeToString(serializer as kotlinx.serialization.KSerializer<T>, value)
            }.getOrNull()
            if (encoded != null) return encoded
        }
        return CloudStreamRuntimeHost.jacksonMapper.writeValueAsString(value)
    }
}

inline fun <reified T> parseJson(value: String): T = AppUtils.parseJson(value)

inline fun <reified T> tryParseJson(value: String?): T? = AppUtils.tryParseJson(value)

fun Any.toJson(): String = CloudStreamRuntimeHost.jacksonMapper.writeValueAsString(this)

