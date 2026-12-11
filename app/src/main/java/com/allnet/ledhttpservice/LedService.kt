package com.allnet.ledhttpservice

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Foreground service that hosts the LED HTTP server.
 * Optimized for Android 10 (API 29).
 */
class LedService : Service() {

    private val TAG = "LedService"
    private val CHANNEL_ID = "LedServiceChannel"
    private var httpServer: LedHttpServer? = null

    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_ON) {
                Log.d(TAG, "ACTION_SCREEN_ON received")
                LedController.onScreenActivated()
            }
        }
    }

    override fun onCreate() {
        // Critical: Initialize LedController first to ensure persistence works for all subsequent calls
        LedController.init(this)

        super.onCreate()
        createNotificationChannel()

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LED HTTP Service")
            .setContentText("Server running on port 8080...")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        // startForeground with type was added in API 29
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, notification)
        }

        registerScreenOnReceiver()
        startServer()
    }

    private fun registerScreenOnReceiver() {
        try {
            val filter = IntentFilter(Intent.ACTION_SCREEN_ON)
            registerReceiver(screenOnReceiver, filter)
            Log.d(TAG, "Registered ACTION_SCREEN_ON receiver")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register screenOnReceiver: ${e.message}")
        }
    }

    private fun startServer() {
        httpServer = LedHttpServer(8080)
        try {
            httpServer?.start()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(screenOnReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister screenOnReceiver: ${e.message}")
        }
        httpServer?.stop()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "LED HTTP Service Channel",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }
}
