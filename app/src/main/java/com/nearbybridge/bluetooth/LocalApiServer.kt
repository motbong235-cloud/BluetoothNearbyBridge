package com.nearbybridge.bluetooth

import android.util.Log
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.IOException

/**
 * Loopback-only HTTP API for Termux Python dashboard.
 * Bound to 127.0.0.1:8765 — not reachable from other devices.
 */
class LocalApiServer(
    private val onScanRequest: (seconds: Int) -> Unit,
    private val onOpenSettings: () -> Unit,
    private val onRefreshPaired: () -> Unit
) : NanoHTTPD("127.0.0.1", PORT) {

    companion object {
        const val PORT = 8765
        private const val TAG = "LocalApi"
    }

    override fun start() {
        try {
            start(SOCKET_READ_TIMEOUT, false)
            DeviceRepository.apiRunning = true
            Log.i(TAG, "Listening on http://127.0.0.1:$PORT")
        } catch (e: IOException) {
            DeviceRepository.apiRunning = false
            Log.e(TAG, "Failed to start", e)
            throw e
        }
    }

    override fun stop() {
        super.stop()
        DeviceRepository.apiRunning = false
    }

    override fun serve(session: IHTTPSession): Response {
        // Extra guard: only accept loopback peers
        val ip = session.remoteIpAddress
        if (ip != null && ip != "127.0.0.1" && ip != "::1" && !ip.startsWith("127.")) {
            return jsonError(403, "forbidden", "Only localhost allowed")
        }

        val path = session.uri.substringBefore('?').trimEnd('/').ifEmpty { "/" }
        val params = session.parms ?: emptyMap()

        return try {
            when {
                path == "/status" || path == "/" -> handleStatus()
                path == "/scan" -> handleScan(params)
                path == "/devices" -> handleDevices()
                path == "/paired" -> handlePaired()
                path == "/open-settings" -> {
                    onOpenSettings()
                    jsonOk(JSONObject().put("opened", true).put("target", "bluetooth_settings"))
                }
                path == "/disconnect" -> handleDisconnect(params)
                else -> jsonError(404, "not_found", "Unknown path: $path")
            }
        } catch (e: Exception) {
            Log.e(TAG, "serve error", e)
            jsonError(500, "error", e.message ?: "internal")
        }
    }

    private fun handleStatus(): Response {
        val o = JSONObject()
            .put("status", "success")
            .put("service", "Bluetooth Nearby Bridge V1")
            .put("api", "http://127.0.0.1:$PORT")
            .put("bluetooth_enabled", DeviceRepository.bluetoothEnabled)
            .put("scanning", DeviceRepository.scanning)
            .put("api_running", DeviceRepository.apiRunning)
            .put("nearby_count", DeviceRepository.nearbyList().size)
            .put("paired_count", DeviceRepository.pairedList().size)
            .put("last_scan_started_ms", DeviceRepository.lastScanStartedMs)
            .put("last_scan_finished_ms", DeviceRepository.lastScanFinishedMs)
        return jsonOk(o)
    }

    private fun handleScan(params: Map<String, String>): Response {
        val seconds = params["seconds"]?.toIntOrNull()?.coerceIn(3, 60) ?: 10
        onScanRequest(seconds)
        val o = JSONObject()
            .put("status", "success")
            .put("message", "scan_started")
            .put("seconds", seconds)
            .put("devices", BtDeviceInfo.listToJson(DeviceRepository.nearbyList()))
        return jsonOk(o)
    }

    private fun handleDevices(): Response {
        val o = JSONObject()
            .put("status", "success")
            .put("devices", BtDeviceInfo.listToJson(DeviceRepository.allDevices()))
            .put("nearby", BtDeviceInfo.listToJson(DeviceRepository.nearbyList()))
            .put("scanning", DeviceRepository.scanning)
        return jsonOk(o)
    }

    private fun handlePaired(): Response {
        onRefreshPaired()
        val o = JSONObject()
            .put("status", "success")
            .put("devices", BtDeviceInfo.listToJson(DeviceRepository.pairedList()))
        return jsonOk(o)
    }

    private fun handleDisconnect(params: Map<String, String>): Response {
        val address = params["address"]?.trim().orEmpty()
        if (!MacAddress.isValid(address)) {
            return jsonError(400, "invalid_address", "MAC required as address=AA:BB:CC:DD:EE:FF")
        }
        if (!DeviceRepository.isPaired(address)) {
            return jsonError(403, "not_paired", "Only devices paired with this phone can be managed")
        }
        // Compliant path: open system Bluetooth settings for user to disconnect
        onOpenSettings()
        val o = JSONObject()
            .put("status", "success")
            .put("action", "open_settings")
            .put("address", MacAddress.normalize(address))
            .put("message", "Opened system Bluetooth settings. Disconnect from there for paired devices only.")
        return jsonOk(o)
    }

    private fun jsonOk(body: JSONObject): Response =
        newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", body.toString())
            .also { cors(it) }

    private fun jsonError(code: Int, err: String, message: String): Response {
        val status = when (code) {
            400 -> Response.Status.BAD_REQUEST
            403 -> Response.Status.FORBIDDEN
            404 -> Response.Status.NOT_FOUND
            else -> Response.Status.INTERNAL_ERROR
        }
        val body = JSONObject()
            .put("status", "error")
            .put("error", err)
            .put("message", message)
        return newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString())
            .also { cors(it) }
    }

    private fun cors(r: Response) {
        r.addHeader("Access-Control-Allow-Origin", "*")
        r.addHeader("Cache-Control", "no-store")
    }
}
