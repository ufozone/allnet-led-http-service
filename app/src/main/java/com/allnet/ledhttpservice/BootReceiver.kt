package com.allnet.ledhttpservice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            SettingsManager.init(context)
            if (SettingsManager.getBootStart()) {
                Log.d("BootReceiver", "Boot completed: Starting LedService as configured.")
                val serviceIntent = Intent(context, LedService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } else {
                Log.d("BootReceiver", "Boot completed: Boot startup is disabled in settings. Skipping service start.")
            }
        }
    }
}
