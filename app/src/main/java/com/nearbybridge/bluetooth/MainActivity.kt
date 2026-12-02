package com.nearbybridge.bluetooth

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var apiStatus: TextView
    private lateinit var scanStatus: TextView
    private lateinit var progress: ProgressBar
    private lateinit var btnScan: MaterialButton
    private lateinit var btnSettings: MaterialButton
    private lateinit var btnLang: MaterialButton
    private lateinit var empty: TextView
    private lateinit var pairedAdapter: DeviceAdapter
    private lateinit var nearbyAdapter: DeviceAdapter

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000L)
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val ok = result.values.all { it }
            if (ok) startBridgeService()
            render()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        apiStatus = findViewById(R.id.apiStatus)
        scanStatus = findViewById(R.id.scanStatus)
        progress = findViewById(R.id.progress)
        btnScan = findViewById(R.id.btnScan)
        btnSettings = findViewById(R.id.btnSettings)
        btnLang = findViewById(R.id.btnLang)
        empty = findViewById(R.id.empty)

        pairedAdapter = DeviceAdapter(showDisconnect = true) { openBtSettings() }
        nearbyAdapter = DeviceAdapter(showDisconnect = false) { }

        findViewById<RecyclerView>(R.id.listPaired).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = pairedAdapter
        }
        findViewById<RecyclerView>(R.id.listNearby).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = nearbyAdapter
        }

        btnScan.setOnClickListener {
            if (!PermissionHelper.hasAll(this)) {
                PermissionHelper.request(permissionLauncher)
                return@setOnClickListener
            }
            if (DeviceRepository.scanning) {
                sendService(BridgeService.ACTION_STOP_SCAN)
            } else {
                val i = Intent(this, BridgeService::class.java).apply {
                    action = BridgeService.ACTION_SCAN
                    putExtra(BridgeService.EXTRA_SECONDS, 12)
                }
                ContextCompat.startForegroundService(this, i)
            }
        }

        btnSettings.setOnClickListener { openBtSettings() }
        btnLang.setOnClickListener { toggleLanguage() }

        if (PermissionHelper.hasAll(this)) {
            startBridgeService()
        } else {
            PermissionHelper.request(permissionLauncher)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(refreshRunnable)
        sendService(BridgeService.ACTION_REFRESH_PAIRED)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    private fun startBridgeService() {
        val i = Intent(this, BridgeService::class.java)
        ContextCompat.startForegroundService(this, i)
    }

    private fun sendService(action: String) {
        val i = Intent(this, BridgeService::class.java).apply { this.action = action }
        ContextCompat.startForegroundService(this, i)
    }

    private fun openBtSettings() {
        startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    private fun render() {
        apiStatus.text = if (DeviceRepository.apiRunning) {
            getString(R.string.api_running)
        } else {
            getString(R.string.api_stopped)
        }
        if (DeviceRepository.scanning) {
            scanStatus.text = getString(R.string.scanning)
            btnScan.text = getString(R.string.stop_scan)
            progress.visibility = View.VISIBLE
        } else {
            scanStatus.text = if (!DeviceRepository.bluetoothEnabled) getString(R.string.bt_off) else ""
            btnScan.text = getString(R.string.scan)
            progress.visibility = View.GONE
        }
        val paired = DeviceRepository.pairedList()
        val nearby = DeviceRepository.nearbyList()
        pairedAdapter.submit(paired)
        nearbyAdapter.submit(nearby)
        empty.visibility = if (paired.isEmpty() && nearby.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun toggleLanguage() {
        val current = resources.configuration.locales[0].language
        val next = if (current == "km") Locale.ENGLISH else Locale("km")
        val config = resources.configuration
        config.setLocale(next)
        @Suppress("DEPRECATION")
        resources.updateConfiguration(config, resources.displayMetrics)
        recreate()
    }
}
