package com.allnet.ledhttpservice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputComponent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.allnet.ledhttpservice.ui.theme.LEDHTTPServiceTheme
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        SettingsManager.init(this)
        LedController.init(this)

        // Ensure service is running
        startService(Intent(this, LedService::class.java))

        setContent {
            LEDHTTPServiceTheme {
                MainAppScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen() {
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (selectedTab == 0) "LED HTTP Service Dashboard" else "Service Settings") },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Dashboard, contentDescription = "Dashboard") },
                    label = { Text("Dashboard") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            if (selectedTab == 0) {
                DashboardScreen()
            } else {
                SettingsScreen()
            }
        }
    }
}

@Composable
fun DashboardScreen() {
    val context = LocalContext.current
    val ipAddress = remember { getLocalIpAddress() ?: "Unknown" }
    val modes = remember { LedController.getAvailableModes() }

    var desiredMode by remember { mutableStateOf(LedController.getDesiredMode()) }
    var lastAppliedMode by remember { mutableStateOf(LedController.getLastAppliedMode()) }
    var isPending by remember { mutableStateOf(LedController.isPending()) }
    var isInteractive by remember { mutableStateOf(WakeHelper.isInteractive(context)) }
    var isReady by remember { mutableStateOf(LedController.isScreenReadyAndSettled()) }

    fun refreshStatus() {
        desiredMode = LedController.getDesiredMode()
        lastAppliedMode = LedController.getLastAppliedMode()
        isPending = LedController.isPending()
        isInteractive = WakeHelper.isInteractive(context)
        isReady = LedController.isScreenReadyAndSettled()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            ),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.SettingsInputComponent,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val statusText = if (LedService.isServerRunning) {
                        "Running on Port ${LedService.activePort}"
                    } else {
                        LedService.serverError ?: "Server Stopped"
                    }
                    Text(
                        statusText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (LedService.isServerRunning) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.error
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.1f)
                )

                Text("Device Name: ${SettingsManager.getDeviceName(context)}", style = MaterialTheme.typography.bodyMedium)
                Text("Network Address: $ipAddress", style = MaterialTheme.typography.bodyMedium)
                Text("Desired Mode: $desiredMode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Last Applied Mode: $lastAppliedMode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Pending Application: ${if (isPending) "Yes (Deferred)" else "No"}", style = MaterialTheme.typography.bodyMedium)
                Text("Screen State: ${if (isInteractive) (if (isReady) "Active & Settled" else "Active (Settling...)") else "Inactive"}", style = MaterialTheme.typography.bodyMedium)
            }
        }

        Text(
            "Available LED Modes",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .align(Alignment.Start)
                .padding(bottom = 8.dp, start = 4.dp),
            color = MaterialTheme.colorScheme.primary
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 140.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(modes) { mode ->
                FilledTonalButton(
                    onClick = {
                        LedController.setLed(mode)
                        refreshStatus()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        mode.replace("_", " ").uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollState = rememberScrollState()

    var deviceName by remember { mutableStateOf(SettingsManager.getDeviceName(context)) }
    var httpPortText by remember { mutableStateOf(SettingsManager.getHttpPort().toString()) }
    var settleDelayText by remember { mutableStateOf(SettingsManager.getScreenSettleDelayMs().toString()) }
    var bootStart by remember { mutableStateOf(SettingsManager.getBootStart()) }
    var keepCpuAwake by remember { mutableStateOf(SettingsManager.getKeepCpuAwake()) }

    var isBatteryIgnored by remember {
        mutableStateOf(isBatteryOptimizationIgnored(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBatteryIgnored = isBatteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Device Name Setting
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Device Name", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Defaults to tablet device name. Used in dashboard title and mDNS advertisement.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text("Device Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (SettingsManager.setDeviceName(deviceName)) {
                            LedService.restartServer(context)
                            Toast.makeText(context, "Device name saved", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Invalid device name (1-64 chars)", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Save Name")
                }
            }
        }

        // HTTP Port Setting
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("HTTP Server Port", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Default: 8080 (Valid range: 1024–65535)", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = httpPortText,
                    onValueChange = { httpPortText = it.filter { c -> c.isDigit() } },
                    label = { Text("Port Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val port = httpPortText.toIntOrNull() ?: 0
                        if (SettingsManager.setHttpPort(port)) {
                            LedService.restartServer(context)
                            Toast.makeText(context, "HTTP Port saved", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Invalid port (1024-65535)", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Save Port")
                }
            }
        }

        // LED Readiness Delay Setting
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LED readiness delay after screen activation (ms)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Shared screen-settling interval observed for all screen activations before applying LED commands. Default: 2500 ms (Range: 1000–30000 ms).", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = settleDelayText,
                    onValueChange = { settleDelayText = it.filter { c -> c.isDigit() } },
                    label = { Text("Delay (ms)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val delayVal = settleDelayText.toLongOrNull() ?: 0L
                        if (SettingsManager.setScreenSettleDelayMs(delayVal)) {
                            Toast.makeText(context, "Readiness delay saved", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Invalid delay (1000-30000 ms)", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Save Delay")
                }
            }
        }

        // Boot Startup & CPU Wake Lock Switches
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Service Execution Options", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Start service on boot", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("Automatically launch background service when device boots up.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = bootStart,
                        onCheckedChange = {
                            bootStart = it
                            SettingsManager.setBootStart(it)
                        }
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Keep CPU awake (recommended for always-on devices)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("Holds a PARTIAL_WAKE_LOCK to prevent CPU sleeping. Does not turn on or keep display awake. Note: Increases power consumption.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = keepCpuAwake,
                        onCheckedChange = {
                            keepCpuAwake = it
                            SettingsManager.setKeepCpuAwake(it)
                            LedService.restartServer(context)
                        }
                    )
                }
            }
        }

        // Battery Optimization Exemption
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Battery Optimization Exemption", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (isBatteryIgnored) "Battery optimization exemption is ACTIVE." else "Battery optimization is currently ENABLED (may delay background execution).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isBatteryIgnored) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Text(
                    "Exempting the app prevents Android OS from throttling the persistent local HTTP service. Note: Permission usage is subject to Google Play policy requirements.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = {
                        requestBatteryOptimizationExemption(context)
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Disable battery optimization")
                }
            }
        }
    }
}

fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    return pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
}

fun requestBatteryOptimizationExemption(context: Context) {
    if (isBatteryOptimizationIgnored(context)) {
        Toast.makeText(context, "Battery optimization exemption is already active.", Toast.LENGTH_SHORT).show()
        return
    }

    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            context.startActivity(fallbackIntent)
            Toast.makeText(context, "Direct request unavailable. Opening battery settings.", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(context, "Battery optimization settings unavailable on this device.", Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Returns the first non-loopback IPv4 address found on the device.
 */
fun getLocalIpAddress(): String? {
    try {
        val interfaces = NetworkInterface.getNetworkInterfaces()
        while (interfaces.hasMoreElements()) {
            val networkInterface = interfaces.nextElement()
            val addresses = networkInterface.inetAddresses
            while (addresses.hasMoreElements()) {
                val inetAddress = addresses.nextElement()
                if (!inetAddress.isLoopbackAddress && inetAddress is Inet4Address) {
                    return inetAddress.hostAddress
                }
            }
        }
    } catch (ex: Exception) {
        ex.printStackTrace()
    }
    return null
}
