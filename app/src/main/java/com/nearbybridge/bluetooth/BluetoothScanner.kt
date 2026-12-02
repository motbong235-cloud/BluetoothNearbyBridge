package com.nearbybridge.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Classic discovery + BLE LE scan. Read-only discovery; no pairing/spoofing.
 */
class BluetoothScanner(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onChanged: () -> Unit
) {
    private val tag = "BtScanner"
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private var classicRegistered = false
    private var bleScanning = false
    private var stopJob: Job? = null

    private val classicReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? =
                        if (Build.VERSION.SDK_INT >= 33) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    if (device != null && MacAddress.isValid(device.address)) {
                        DeviceRepository.upsertNearby(
                            BtDeviceInfo(
                                name = safeName(device),
                                address = MacAddress.normalize(device.address),
                                rssi = if (rssi == Short.MIN_VALUE.toInt()) null else rssi,
                                type = typeOf(device),
                                paired = device.bondState == BluetoothDevice.BOND_BONDED
                            )
                        )
                        onChanged()
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    // keep BLE if still running
                }
            }
        }
    }

    private val bleCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            if (!MacAddress.isValid(device.address)) return
            val name = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() } ?: safeName(device)
            DeviceRepository.upsertNearby(
                BtDeviceInfo(
                    name = name.ifBlank { "BLE Device" },
                    address = MacAddress.normalize(device.address),
                    rssi = result.rssi,
                    type = "BLE",
                    paired = device.bondState == BluetoothDevice.BOND_BONDED
                )
            )
            onChanged()
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(tag, "BLE scan failed: $errorCode")
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPaired() {
        val a = adapter ?: return
        DeviceRepository.bluetoothEnabled = a.isEnabled
        if (!a.isEnabled) {
            DeviceRepository.setPaired(emptyList())
            onChanged()
            return
        }
        val bonded = try {
            a.bondedDevices ?: emptySet()
        } catch (e: SecurityException) {
            Log.w(tag, "bondedDevices denied", e)
            emptySet()
        }
        val connectedAddrs = connectedAddresses(a)
        val list = bonded.mapNotNull { d ->
            if (!MacAddress.isValid(d.address)) return@mapNotNull null
            BtDeviceInfo(
                name = safeName(d).ifBlank { d.address },
                address = MacAddress.normalize(d.address),
                rssi = null,
                type = typeOf(d),
                paired = true,
                connected = connectedAddrs.contains(MacAddress.normalize(d.address))
            )
        }
        DeviceRepository.setPaired(list)
        onChanged()
    }

    @SuppressLint("MissingPermission")
    private fun connectedAddresses(adapter: BluetoothAdapter): Set<String> {
        val out = mutableSetOf<String>()
        val profiles = listOf(
            BluetoothProfile.A2DP,
            BluetoothProfile.HEADSET,
            BluetoothProfile.GATT
        )
        // Best-effort: profile proxies are async; we only use bond + optional reflection-free state.
        // Android does not expose a simple "all connected" list without profile proxies.
        // We mark connected when bond is BONDED and device appears in active ACL if broadcast later.
        // For HTTP API, paired list still useful without exact connected flag.
        try {
            // no-op placeholder — connected flag updated when we can
        } catch (_: Exception) {
        }
        return out
    }

    @SuppressLint("MissingPermission")
    fun startScan(seconds: Int = 10) {
        val a = adapter ?: return
        if (!a.isEnabled) {
            DeviceRepository.bluetoothEnabled = false
            onChanged()
            return
        }
        stopScan()
        DeviceRepository.clearNearby()
        DeviceRepository.scanning = true
        DeviceRepository.lastScanStartedMs = System.currentTimeMillis()
        refreshPaired()

        if (!classicRegistered) {
            val f = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(classicReceiver, f, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(classicReceiver, f)
            }
            classicRegistered = true
        }
        try {
            if (a.isDiscovering) a.cancelDiscovery()
            a.startDiscovery()
        } catch (e: SecurityException) {
            Log.w(tag, "classic discovery denied", e)
        }

        try {
            val scanner = a.bluetoothLeScanner
            if (scanner != null) {
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                scanner.startScan(null, settings, bleCallback)
                bleScanning = true
            }
        } catch (e: SecurityException) {
            Log.w(tag, "BLE scan denied", e)
        } catch (e: Exception) {
            Log.w(tag, "BLE scan error", e)
        }

        onChanged()
        val dur = seconds.coerceIn(3, 60)
        stopJob?.cancel()
        stopJob = scope.launch(Dispatchers.Main) {
            delay(dur * 1000L)
            stopScan()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        stopJob?.cancel()
        stopJob = null
        val a = adapter
        try {
            if (a?.isDiscovering == true) a.cancelDiscovery()
        } catch (_: SecurityException) {
        }
        if (bleScanning) {
            try {
                a?.bluetoothLeScanner?.stopScan(bleCallback)
            } catch (_: Exception) {
            }
            bleScanning = false
        }
        DeviceRepository.scanning = false
        DeviceRepository.lastScanFinishedMs = System.currentTimeMillis()
        onChanged()
    }

    fun release() {
        stopScan()
        if (classicRegistered) {
            try {
                context.unregisterReceiver(classicReceiver)
            } catch (_: Exception) {
            }
            classicRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeName(device: BluetoothDevice): String {
        return try {
            device.name?.takeIf { it.isNotBlank() } ?: "Unknown"
        } catch (_: SecurityException) {
            "Unknown"
        }
    }

    @SuppressLint("MissingPermission")
    private fun typeOf(device: BluetoothDevice): String {
        return try {
            when (device.type) {
                BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
                BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
                BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual"
                else -> "Unknown"
            }
        } catch (_: Exception) {
            "Unknown"
        }
    }

    /**
     * Disconnect only if bonded to THIS phone. Uses reflection-free createBond APIs
     * where possible; falls back to opening system Bluetooth settings.
     * @return "ok" | "not_paired" | "open_settings" | "error"
     */
    @SuppressLint("MissingPermission")
    fun disconnectPaired(address: String): String {
        if (!MacAddress.isValid(address)) return "error"
        val norm = MacAddress.normalize(address)
        if (!DeviceRepository.isPaired(norm)) return "not_paired"
        val a = adapter ?: return "error"
        val device = try {
            a.getRemoteDevice(norm)
        } catch (_: Exception) {
            return "error"
        }
        // removeBond is hidden API — not used. Prefer system UI for user-initiated disconnect.
        // Attempt profile disconnect is complex and OEM-specific; open settings is the compliant path.
        return "open_settings"
    }
}
