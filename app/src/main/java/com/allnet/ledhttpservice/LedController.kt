package com.allnet.ledhttpservice

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

sealed class SetLedResult {
    data class Success(val mode: String, val pending: Boolean) : SetLedResult()
    object InvalidWake : SetLedResult()
    object InvalidMode : SetLedResult()
    data class ExecutionFailed(val message: String) : SetLedResult()
}

/**
 * Singleton controller for handling LED hardware commands.
 * Maps mode names to hardware hex codes and handles device-specific power behavior with disk persistence.
 */
object LedController {
    private const val TAG = "LedController"
    private const val PREFS_NAME = "LedControllerPrefs"
    private const val KEY_DESIRED_MODE = "desired_mode"
    private const val KEY_LAST_APPLIED_MODE = "last_applied_mode"
    private const val KEY_LAST_MODE_LEGACY = "last_mode"

    // Timing Constants
    const val DELAY_SCREEN_ON_SETTLE = 1500L  // Settling delay after screen activation
    private const val DELAY_POST_ON = 200L      // Delay after internal 'on' command

    // LinkedHashMap to preserve the logical order of modes
    private val modeMap = linkedMapOf(
        // Brightness
        "dim_up" to "0x00",
        "dim_down" to "0x01",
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

    private val pendingBrightnessActions = ConcurrentLinkedQueue<String>()
    private var deferredScreenOnJob: Job? = null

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

    fun isPending(): Boolean {
        val desired = getDesiredMode()
        val lastApplied = getLastAppliedMode()
        val isInteractive = appContext?.let { WakeHelper.isInteractive(it) } ?: true
        val hasPendingBrightness = pendingBrightnessActions.isNotEmpty()
        val isJobActive = synchronized(this) { deferredScreenOnJob?.isActive == true }

        if (!isInteractive && desired != "unknown") {
            return true
        }
        if (hasPendingBrightness || isJobActive) {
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

        // 2. Validate mode
        val normalizedMode = modeName.trim().lowercase()
        if (!modeMap.containsKey(normalizedMode)) {
            return SetLedResult.InvalidMode
        }

        val wakeRequested = wakeParam?.trim()?.lowercase() == "true"
        val isInteractive = WakeHelper.isInteractive(getContext())

        Log.d(TAG, "setLed: mode=$normalizedMode, wakeParam=$wakeParam, isInteractive=$isInteractive")

        if (isInteractive) {
            // Display is active: apply immediately on serialized hardware thread
            return runBlocking(hardwareDispatcher) {
                if (normalizedMode == "dim_up" || normalizedMode == "dim_down") {
                    val success = executeBrightnessHardware(normalizedMode)
                    if (success) {
                        SetLedResult.Success(mode = normalizedMode, pending = false)
                    } else {
                        SetLedResult.ExecutionFailed("Failed to execute $normalizedMode")
                    }
                } else {
                    setDesiredMode(normalizedMode)
                    synchronized(this@LedController) {
                        deferredScreenOnJob?.cancel()
                    }
                    val success = executeHardwareSequence(normalizedMode)
                    if (success) {
                        SetLedResult.Success(mode = normalizedMode, pending = false)
                    } else {
                        SetLedResult.ExecutionFailed("Failed to set LED for mode: $normalizedMode")
                    }
                }
            }
        } else {
            // Display is inactive
            if (normalizedMode == "dim_up" || normalizedMode == "dim_down") {
                pendingBrightnessActions.add(normalizedMode)
            } else {
                setDesiredMode(normalizedMode)
            }

            if (wakeRequested) {
                WakeHelper.wakeDevice()
            }

            return SetLedResult.Success(mode = normalizedMode, pending = true)
        }
    }

    /**
     * Called when ACTION_SCREEN_ON broadcast is received.
     * Schedules deferred application of desired mode after hardware settling delay.
     */
    fun onScreenActivated() {
        synchronized(this) {
            deferredScreenOnJob?.cancel()
            deferredScreenOnJob = hardwareScope.launch {
                delay(DELAY_SCREEN_ON_SETTLE)

                // Recheck interactivity after delay
                if (!WakeHelper.isInteractive(getContext())) {
                    Log.d(TAG, "Screen became inactive during settling delay. Keeping state pending.")
                    return@launch
                }

                // Read latest desired state AFTER delay
                val desired = getDesiredMode()
                if (desired != "unknown") {
                    Log.d(TAG, "Applying latest desired state after screen activation delay: $desired")
                    executeHardwareSequence(desired)
                } else {
                    Log.d(TAG, "No desired state stored; skipping mode application on screen activation.")
                }

                // Process queued brightness actions
                while (pendingBrightnessActions.isNotEmpty()) {
                    if (!WakeHelper.isInteractive(getContext())) break
                    val action = pendingBrightnessActions.poll() ?: break
                    Log.d(TAG, "Executing queued brightness action after screen activation: $action")
                    executeBrightnessHardware(action)
                }
            }
        }
    }

    /**
     * Executes the hardware command sequence for a persistent target mode.
     */
    private fun executeHardwareSequence(targetMode: String): Boolean {
        if (!WakeHelper.isInteractive(getContext())) {
            Log.d(TAG, "Display not interactive. Aborting hardware sequence.")
            return false
        }

        val code = modeMap[targetMode] ?: return false
        val lastApplied = getLastAppliedMode()

        // Send internal ON command (0x03) if transitioning from off/unknown to another color/effect
        if ((lastApplied == "off" || lastApplied == "unknown") && targetMode != "on" && targetMode != "off") {
            Log.d(TAG, "State transition from $lastApplied to $targetMode. Sending internal ON command (0x03).")
            val onResult = ShellExecutor.executeRootCommand(getCommand("0x03"))
            if (!onResult.success) {
                Log.e(TAG, "Internal ON failed. Stderr: ${onResult.stderr}")
                return false
            }
            sleep(DELAY_POST_ON)
        }

        Log.d(TAG, "Sending target command for mode: $targetMode ($code)")
        val result = ShellExecutor.executeRootCommand(getCommand(code))

        if (result.success) {
            setLastAppliedMode(targetMode)
            Log.d(TAG, "Successfully applied mode: $targetMode")
            return true
        } else {
            Log.e(TAG, "Failed to apply mode: $targetMode. ExitCode: ${result.exitCode}")
            return false
        }
    }

    private fun executeBrightnessHardware(action: String): Boolean {
        if (!WakeHelper.isInteractive(getContext())) {
            return false
        }
        val code = modeMap[action] ?: return false
        val lastApplied = getLastAppliedMode()
        if (lastApplied == "off" || lastApplied == "unknown") {
            val onResult = ShellExecutor.executeRootCommand(getCommand("0x03"))
            if (!onResult.success) return false
            setLastAppliedMode("on")
            sleep(DELAY_POST_ON)
        }
        val result = ShellExecutor.executeRootCommand(getCommand(code))
        return result.success
    }

    private fun sleep(millis: Long) {
        try { Thread.sleep(millis) } catch (e: InterruptedException) { Thread.currentThread().interrupt() }
    }

    private fun getCommand(code: String): String {
        return "sh -c \"echo 'w $code' > /sys/devices/platform/led_con_h/zigbee_reset\""
    }

    // Testing helper
    internal fun resetStateForTesting(desired: String = "unknown", lastApplied: String = "unknown") {
        setDesiredMode(desired)
        setLastAppliedMode(lastApplied)
        pendingBrightnessActions.clear()
        deferredScreenOnJob?.cancel()
    }
}
