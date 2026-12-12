package com.allnet.ledhttpservice

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import java.util.UUID

/**
 * Manages persistent app configuration settings.
 */
object SettingsManager {
    private const val PREFS_NAME = "LedAppSettingsPrefs"

    private const val KEY_HTTP_PORT = "http_port"
    private const val KEY_BOOT_START = "boot_start"
    private const val KEY_KEEP_CPU_AWAKE = "keep_cpu_awake"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_SETTLE_DELAY = "settle_delay_ms"
    private const val KEY_INSTALL_UUID = "install_uuid"

    const val DEFAULT_HTTP_PORT = 8080
    const val DEFAULT_BOOT_START = true
    const val DEFAULT_KEEP_CPU_AWAKE = false
    const val DEFAULT_SETTLE_DELAY_MS = 2500L

    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val p = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        if (!p.contains(KEY_INSTALL_UUID)) {
            p.edit().putString(KEY_INSTALL_UUID, UUID.randomUUID().toString()).apply()
        }
    }

    private fun getPrefs(): SharedPreferences = checkNotNull(prefs) { "SettingsManager must be initialized." }

    /**
     * Resolves the default device name using:
     * 1. Settings.Global.DEVICE_NAME
     * 2. Build.MODEL
     * 3. Fallback "ALLNET LED HTTP Service"
     */
    fun getDefaultDeviceName(context: Context? = appContext): String {
        if (context != null) {
            try {
                val globalName = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim()
                if (!globalName.isNullOrEmpty()) {
                    return globalName
                }
            } catch (_: Exception) {
                // Ignore permission or inaccessible settings issues
            }
        }

        val buildModel = Build.MODEL?.trim()
        if (!buildModel.isNullOrEmpty()) {
            return buildModel
        }

        return "ALLNET LED HTTP Service"
    }

    fun getHttpPort(): Int = getPrefs().getInt(KEY_HTTP_PORT, DEFAULT_HTTP_PORT)

    fun setHttpPort(port: Int): Boolean {
        if (port !in 1024..65535) return false
        getPrefs().edit().putInt(KEY_HTTP_PORT, port).apply()
        return true
    }

    fun getBootStart(): Boolean = getPrefs().getBoolean(KEY_BOOT_START, DEFAULT_BOOT_START)

    fun setBootStart(enabled: Boolean) {
        getPrefs().edit().putBoolean(KEY_BOOT_START, enabled).apply()
    }

    fun getKeepCpuAwake(): Boolean = getPrefs().getBoolean(KEY_KEEP_CPU_AWAKE, DEFAULT_KEEP_CPU_AWAKE)

    fun setKeepCpuAwake(enabled: Boolean) {
        getPrefs().edit().putBoolean(KEY_KEEP_CPU_AWAKE, enabled).apply()
    }

    fun getDeviceName(context: Context? = appContext): String {
        val p = prefs ?: return getDefaultDeviceName(context)
        if (p.contains(KEY_DEVICE_NAME)) {
            val savedName = p.getString(KEY_DEVICE_NAME, null)?.trim()
            if (!savedName.isNullOrEmpty()) {
                return savedName
            }
        }
        return getDefaultDeviceName(context)
    }

    fun setDeviceName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > 64) return false
        getPrefs().edit().putString(KEY_DEVICE_NAME, trimmed).apply()
        return true
    }

    fun getScreenSettleDelayMs(): Long = getPrefs().getLong(KEY_SETTLE_DELAY, DEFAULT_SETTLE_DELAY_MS)

    fun setScreenSettleDelayMs(delayMs: Long): Boolean {
        if (delayMs !in 1000L..30000L) return false
        getPrefs().edit().putLong(KEY_SETTLE_DELAY, delayMs).apply()
        return true
    }

    fun getInstallationUuid(): String {
        return getPrefs().getString(KEY_INSTALL_UUID, null)
            ?: UUID.randomUUID().toString().also { uuid ->
                getPrefs().edit().putString(KEY_INSTALL_UUID, uuid).apply()
            }
    }
}
