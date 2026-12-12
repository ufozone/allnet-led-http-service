package com.allnet.ledhttpservice

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * Manages CPU PARTIAL_WAKE_LOCK lifecycle safely.
 */
object WakeLockManager {
    private const val TAG = "WakeLockManager"
    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    fun updateWakeLock(context: Context, enabled: Boolean) {
        if (enabled) {
            if (wakeLock == null || wakeLock?.isHeld == false) {
                val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LEDHTTPService::CpuWakeLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                    Log.d(TAG, "PARTIAL_WAKE_LOCK acquired")
                }
            }
        } else {
            release()
        }
    }

    @Synchronized
    fun release() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
                Log.d(TAG, "PARTIAL_WAKE_LOCK released")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception releasing wake lock: ${e.message}")
        }
        wakeLock = null
    }

    @Synchronized
    fun isHeld(): Boolean = wakeLock?.isHeld == true
}
