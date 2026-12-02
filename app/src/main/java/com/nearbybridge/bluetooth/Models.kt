package com.nearbybridge.bluetooth

import org.json.JSONArray
import org.json.JSONObject

data class BtDeviceInfo(
    val name: String,
    val address: String,
    val rssi: Int?,
    val type: String, // Classic | BLE | Dual | Unknown
    val paired: Boolean = false,
    val connected: Boolean = false,
    val lastSeenMs: Long = System.currentTimeMillis()
) {
    fun proximityLabel(): String {
        val r = rssi ?: return "unknown"
        return when {
            r >= -60 -> "near"
            r >= -75 -> "medium"
            else -> "far"
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("address", address)
        put("rssi", rssi ?: JSONObject.NULL)
        put("type", type)
        put("paired", paired)
        put("connected", connected)
        put("proximity", proximityLabel())
        put("proximity_note", "approximate")
        put("last_seen_ms", lastSeenMs)
    }

    companion object {
        fun listToJson(list: Collection<BtDeviceInfo>): JSONArray {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr
        }
    }
}

object MacAddress {
    private val re = Regex("(?i)^([0-9A-F]{2}:){5}[0-9A-F]{2}$")
    fun isValid(s: String?): Boolean = s != null && re.matches(s.trim())
    fun normalize(s: String): String = s.trim().uppercase()
}
