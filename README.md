# LED HTTP Service for ALLNET Meeting Room Tablet (RK3399)

## Overview
LED HTTP Service is an Android application specifically designed for the **ALLNET Meeting Room RGB LED Tablet RK3399 Android 10**. It acts as a bridge between your network and the tablet's hardware LED bar, exposing a local HTTP API and mDNS network discovery to control the light frame remotely.

The app runs as a persistent Foreground Service with configurable app settings, persistent state separation, screen readiness tracking, and hardware command repetition for maximum hardware reliability.

## Features
- **Local HTTP API**: NanoHTTPD server running on a configurable port (default: 8080, valid range: 1024–65535).
- **mDNS Network Discovery**: Advertises `_allnet-led._tcp.` via `NsdManager` with instance name, port, UUID, device name, and app version TXT records.
- **Hardware LED Control**: Direct manipulation of the RGB LED bar via root sysfs commands.
- **Hardware Timing & Repetition**:
  - `ACTIVE_DISPLAY_DELAY_MS` = 200 ms delay before active command sequence.
  - `POST_ON_DELAY_MS` = 500 ms delay after internal `on` (0x03) power command.
  - `POST_WAKE_REPEAT_DELAY_MS` = 300 ms delay between 1st write and 2nd repeated target write on post-activation state application.
  - `LED readiness delay` = Shared screen-settling interval observed for all screen activations (default: 2500 ms, range: 1000–30000 ms).
- **Screen Readiness Tracking (`SystemClock.elapsedRealtime()`)**:
  - Tracks display activation timestamp and deadline.
  - Requests received during screen-settling delay update `desiredMode` without executing hardware commands prematurely or resetting the settling deadline.
- **Optional Wake Parameter**: Supports `wake=true` on LED endpoints (`/led?mode=red&wake=true`) to wake an inactive display via `KEYCODE_WAKEUP`.
- **App Settings**:
  - Device Name configuration defaulting to the tablet's Android device name (`Settings.Global.DEVICE_NAME` -> `Build.MODEL` -> `ALLNET LED HTTP Service`).
  - Custom HTTP Port with binding error reporting and fallback.
  - Start service on boot toggle (`Start service on boot`).
  - Partial CPU WakeLock toggle (`Keep CPU awake (recommended for always-on devices)`).
  - Configurable screen-settling delay.
  - Direct battery optimization exemption request dialog (`Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) with automatic UI status refresh and fallback handling.
- **Material 3 Dashboard & Settings UI**: Integrated Material 3 tab interface for testing and configuration.

## Hardware / Target Device
- **Device**: ALLNET Meeting Room RGB LED Tablet RK3399 Android 10 (10" or 15" variants).
- **Chipset**: Rockchip RK3399.
- **OS**: Android 10 (API 29).
- **Requirement**: The device **must have root access** (`su`) for shell commands to reach hardware.

## How It Works

### Hardware Command
Controlled via kernel platform driver:
`sh -c "echo 'w $CODE' > /sys/devices/platform/led_con_h/zigbee_reset"`

### Hardware Sequence Logic
1. **Active & Settled Display**:
   - Waits 200 ms (`ACTIVE_DISPLAY_DELAY_MS`).
   - If `lastAppliedMode` is `off` or `unknown`, and target is neither `off` nor `on`: sends internal `on` (0x03), aborts on failure, and waits 500 ms (`POST_ON_DELAY_MS`).
   - Sends target command ONCE.
   - Updates `lastAppliedMode` on success.

2. **First Application After Screen Activation**:
   - Waits until full screen-settling delay (`DEFAULT_SCREEN_SETTLE_DELAY_MS = 2500L`) has elapsed.
   - Reads latest `desiredMode`.
   - Sends conditional internal `on` (0x03) if coming from `off`/`unknown` state and waits 500 ms.
   - Sends target command (1st write).
   - Waits 300 ms (`POST_WAKE_REPEAT_DELAY_MS`).
   - Sends target command AGAIN (2nd repeated write).
   - Updates `lastAppliedMode` only after the complete sequence succeeds.

3. **Screen Readiness Tracking**:
   - On `ACTION_SCREEN_ON`: establishes readiness deadline = `elapsedRealtime + settleDelayMs`.
   - Requests received while settling update `desiredMode` and return `202 Accepted` (`pending: true`), without interrupting or restarting the deadline.
   - On `ACTION_SCREEN_OFF`: clears readiness deadline and cancels delayed jobs.

## mDNS Discovery
Service type: `_allnet-led._tcp.`
TXT records:
- `id=<installation UUID>`
- `name=<configured device name>`
- `appVersion=1.0`

## HTTP API

### Endpoints
- `GET /` - HTML Dashboard
- `GET /health` - `{"success": true}`
- `GET /status` - Status JSON:
  ```json
  {
    "success": true,
    "service": "led-http-service",
    "deviceName": "ALLNET LED HTTP Service",
    "port": 8080,
    "desiredMode": "red",
    "lastAppliedMode": "red",
    "pending": false
  }
  ```
- `GET /modes` - JSON array of available modes. Note: `dim_up` and `dim_down` are disabled.
- `GET /wake` - Wakes display (`KEYCODE_WAKEUP`) and triggers pending LED application after settling delay.
- `GET /led?mode={name}&wake={true|false}` or `GET /led/{name}?wake={true|false}`:
  - `200 OK`: `{"success": true, "mode": "red", "pending": false}` (applied synchronously when active & settled)
  - `202 Accepted`: `{"success": true, "mode": "red", "pending": true}` (deferred application)
  - `400 Bad Request`: `{"success": false, "message": "..."}` (invalid mode or invalid wake parameter)
- `GET /help` - Endpoint overview and parameter documentation.

## License
MIT License
