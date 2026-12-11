# LED HTTP Service for ALLNET Meeting Room Tablet (RK3399)

## Overview
LED HTTP Service is an Android application specifically designed for the **ALLNET Meeting Room RGB LED Tablet RK3399 Android 10**. It acts as a bridge between your network and the tablet's hardware LED bar, exposing a local HTTP API to control the light frame remotely.

The app is built to be a robust background utility, running as a persistent Foreground Service that automatically starts on system boot. It handles hardware behaviors, screen interactivity detection, deferred state execution, and serialized timing, ensuring reliable LED control for integration with room booking systems and automation platforms.

## Features
- **Local HTTP API**: Lightweight NanoHTTPD server running on port 8080.
- **Hardware LED Control**: Direct manipulation of the RGB LED bar via root-level sysfs commands.
- **Separated State Architecture**: Distinguishes `desiredMode` (requested target state) from `lastAppliedMode` (successfully written hardware state).
- **Default Inactive Screen Handling**: Keeps display off by default when receiving commands while inactive, applying the desired state automatically on next screen activation after an ~800 ms settling delay.
- **Optional Wake Parameter**: Supports `wake=true` parameter on LED endpoints (`/led?mode=red&wake=true`, `/led/red?wake=true`) to wake an inactive display before applying state.
- **Serialized Execution**: All hardware operations run on a single background coroutine thread to prevent race conditions and main thread blocking.
- **Persistent State**: Persists requested modes across service restarts and reboots.
- **Auto-Start on Boot**: Automatically initializes the service when the tablet finishes booting.
- **Foreground Service**: Maintains a persistent background process with a system notification.
- **Material 3 Dashboard**: Polished, tablet-optimized local UI to monitor status and manually test modes.

## Hardware / Target Device
- **Device**: ALLNET Meeting Room RGB LED Tablet RK3399 Android 10 (10" or 15" variants).
- **Chipset**: Rockchip RK3399.
- **OS**: Android 10 (API 29).
- **Requirement**: The device **must have root access** for shell commands to reach the hardware platform.

## How It Works

### Hardware Command
The LED bar is controlled by writing specific hex codes to the kernel's platform driver:
`sh -c "echo 'w $CODE' > /sys/devices/platform/led_con_h/zigbee_reset"`

### State Model & Screen Interactivity
1. **Active Display**:
   - Validates and persists `desiredMode`.
   - Executes hardware command sequence immediately.
   - Updates `lastAppliedMode` upon successful completion.
   - Returns `200 OK` (`"pending": false`).
2. **Inactive Display**:
   - Validates and persists `desiredMode`.
   - Leaves the display off by default (unless `wake=true` is supplied).
   - Returns `202 Accepted` (`"pending": true`).
   - Automatically applies the latest desired mode when the display next wakes up, following a centrally defined ~800 ms hardware-settling delay (`DELAY_SCREEN_ON_SETTLE`).
3. **Optional `wake` Parameter**:
   - Missing or `wake=false`: Does not wake an inactive display.
   - `wake=true`: Wakes an inactive display via `input keyevent KEYCODE_WAKEUP`. The dynamic `ACTION_SCREEN_ON` receiver then applies the latest desired state after the settling delay.
   - If the display is already active, state is applied immediately regardless of `wake`.
   - Invalid `wake` values are rejected with `400 Bad Request` before altering state.

### Power-On Logic
If `lastAppliedMode` is `off` or `unknown`, and the requested target mode is neither `off` nor `on`:
1. Sends internal `on` (0x03) command.
2. Waits ~200 ms.
3. Sends target mode command exactly once.
4. Updates `lastAppliedMode` only if sequence succeeds.

### Relative Brightness Actions
`dim_up` and `dim_down` are relative actions:
- Executed immediately when requested while display is active.
- Queued as one-shot actions while display is inactive and consumed after execution on next activation.
- Never replayed on subsequent activations after completion.

## LED Modes
**Power & Relative**
- `off`, `on`, `dim_up`, `dim_down`

**Base Colors**
- `red`, `green`, `blue`, `white`

**Extended Colors**
- `orange_red`, `orange`, `yellow_orange`, `yellow`, `turquoise`, `light_blue`, `cyan`, `medium_blue`, `blue_green`, `violet`, `purple`, `pink`

**Dynamic Effects**
- `flash`, `strobe`, `fade`, `smooth`

## HTTP API
Server listens on **port 8080**.

### Endpoints

#### 1. Home / Dashboard
`GET /`
Returns a tablet-friendly HTML control panel.

#### 2. Health Check
`GET /health`
- **Response**: `{"success": true}`

#### 3. Service Status
`GET /status`
- **Response**:
  ```json
  {
    "success": true,
    "service": "led-http-service",
    "desiredMode": "red",
    "lastAppliedMode": "red",
    "pending": false
  }
  ```

#### 4. List Available Modes
`GET /modes`
- **Response**: `{"modes": ["dim_up", "dim_down", "off", "on", "red", ... ]}`

#### 5. Wake Display
`GET /wake`
- Wakes display via `KEYCODE_WAKEUP` and triggers pending LED state application on screen activation.
- **Response**: `{"success": true, "action": "wake"}`

#### 6. Set LED Mode
`GET /led?mode={name}&wake={true|false}` or `GET /led/{name}?wake={true|false}`
- **Parameters**: `mode` (string), optional `wake` (boolean string: `true` or `false`).
- **Synchronous Response (`200 OK`)**:
  ```json
  {
    "success": true,
    "mode": "red",
    "pending": false
  }
  ```
- **Deferred Response (`202 Accepted`)**:
  ```json
  {
    "success": true,
    "mode": "red",
    "pending": true
  }
  ```
- **Invalid Parameter Response (`400 Bad Request`)**:
  ```json
  {
    "success": false,
    "message": "Invalid 'wake' parameter value"
  }
  ```

#### 7. Help
`GET /help`
- **Response**: Returns JSON endpoint overview and parameter specs.

## Verification & Hardware Checks

### Automated Tests
Run unit tests locally using Gradle:
```bash
./gradlew test
```

### Manual Hardware Checks (Physical Tablet)
1. **Active Display**: Send `GET /led?mode=green` while screen is on. Verify green light turns on immediately (`200 OK`, `pending: false`).
2. **Inactive Display without Wake**: Turn off tablet screen manually. Send `GET /led?mode=blue`. Verify response is `202 Accepted` (`pending: true`) and screen stays off. Turn screen on manually. Verify blue light turns on after ~800 ms settling delay.
3. **Inactive Display with `wake=true`**: Turn off tablet screen. Send `GET /led?mode=red&wake=true`. Verify response is `202 Accepted` (`pending: true`), screen turns on automatically, and red light turns on after settling delay without sending another HTTP request.
4. **Coalesced Deferred Requests**: Turn off tablet screen. Send `GET /led?mode=blue`, then `GET /led?mode=yellow`. Turn screen on. Verify only yellow light turns on.
5. **Deferred Off**: Turn off screen. Send `GET /led?mode=off`. Turn screen on. Verify LEDs turn off after settling delay.
6. **No Duplicate Power-On**: With last applied mode as `off`, send `GET /led?mode=on`. Verify `on` (0x03) command is sent exactly once.
7. **Brightness Actions**: Send `GET /led?mode=dim_up` while screen is off. Turn screen on. Verify brightness action is executed once and consumed (not replayed on subsequent screen activations).
8. **Invalid Parameters**: Send `GET /led?mode=invalid` or `GET /led?mode=red&wake=foo`. Verify `400 Bad Request` is returned and state is unchanged.

## License
MIT License
