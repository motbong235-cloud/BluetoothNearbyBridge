package com.nearbybridge.bluetooth

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-memory store shared by UI, scanner, and HTTP API.
 */
object DeviceRepository {
    private val nearby = ConcurrentHashMap<String, BtDeviceInfo>()
    private val paired = ConcurrentHashMap<String, BtDeviceInfo>()

    @Volatile
    var scanning: Boolean = false

    @Volatile
    var lastScanStartedMs: Long = 0L

    @Volatile
    var lastScanFinishedMs: Long = 0L

    @Volatile
    var bluetoothEnabled: Boolean = false

    @Volatile
    var apiRunning: Boolean = false

    fun upsertNearby(info: BtDeviceInfo) {
        val key = MacAddress.normalize(info.address)
        val prev = nearby[key]
        val merged = if (prev != null) {
            info.copy(
                name = info.name.ifBlank { prev.name },
                rssi = info.rssi ?: prev.rssi,
                paired = info.paired || prev.paired,
                connected = info.connected || prev.connected
            )
        } else info
        nearby[key] = merged
    }

    fun setPaired(list: List<BtDeviceInfo>) {
        paired.clear()
        list.forEach {
            if (MacAddress.isValid(it.address)) {
                paired[MacAddress.normalize(it.address)] = it
            }
        }
    }

    fun nearbyList(): List<BtDeviceInfo> =
        nearby.values.sortedByDescending { it.rssi ?: -999 }

    fun pairedList(): List<BtDeviceInfo> =
        paired.values.sortedBy { it.name.lowercase() }

    fun allDevices(): List<BtDeviceInfo> {
        val map = LinkedHashMap<String, BtDeviceInfo>()
        paired.forEach { (k, v) -> map[k] = v }
        nearby.forEach { (k, v) ->
            val p = map[k]
            map[k] = if (p != null) {
                v.copy(paired = true, connected = p.connected || v.connected, name = v.name.ifBlank { p.name })
            } else v
        }
        return map.values.sortedByDescending { it.rssi ?: -999 }
    }

    fun isPaired(address: String): Boolean =
        MacAddress.isValid(address) && paired.containsKey(MacAddress.normalize(address))

    fun clearNearby() = nearby.clear()
}
