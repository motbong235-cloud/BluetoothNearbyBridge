package com.nearbybridge.bluetooth

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Holds NanoHTTPD + scanner while the companion is active.
 * Bound to loopback only — safe for Termux localhost access (same device).
 */
class BridgeService : Service() {
    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Main + job)
    private var api: LocalApiServer? = null
    private var scanner: BluetoothScanner? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotification())
        scanner = BluetoothScanner(this, scope) { /* UI polls repository */ }
        scanner?.refreshPaired()
        api = LocalApiServer(
            onScanRequest = { sec -> scanner?.startScan(sec) },
            onOpenSettings = {
                val i = Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(i)
            },
            onRefreshPaired = { scanner?.refreshPaired() }
        )
        try {
            api?.start()
        } catch (e: Exception) {
            Log.e(TAG, "API start failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SCAN -> {
                val sec = intent.getIntExtra(EXTRA_SECONDS, 10)
                scanner?.startScan(sec)
            }
            ACTION_STOP_SCAN -> scanner?.stopScan()
            ACTION_REFRESH_PAIRED -> scanner?.refreshPaired()
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scanner?.release()
        scanner = null
        try {
            api?.stop()
        } catch (_: Exception) {
        }
        api = null
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.service_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.service_title))
            .setContentText(getString(R.string.service_text))
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "BridgeService"
        const val CHANNEL_ID = "nearby_bridge"
        const val NOTIF_ID = 8765
        const val ACTION_SCAN = "com.nearbybridge.bluetooth.SCAN"
        const val ACTION_STOP_SCAN = "com.nearbybridge.bluetooth.STOP_SCAN"
        const val ACTION_REFRESH_PAIRED = "com.nearbybridge.bluetooth.REFRESH_PAIRED"
        const val ACTION_STOP = "com.nearbybridge.bluetooth.STOP"
        const val EXTRA_SECONDS = "seconds"
    }
}
