package com.personal.aiassistant.agent.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

fun JsonObject.str(key: String): String? {
    val value = (this[key] as? JsonPrimitive)?.contentOrNull
    return value?.takeIf { it.isNotBlank() && it != "null" }
}

/** Accepts either a JSON array of strings or a single string. */
fun JsonObject.stringList(key: String): List<String> {
    val element = this[key] ?: return emptyList()
    return when (element) {
        is JsonArray -> element.mapNotNull { item ->
            (item as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }
        is JsonPrimitive -> listOfNotNull(
            element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        )
        else -> emptyList()
    }
}

fun JsonObject.reqStr(key: String): String =
    str(key) ?: throw IllegalArgumentException("缺少必填参数 '$key'。")

fun JsonObject.optStr(key: String): String = str(key).orEmpty()

fun JsonObject.long(key: String): Long? {
    val raw = str(key) ?: return null
    return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong()
}

fun JsonObject.reqLong(key: String): Long =
    long(key) ?: throw IllegalArgumentException("参数 '$key' 缺失或不是有效数字。")

fun JsonObject.bool(key: String, default: Boolean = false): Boolean {
    val primitive = this[key] as? JsonPrimitive ?: return default
    return primitive.booleanOrNull ?: (primitive.contentOrNull?.toBooleanStrictOrNull()) ?: default
}
