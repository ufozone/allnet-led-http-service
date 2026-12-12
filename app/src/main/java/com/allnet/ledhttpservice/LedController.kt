package com.allnet.ledhttpservice

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.Executors

sealed class SetLedResult {
    data class Success(val mode: String, val pending: Boolean) : SetLedResult()
    object InvalidWake : SetLedResult()
    object InvalidMode : SetLedResult()
    data class ExecutionFailed(val message: String) : SetLedResult()
}

/**
 * Singleton controller for handling LED hardware commands.
 * Manages desired vs last-applied mode states, screen readiness tracking, and hardware delays.
 */
object LedController {
    private const val TAG = "LedController"
    private const val PREFS_NAME = "LedControllerPrefs"
    private const val KEY_DESIRED_MODE = "desired_mode"
    private const val KEY_LAST_APPLIED_MODE = "last_applied_mode"
    private const val KEY_LAST_MODE_LEGACY = "last_mode"

    // Timing Constants
    const val DEFAULT_SCREEN_SETTLE_DELAY_MS = 2500L
    const val ACTIVE_DISPLAY_DELAY_MS = 200L
    const val POST_ON_DELAY_MS = 500L
    const val POST_WAKE_REPEAT_DELAY_MS = 300L

    // LinkedHashMap to preserve the logical order of public modes (dim_up/dim_down disabled)
    private val modeMap = linkedMapOf(
        // Brightness
        //"dim_up" to "0x00",
        //"dim_down" to "0x01",
        // Power
        "off" to "0x02",
        "on" to "0x03",
        // Base Colors
        "red" to "0x04",
        "green" to "0x05",
        "blue" to "0x06",
        "white" to "0x07",
        // Extended Colors
        "orange_red" to "0x08",
        "orange" to "0x0C",
        "yellow_orange" to "0x10",
        "yellow" to "0x14",
        "turquoise" to "0x09",
        "light_blue" to "0x0D",
        "cyan" to "0x11",
        "medium_blue" to "0x0A",
        "blue_green" to "0x15",
        "violet" to "0x0E",
        "purple" to "0x12",
        "pink" to "0x16",
        // Dynamic Effects
        "flash" to "0x0B",
        "strobe" to "0x0F",
        "fade" to "0x13",
        "smooth" to "0x17"
    )

    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null

    private val singleThreadExecutor = Executors.newSingleThreadExecutor()
    @OptIn(ExperimentalCoroutinesApi::class)
    private val hardwareDispatcher = singleThreadExecutor.asCoroutineDispatcher()
    private val hardwareScope = CoroutineScope(hardwareDispatcher + SupervisorJob())

    private var deferredScreenOnJob: Job? = null

    // Screen Readiness Tracking
    private var screenOnRealtime: Long = -1L
    private var screenSettleDeadline: Long = -1L

    /**
     * Initializes the controller with a context to enable disk persistence.
     */
    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val p = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p

        // Migrate legacy "last_mode" preference if present
        if (!p.contains(KEY_DESIRED_MODE) || !p.contains(KEY_LAST_APPLIED_MODE)) {
            if (p.contains(KEY_LAST_MODE_LEGACY)) {
                val legacyMode = p.getString(KEY_LAST_MODE_LEGACY, "unknown") ?: "unknown"
                val editor = p.edit()
                if (!p.contains(KEY_DESIRED_MODE)) {
                    editor.putString(KEY_DESIRED_MODE, legacyMode)
                }
                if (!p.contains(KEY_LAST_APPLIED_MODE)) {
                    editor.putString(KEY_LAST_APPLIED_MODE, legacyMode)
                }
                editor.apply()
            }
        }
    }

    private fun getContext(): Context = checkNotNull(appContext) { "LedController must be initialized." }
    private fun getPrefs(): SharedPreferences = checkNotNull(prefs) { "LedController must be initialized." }

    fun getAvailableModes(): List<String> = modeMap.keys.toList()

    fun getDesiredMode(): String {
        return getPrefs().getString(KEY_DESIRED_MODE, "unknown") ?: "unknown"
    }

    private fun setDesiredMode(mode: String) {
        getPrefs().edit().putString(KEY_DESIRED_MODE, mode).apply()
    }

    fun getLastAppliedMode(): String {
        return getPrefs().getString(KEY_LAST_APPLIED_MODE, "unknown") ?: "unknown"
    }

    private fun setLastAppliedMode(mode: String) {
        getPrefs().edit().putString(KEY_LAST_APPLIED_MODE, mode).apply()
    }

    /**
     * Checks if display is active AND screen settling interval has fully elapsed.
     */
    @Synchronized
    fun isScreenReadyAndSettled(): Boolean {
        val context = appContext ?: return false
        if (!WakeHelper.isInteractive(context)) {
            return false
        }

        val now = SystemClock.elapsedRealtime()

        // If startup occurred while display is interactive and readiness is unknown,
        // conservatively use the full settling interval once.
        if (screenOnRealtime < 0L) {
            val settleDelay = SettingsManager.getScreenSettleDelayMs()
            screenOnRealtime = now
            screenSettleDeadline = now + settleDelay
            scheduleScreenOnJob(screenSettleDeadline)
            return false
        }

        return now >= screenSettleDeadline
    }

    fun isPending(): Boolean {
        val desired = getDesiredMode()
        val lastApplied = getLastAppliedMode()
        val isReady = isScreenReadyAndSettled()
        val isJobActive = synchronized(this) { deferredScreenOnJob?.isActive == true }

        if (!isReady && desired != "unknown") {
            return true
        }
        if (isJobActive) {
            return true
        }
        return desired != "unknown" && desired != lastApplied
    }

    /**
     * Handles LED mode request with optional wake parameter.
     */
    fun setLed(modeName: String, wakeParam: String? = null): SetLedResult {
        // 1. Validate wake parameter if provided
        if (wakeParam != null) {
            val w = wakeParam.trim().lowercase()
            if (w != "true" && w != "false") {
                return SetLedResult.InvalidWake
            }
        }

        // 2. Validate mode (dim_up / dim_down disabled in modeMap)
        val normalizedMode = modeName.trim().lowercase()
        if (!modeMap.containsKey(normalizedMode)) {
            return SetLedResult.InvalidMode
        }

        val wakeRequested = wakeParam?.trim()?.lowercase() == "true"
        val isInteractive = WakeHelper.isInteractive(getContext())

        Log.d(TAG, "setLed: mode=$normalizedMode, wakeParam=$wakeParam, isInteractive=$isInteractive")

        // Persist desired mode
        setDesiredMode(normalizedMode)

        if (wakeRequested && !isInteractive) {
            WakeHelper.wakeDevice()
        }

        if (isScreenReadyAndSettled()) {
            // Display is active and settled: apply immediately on serialized hardware thread
            return runBlocking(hardwareDispatcher) {
                val success = executeHardwareSequenceActive(normalizedMode)
                if (success) {
                    SetLedResult.Success(mode = normalizedMode, pending = false)
                } else {
                    SetLedResult.ExecutionFailed("Failed to apply mode: $normalizedMode")
                }
            }
        } else {
            // Display is inactive or currently settling: leave deferred
            return SetLedResult.Success(mode = normalizedMode, pending = true)
        }
    }

    /**
     * Called when ACTION_SCREEN_ON broadcast is received.
     */
    @Synchronized
    fun onScreenActivated() {
        val now = SystemClock.elapsedRealtime()
        val settleDelay = SettingsManager.getScreenSettleDelayMs()
        screenOnRealtime = now
        screenSettleDeadline = now + settleDelay

        Log.d(TAG, "Screen activated. Setting readiness deadline in $settleDelay ms.")
        scheduleScreenOnJob(screenSettleDeadline)
    }

    /**
     * Called when ACTION_SCREEN_OFF broadcast is received.
     */
    @Synchronized
    fun onScreenDeactivated() {
        screenOnRealtime = -1L
        screenSettleDeadline = -1L
        deferredScreenOnJob?.cancel()
        deferredScreenOnJob = null
        Log.d(TAG, "Screen deactivated. Cleared readiness deadline.")
    }

    @Synchronized
    private fun scheduleScreenOnJob(deadline: Long) {
        // Do not recreate/restart job if already scheduled for this deadline
        if (deferredScreenOnJob?.isActive == true) {
            return
        }

        deferredScreenOnJob = hardwareScope.launch {
            val waitTime = deadline - SystemClock.elapsedRealtime()
            if (waitTime > 0) {
                delay(waitTime)
            }

            // Recheck display interactivity before writing
            if (!WakeHelper.isInteractive(getContext())) {
                Log.d(TAG, "Display is inactive after settling delay. Keeping state pending.")
                return@launch
            }

            // Read latest desired state AFTER settling delay
            val desired = getDesiredMode()
            if (desired != "unknown") {
                Log.d(TAG, "Settling delay complete. Applying latest desired mode: $desired")
                executeHardwareSequencePostWake(desired)
            } else {
                Log.d(TAG, "No desired mode set. Skipping post-wake execution.")
            }
        }
    }

    /**
     * Hardware sequence for active & settled display:
     * 1. Wait 200ms (ACTIVE_DISPLAY_DELAY_MS).
     * 2. Conditional internal ON (0x03) + 500ms delay.
     * 3. Target command ONCE.
     */
    private suspend fun executeHardwareSequenceActive(targetMode: String): Boolean {
        if (!WakeHelper.isInteractive(getContext())) return false

        delay(ACTIVE_DISPLAY_DELAY_MS)

        if (!WakeHelper.isInteractive(getContext())) return false

        val code = modeMap[targetMode] ?: return false
        val lastApplied = getLastAppliedMode()

        if ((lastApplied == "off" || lastApplied == "unknown") && targetMode != "on" && targetMode != "off") {
            Log.d(TAG, "State transition from $lastApplied to $targetMode. Sending internal ON command (0x03).")
            val onResult = ShellExecutor.executeRootCommand(getCommand("0x03"))
            if (!onResult.success) {
                Log.e(TAG, "Internal ON command failed: ${onResult.stderr}")
                return false
            }
            delay(POST_ON_DELAY_MS)
        }

        if (!WakeHelper.isInteractive(getContext())) return false

        Log.d(TAG, "Sending target command (active): $targetMode ($code)")
        val result = ShellExecutor.executeRootCommand(getCommand(code))

        if (result.success) {
            setLastAppliedMode(targetMode)
            Log.d(TAG, "Successfully applied mode (active): $targetMode")
            return true
        } else {
            Log.e(TAG, "Failed to apply target mode: $targetMode")
            return false
        }
    }

    /**
     * Hardware sequence for post-activation (first application after screen wake):
     * 1. Conditional internal ON (0x03) + 500ms delay.
     * 2. Target command (1st write).
     * 3. Wait 300ms (POST_WAKE_REPEAT_DELAY_MS).
     * 4. Target command (2nd write - post-wake repeat).
     */
    private suspend fun executeHardwareSequencePostWake(targetMode: String): Boolean {
        if (!WakeHelper.isInteractive(getContext())) return false

        val code = modeMap[targetMode] ?: return false
        val lastApplied = getLastAppliedMode()

        if ((lastApplied == "off" || lastApplied == "unknown") && targetMode != "on" && targetMode != "off") {
            Log.d(TAG, "Post-wake transition from $lastApplied to $targetMode. Sending internal ON (0x03).")
            val onResult = ShellExecutor.executeRootCommand(getCommand("0x03"))
            if (!onResult.success) {
                Log.e(TAG, "Post-wake internal ON failed: ${onResult.stderr}")
                return false
            }
            delay(POST_ON_DELAY_MS)
        }

        if (!WakeHelper.isInteractive(getContext())) return false

        Log.d(TAG, "Sending 1st target command (post-wake): $targetMode ($code)")
        val firstResult = ShellExecutor.executeRootCommand(getCommand(code))
        if (!firstResult.success) {
            Log.e(TAG, "Post-wake 1st target write failed for $targetMode")
            return false
        }

        delay(POST_WAKE_REPEAT_DELAY_MS)

        if (!WakeHelper.isInteractive(getContext())) return false

        Log.d(TAG, "Sending 2nd target command (post-wake repeat): $targetMode ($code)")
        val secondResult = ShellExecutor.executeRootCommand(getCommand(code))
        if (secondResult.success) {
            setLastAppliedMode(targetMode)
            Log.d(TAG, "Successfully applied mode (post-wake repeated): $targetMode")
            return true
        } else {
            Log.e(TAG, "Post-wake 2nd target write failed for $targetMode")
            return false
        }
    }

    private fun getCommand(code: String): String {
        return "sh -c \"echo 'w $code' > /sys/devices/platform/led_con_h/zigbee_reset\""
    }

    // Testing helper
    internal fun resetStateForTesting(
        desired: String = "unknown",
        lastApplied: String = "unknown",
        ready: Boolean = true
    ) {
        setDesiredMode(desired)
        setLastAppliedMode(lastApplied)
        synchronized(this) {
            deferredScreenOnJob?.cancel()
            deferredScreenOnJob = null
            if (ready) {
                screenOnRealtime = SystemClock.elapsedRealtime() - 10000L
                screenSettleDeadline = screenOnRealtime
            } else {
                screenOnRealtime = -1L
                screenSettleDeadline = -1L
            }
        }
    }
}
