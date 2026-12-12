# LED HTTP Service for ALLNET Meeting Room Tablet (RK3399)

Control the LED frame of an **ALLNET Meeting Room RGB LED Tablet RK3399 running Android 10** through a local HTTP API.

The app provides a foreground service, a local control dashboard, configurable background-operation settings, and mDNS network discovery.

**Root access is required.**

> [!IMPORTANT]
> Starting with v3.0, LED requests do not wake an inactive display by default.
> The requested mode is stored and applied after the next display activation.
> Add `wake=true` to wake the display and apply the mode after the hardware-settling delay.

## Contents

- [Features](#features)
- [Supported hardware](#supported-hardware)
- [Quick start](#quick-start)
- [LED modes](#led-modes)
- [HTTP API](#http-api)
- [State management and display behavior](#state-management-and-display-behavior)
- [Hardware timing](#hardware-timing)
- [App settings](#app-settings)
- [mDNS discovery](#mdns-discovery)
- [Build instructions](#build-instructions)
- [Installation](#installation)
- [Permissions and background operation](#permissions-and-background-operation)
- [Project structure](#project-structure)
- [Troubleshooting](#troubleshooting)
- [Upgrading from v2.1](#upgrading-from-v21)
- [Security and limitations](#security-and-limitations)
- [License](#license)

## Features

- **Local HTTP API** using NanoHTTPD
- **Configurable HTTP port**, defaulting to `8080`
- **Named LED modes** for colors, power control, and hardware effects
- **Deferred updates** while the display is inactive
- **Optional display wake-up** using `wake=true`
- **Persistent desired and last-applied modes**
- **Screen-readiness tracking** and configurable hardware-settling delay
- **Post-wake command repetition** for reliable hardware operation
- **mDNS discovery** using `_allnet-led._tcp.`
- **Configurable device name**
- **Optional startup after boot**
- **Optional partial CPU wake lock**
- **Battery optimization exemption request**
- **Material 3 Dashboard and Settings tabs**
- **Browser-based control page**

## Supported hardware

| Item | Requirement |
|---|---|
| Device | ALLNET Meeting Room RGB LED Tablet RK3399 Android 10 |
| Chipset | Rockchip RK3399 |
| Target operating system | Android 10 |
| Root | Working `su` access for this app |
| LED interface | `/sys/devices/platform/led_con_h/zigbee_reset` |

Compatibility depends on the tablet's firmware and LED driver. A matching Android version alone does not guarantee support.

The Android emulator can be used to test parts of the UI and application logic, but it cannot validate the physical LED interface.

## Quick start

1. Install the APK on the tablet.
2. Launch the app and grant root access if prompted.
3. Open the Settings tab and review the HTTP port and background-operation options.
4. Find the tablet's IP address on the dashboard.
5. Test the HTTP service:

   ```bash
   curl "http://TABLET_IP:8080/health"
   ```

6. Set the LED to red and wake the display if necessary:

   ```bash
   curl "http://TABLET_IP:8080/led?mode=red&wake=true"
   ```

If the display was inactive, the request is deferred while the display wakes and the hardware settles. Use `/status` to inspect pending application.

All examples below assume the default port `8080`. Replace it if you configure a different port.

## LED modes

The following public mode names are supported in this logical order.

| Group | Modes |
|---|---|
| Power | `off`, `on` |
| Base colors | `red`, `green`, `blue`, `white` |
| Extended colors | `orange_red`, `orange`, `yellow_orange`, `yellow`, `turquoise`, `light_blue`, `cyan`, `medium_blue`, `blue_green`, `violet`, `purple`, `pink` |
| Effects | `flash`, `strobe`, `fade`, `smooth` |

Mode values are case-insensitive; surrounding whitespace is trimmed. No additional color-name aliases are provided.

`dim_up` and `dim_down` are disabled and are not included in the public mode list.

These are device-specific hardware presets, not arbitrary RGB colors. Effect speed and custom RGB values are not configurable through this API.

Internal hardware codes are not accepted or returned by the HTTP API.

## HTTP API

### Base URL

```text
http://<tablet-ip>:<configured-port>
```

Default:

```text
http://<tablet-ip>:8080
```

The endpoints documented below use `GET`. JSON endpoints return `application/json`; `/` returns HTML.

No authentication is required. Use this API only on a trusted network.

### Endpoint overview

| Endpoint | Purpose |
|---|---|
| `GET /` | Browser-based control page |
| `GET /health` | HTTP service health check |
| `GET /status` | Desired mode, last applied mode, and pending status |
| `GET /modes` | List supported mode names |
| `GET /wake` | Wake the display |
| `GET /led?mode={name}` | Request a mode using a query parameter |
| `GET /led/{name}` | Request a mode using the path |
| `GET /help` | Machine-readable endpoint overview |

### `GET /`

Returns an HTML control page with LED state information and controls.

Open the following URL in a browser:

```text
http://TABLET_IP:8080/
```

The page displays the desired mode, last applied mode, and whether application is pending.

### `GET /health`

Checks whether the HTTP server is responding.

```bash
curl "http://TABLET_IP:8080/health"
```

Response — `200 OK`:

```json
{
  "success": true
}
```

This is a service health check, not a test of root access or LED hardware availability.

### `GET /status`

Returns the current application state.

```bash
curl "http://TABLET_IP:8080/status"
```

Example response — `200 OK`:

```json
{
  "success": true,
  "service": "led-http-service",
  "deviceName": "Meeting Room Tablet",
  "port": 8080,
  "desiredMode": "red",
  "lastAppliedMode": "green",
  "pending": true
}
```

| Field | Meaning |
|---|---|
| `success` | The status request succeeded |
| `service` | Service identifier |
| `deviceName` | Configured or automatically resolved device name |
| `port` | Active HTTP listening port |
| `desiredMode` | Latest stored requested mode |
| `lastAppliedMode` | Mode whose hardware command sequence last completed successfully |
| `pending` | The controller reports outstanding or deferred application |

A mode may be reported as `unknown` if no corresponding state has been stored yet.

`pending` can be true while the screen is inactive, while hardware settling or application is in progress, or when the desired mode differs from the last applied mode.

> [!NOTE]
> These values describe the application's tracked state, not hardware readback.
> A successful shell command does not verify the visible LED color.
> Changes made by another app are not automatically reflected here.

### `GET /modes`

Returns all supported public modes in their configured logical order.

```bash
curl "http://TABLET_IP:8080/modes"
```

Response — `200 OK`:

```json
{
  "modes": [
    "off",
    "on",
    "red",
    "green",
    "blue",
    "white",
    "orange_red",
    "orange",
    "yellow_orange",
    "yellow",
    "turquoise",
    "light_blue",
    "cyan",
    "medium_blue",
    "blue_green",
    "violet",
    "purple",
    "pink",
    "flash",
    "strobe",
    "fade",
    "smooth"
  ]
}
```

### `GET /wake`

Requests display activation using:

```bash
input keyevent KEYCODE_WAKEUP
```

Example:

```bash
curl "http://TABLET_IP:8080/wake"
```

Response — `200 OK`:

```json
{
  "success": true,
  "action": "wake"
}
```

When an inactive display wakes, the screen-activation handling applies the stored desired mode after the configured settling interval.

This endpoint does not select a new LED mode. Its response does not mean that any deferred LED update has already completed.

### `GET /led?mode={name}`

Requests a mode using the `mode` query parameter.

```bash
curl "http://TABLET_IP:8080/led?mode=red"
```

### `GET /led/{name}`

Equivalent path-based form:

```bash
curl "http://TABLET_IP:8080/led/red"
```

Use one mode-selection form per request.

#### Parameters

| Parameter | Required | Values | Meaning |
|---|---|---|---|
| `mode` | Required on `/led` | A supported mode name | Requested LED mode |
| `wake` | No | `true`, `false` | Whether to wake an inactive display |

For `/led/{name}`, the path supplies the mode.

If `wake` is omitted, it behaves like `wake=false`.

#### Display already active and settled

The requested mode is applied through the hardware command sequence.

Response — `200 OK`:

```json
{
  "success": true,
  "mode": "red",
  "pending": false
}
```

#### Display inactive, without `wake=true`

The desired mode is persisted, but the display remains off.

```bash
curl "http://TABLET_IP:8080/led?mode=red"
```

Response — `202 Accepted`:

```json
{
  "success": true,
  "mode": "red",
  "pending": true
}
```

The mode is applied after the next screen activation and settling interval.

If several modes are requested before application, the latest desired mode is used.

#### Display inactive, with `wake=true`

The desired mode is stored and display activation is requested:

```bash
curl "http://TABLET_IP:8080/led?mode=red&wake=true"
```

Or:

```bash
curl "http://TABLET_IP:8080/led/red?wake=true"
```

Application remains deferred until the screen is ready, so the response can be `202 Accepted` with `pending: true`.

Requests received while the display is still settling are also deferred.

> [!IMPORTANT]
> `202 Accepted` means the request was accepted for later application.
> It does not confirm that the LEDs have changed.
> Check `/status` for subsequent application state.

#### Error responses

Invalid mode — `400 Bad Request`:

```json
{
  "success": false,
  "message": "Invalid 'mode' parameter: invalid_mode"
}
```

Invalid wake value — `400 Bad Request`:

```json
{
  "success": false,
  "message": "Invalid 'wake' parameter value"
}
```

Hardware execution failure during immediate application — `500 Internal Server Error`:

```json
{
  "success": false,
  "message": "Failed to apply mode: red"
}
```

A deferred operation cannot report a later hardware failure through the original, already-completed HTTP response. Inspect status and application logs when troubleshooting.

### `GET /help`

Returns a JSON endpoint overview.

```bash
curl "http://TABLET_IP:8080/help"
```

Response — `200 OK`:

```json
{
  "endpoints": [
    "/health",
    "/status",
    "/wake",
    "/led?mode={name}&wake={true|false}",
    "/led/{name}?wake={true|false}",
    "/modes",
    "/help"
  ]
}
```

### HTTP status summary

| Status | Meaning |
|---|---|
| `200 OK` | Request completed successfully |
| `202 Accepted` | Valid LED request accepted for deferred application |
| `400 Bad Request` | Invalid or missing LED request input |
| `404 Not Found` | Unknown endpoint; response is plain text |
| `500 Internal Server Error` | Immediate LED command sequence failed |

### Practical examples

```bash
# Request red without waking an inactive display
curl "http://TABLET_IP:8080/led?mode=red"

# Request green and wake the display if necessary
curl "http://TABLET_IP:8080/led/green?wake=true"

# Switch the LEDs off, waking the display if necessary
curl "http://TABLET_IP:8080/led/off?wake=true"

# Enable a hardware effect
curl "http://TABLET_IP:8080/led/fade?wake=true"

# Wake the display without selecting a new mode
curl "http://TABLET_IP:8080/wake"

# Inspect state, including response headers
curl -i "http://TABLET_IP:8080/status"
```

## State management and display behavior

The app persists two separate values:

- **`desiredMode`**: the latest requested mode.
- **`lastAppliedMode`**: the mode whose hardware command sequence last completed successfully.

This separation allows requests to be accepted while the display is inactive.

The normal flow is:

1. Validate the request.
2. Store the desired mode.
3. Wake the display only if requested.
4. If the display is inactive or still settling, defer hardware execution.
5. After screen activation and settling, read and apply the latest desired mode.

When the screen turns off, readiness tracking is reset and delayed screen-activation work is cancelled.

The desired state remains stored for a later activation.

## Hardware timing

On this tablet, LED commands are only reliable while the display is active and the hardware has settled.

### Timing values

| Timing | Default | Purpose |
|---|---:|---|
| Screen-settling delay | 2500 ms | Wait after display activation before applying the desired mode |
| Active-display delay | 200 ms | Short delay before an active-display command sequence |
| Internal power-on delay | 500 ms | Wait after a required internal `on` command |
| Post-wake repetition interval | 300 ms | Gap between the two post-wake target writes |

Only the screen-settling delay is exposed as an app setting.

The same configured settling delay is used for manual activation and service-triggered wake-up.

### Active and settled display

1. Wait 200 ms.
2. If the last applied mode is `off` or `unknown`, and the target is neither `on` nor `off`:
    - send internal `on`;
    - wait 500 ms.
3. Send the target command once.
4. Update the last applied mode if successful.

### After display activation

1. Wait for the configured settling deadline.
2. Read the latest desired mode.
3. Perform the conditional internal power-on step if needed.
4. Send the target command.
5. Wait 300 ms.
6. Send the target command again.
7. Update the last applied mode after the complete sequence succeeds.

The second write is intentional, even if the first shell command returns success.

For an `off` or `unknown` → color transition after activation, the default intentional waiting time is approximately:

```text
2500 ms settling + 500 ms after internal on + 300 ms repetition interval
= 3300 ms
```

Actual duration also includes display wake-up, shell execution, and scheduling overhead.

### Hardware interface

Internally, root commands write to:

```text
/sys/devices/platform/led_con_h/zigbee_reset
```

The shell execution utility captures exit status, stdout, and stderr for diagnostics.

## App settings

Open the **Settings** tab to configure the service.

| Setting | Default | Description |
|---|---|---|
| HTTP port | `8080` | Listening port, valid range `1024–65535` |
| Device name | Android device name | Name used by the app and mDNS advertisement |
| Start service on boot | Enabled | Start the foreground service after device boot |
| Keep CPU awake | Disabled | Hold a partial CPU wake lock while the service runs |
| LED readiness delay | `2500` ms | Screen-settling interval, valid range `1000–30000` ms |

### Device name

If no custom name is saved, the app resolves a default in this order:

1. Android system device name
2. Device model
3. `ALLNET LED HTTP Service`

Custom names must be nonblank and no longer than 64 characters.

### HTTP port

Changing the port requires the HTTP listener to be rebound. Check the app's status for binding errors and use the active port shown by the app.

Update external integrations when changing this value.

### CPU wake lock

**Keep CPU awake** uses a `PARTIAL_WAKE_LOCK`.

It can help the background service remain responsive while the display is off. It does not turn on or keep on the display.

Keeping the CPU awake can increase power consumption.

### Battery optimization

Use **Disable battery optimization** to request an exemption specifically for this app.

Where supported, Android presents a confirmation dialog. The app falls back to system settings if the direct request is unavailable.

The displayed exemption status refreshes when returning to the app.

An exemption and a foreground service can improve background availability, but do not guarantee uninterrupted operation on every firmware.

## mDNS discovery

While running, the service advertises itself using Android Network Service Discovery.

| Property | Value |
|---|---|
| Service type | `_allnet-led._tcp.` |
| Instance name | Configured device name |
| Port | Active HTTP service port |

TXT records:

| Key | Meaning |
|---|---|
| `id` | Persistent installation UUID |
| `name` | Device name |
| `appVersion` | Advertised application-version metadata |

The installation ID remains stable across normal app restarts and configuration changes. Clearing app data or reinstalling without restoring data may create a new ID.

### Discovery examples

macOS:

```bash
dns-sd -B _allnet-led._tcp local.
```

Linux with Avahi:

```bash
avahi-browse -r _allnet-led._tcp
```

Discovery typically requires clients and the tablet to be on the same multicast-capable network. VLAN boundaries or access-point isolation can block discovery.

You can still connect directly using the tablet's IP address and port.

## Build instructions

### Android Studio

1. Clone this repository.
2. Open it in Android Studio.
3. Allow Gradle synchronization to finish.
4. Install the SDK and Java components requested by the project.
5. Build a debug APK using **Build → Build Bundle(s) / APK(s) → Build APK(s)**. Menu wording may vary by Android Studio version.

### Command line

Linux/macOS:

```bash
./gradlew assembleDebug
```

Windows:

```powershell
.\gradlew.bat assembleDebug
```

Default debug APK location:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Release APK

Use Android Studio's **Generate Signed Bundle / APK** action and select **APK**.

Alternatively, configure release signing before running:

```bash
./gradlew assembleRelease
```

A release build is not automatically signed unless signing has been configured.

Keep your release keystore secure. Future updates must use the same signing identity.

### Unit tests

```bash
./gradlew testDebugUnitTest
```

Automated tests do not replace physical-tablet testing of LED timing and root behavior.

## Installation

### Using ADB

Enable USB debugging, connect the tablet, and run:

```bash
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The `-r` option updates an existing installation while preserving app data, provided the package and signing identity are compatible.

### Manual installation

1. Copy the APK to the tablet.
2. Open it in a file manager.
3. Allow installation from that source if Android requests it.
4. Install the app.

### First launch

1. Open the app manually.
2. Grant root access if prompted.
3. Review the service settings.
4. Consider enabling the CPU wake lock for permanently powered installations.
5. Request battery optimization exemption if needed.
6. Test LED control on the real hardware.

Boot startup may require the app to have been launched once after installation.

## Permissions and background operation

| Permission / mechanism | Purpose |
|---|---|
| `INTERNET` | HTTP service and network communication |
| `RECEIVE_BOOT_COMPLETED` | Optional startup after boot |
| `FOREGROUND_SERVICE` | Foreground service with a persistent notification |
| `WAKE_LOCK` | Optional partial CPU wake lock |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | User-initiated battery optimization exemption request |

The application also declares a cleartext-traffic policy. API traffic uses unencrypted HTTP, not HTTPS.

Root access is separate from Android's normal app permissions. The app must be allowed to execute `su`.

## Project structure

| Component | Responsibility |
|---|---|
| `MainActivity` | Compose Dashboard and Settings UI |
| `LedService` | Foreground service, HTTP listener, and service lifecycle |
| `LedHttpServer` | HTTP routing and responses |
| `LedController` | Desired/applied state, readiness tracking, timing, and LED commands |
| `SettingsManager` | Persistent settings, default device name, and installation UUID |
| `ShellExecutor` | Root process execution and structured command results |
| `WakeHelper` | Display-interactivity checks and wake requests |
| `WakeLockManager` | Optional partial CPU wake-lock management |
| `MdnsAdvertiser` | mDNS registration |
| `BootReceiver` | Startup after boot when enabled |

## Troubleshooting

### A request succeeds, but the LEDs do not change immediately

Check the HTTP status and `pending` value.

`202 Accepted` is expected if the display is inactive or still settling. Activate the display or use `wake=true`, then inspect `/status`.

### The old color appears briefly after wake-up

The hardware can restore its previous visible state before the app applies the desired mode.

The settling delay and repeated target write accommodate this behavior.

### The first request after wake-up is unreliable

Increase **LED readiness delay** in Settings. The default is 2500 ms, but firmware or device differences may require more time.

### The service is unreachable with the display off

Check:

- whether the service is running;
- the tablet's network connection;
- battery optimization settings;
- the optional CPU wake lock;
- firmware-specific background restrictions.

### The port does not work

Check the active port in the app, verify that another app is not using it, and confirm that the client can reach the tablet over the network.

### Root commands fail

Confirm that the app itself has root permission. Root access through ADB alone does not establish that app processes can use `su`.

Also verify that the hardware sysfs path exists on the device.

### Discovery does not find the tablet

Check multicast support and network isolation. Try connecting directly by IP address.

Avoid running another LED-control app concurrently, since it can change the hardware without updating this app's tracked state.

## Upgrading from v2.1

### Display wake-up is now optional

Previously, LED requests automatically woke the display.

To retain that behavior, change:

```text
/led?mode=red
```

to:

```text
/led?mode=red&wake=true
```

### Status fields changed

Replace uses of `lastMode` with:

- `desiredMode` for the requested mode;
- `lastAppliedMode` for the last successfully completed hardware sequence.

### Accept deferred responses

Integrations must handle `202 Accepted` as a successfully queued request.

Do not interpret it as confirmation of a visible LED change. Inspect `/status` when completion matters.

### Review service settings

Boot startup, CPU wake-lock behavior, the port, and LED readiness delay are configurable in the app.

The controller includes migration of the legacy stored `last_mode` preference into the separated state model where applicable.

## Security and limitations

- The HTTP API has no authentication.
- Traffic is unencrypted.
- Anyone with network access to the service can issue control requests.
- Do not expose the service directly to the internet.
- Use network isolation, firewall rules, or a secured external gateway where appropriate.
- The LED interface is hardware- and firmware-specific.
- LED operation depends on display activation and hardware readiness.
- Application state is not verified LED hardware readback.
- A foreground service, CPU wake lock, or battery exemption cannot guarantee continuous operation on all Android firmware.
- This API is different from the MeetTwo LED API. Do not assume endpoint or hardware compatibility.

## License

This project is licensed under the [MIT License](LICENSE).