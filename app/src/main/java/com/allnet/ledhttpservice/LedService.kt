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
 * Foreground service that hosts the LED HTTP server and manages device receivers and mDNS.
 */
class LedService : Service() {

    private val TAG = "LedService"
    private val CHANNEL_ID = "LedServiceChannel"
    private var httpServer: LedHttpServer? = null

    companion object {
        var isServerRunning: Boolean = false
            private set
        var activePort: Int = 8080
            private set
        var serverError: String? = null
            private set

        private var instance: LedService? = null

        fun restartServer(context: Context) {
            instance?.reloadServerAndSettings() ?: run {
                val intent = Intent(context, LedService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    Log.d(TAG, "ACTION_SCREEN_ON received")
                    LedController.onScreenActivated()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    Log.d(TAG, "ACTION_SCREEN_OFF received")
                    LedController.onScreenDeactivated()
                }
            }
        }
    }

    override fun onCreate() {
        instance = this
        SettingsManager.init(this)
        LedController.init(this)

        super.onCreate()
        createNotificationChannel()

        registerScreenReceivers()
        updateWakeLock()
        startServer(SettingsManager.getHttpPort())
    }

    fun reloadServerAndSettings() {
        updateWakeLock()
        val targetPort = SettingsManager.getHttpPort()
        val deviceName = SettingsManager.getDeviceName()

        if (httpServer != null && activePort == targetPort && isServerRunning) {
            // Port unchanged, just refresh mDNS
            MdnsAdvertiser.register(this, activePort, deviceName)
            updateNotification()
            return
        }

        // Restart server with new port
        val previousPort = activePort
        stopServer()
        val success = startServer(targetPort)
        if (!success) {
            Log.w(TAG, "Failed to start server on port $targetPort. Attempting fallback to $previousPort")
            startServer(previousPort)
        }
    }

    private fun startServer(port: Int): Boolean {
        return try {
            val server = LedHttpServer(port)
            server.start()
            httpServer = server
            isServerRunning = true
            activePort = port
            serverError = null

            MdnsAdvertiser.register(this, port, SettingsManager.getDeviceName())
            updateNotification()
            Log.d(TAG, "HTTP Server running on port $port")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start HTTP Server on port $port: ${e.message}")
            httpServer = null
            isServerRunning = false
            serverError = "Failed to bind port $port: ${e.message}"
            MdnsAdvertiser.unregister(this)
            updateNotification()
            false
        }
    }

    private fun stopServer() {
        try {
            httpServer?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping server: ${e.message}")
        }
        httpServer = null
        isServerRunning = false
        MdnsAdvertiser.unregister(this)
    }

    private fun updateWakeLock() {
        WakeLockManager.updateWakeLock(this, SettingsManager.getKeepCpuAwake())
    }

    private fun updateNotification() {
        val text = if (isServerRunning) {
            "Server running on port $activePort"
        } else {
            serverError ?: "Server stopped"
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LED HTTP Service")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .build()

        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(1, notification)
    }

    private fun registerScreenReceivers() {
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            registerReceiver(screenReceiver, filter)
            Log.d(TAG, "Registered ACTION_SCREEN_ON / ACTION_SCREEN_OFF receiver")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register screenReceiver: ${e.message}")
        }
    }

    override fun onDestroy() {
        instance = null
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister screenReceiver: ${e.message}")
        }
        stopServer()
        WakeLockManager.release()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = if (isServerRunning) "Server running on port $activePort" else (serverError ?: "Server starting...")
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LED HTTP Service")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, notification)
        }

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
