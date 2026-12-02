# Bluetooth Nearby Bridge V1

Android 15 companion app: scans nearby Classic + BLE devices and exposes a **localhost-only** HTTP API for a Python dashboard in Termux.

**Package:** `com.nearbybridge.bluetooth`  
**API:** `http://127.0.0.1:8765` (bound to loopback only)

---

## Features

- Bluetooth Classic discovery + BLE scan  
- Paired device list  
- RSSI (dBm) + approximate proximity labels  
- Dark UI, EN / ខ្មែរ  
- Disconnect → opens **system Bluetooth settings** (only for devices paired with this phone)  
- No jamming, spoofing, or third-party forced disconnect  

---

## API endpoints

| Method | Path | Description |
|--------|------|-------------|
| GET | `/status` | Service + BT state |
| GET | `/scan?seconds=10` | Start scan (3–60s), returns current devices |
| GET | `/devices` | Nearby + merged list |
| GET | `/paired` | Bonded devices only |
| GET | `/open-settings` | Open system Bluetooth settings |
| GET | `/disconnect?address=AA:BB:CC:DD:EE:FF` | Only if paired; opens settings |

### Example `/status`

```json
{
  "status": "success",
  "service": "Bluetooth Nearby Bridge V1",
  "api": "http://127.0.0.1:8765",
  "bluetooth_enabled": true,
  "scanning": false,
  "nearby_count": 3,
  "paired_count": 2
}
```

### Example `/devices`

```json
{
  "status": "success",
  "devices": [
    {
      "name": "Bluetooth Speaker",
      "address": "AA:BB:CC:DD:EE:FF",
      "rssi": -55,
      "type": "BLE",
      "paired": false,
      "connected": false,
      "proximity": "near",
      "proximity_note": "approximate"
    }
  ],
  "scanning": true
}
```

---

## Open in Android Studio

1. **File → Open** → select folder `BluetoothNearbyBridge`  
2. Sync Gradle (Android Studio downloads the wrapper if needed)  
3. Connect phone (Android 8+ / recommended 12–15) with USB debugging  
4. Run **app** (debug)  

### Build debug APK (CLI)

```bash
cd BluetoothNearbyBridge
# If no wrapper yet, use Android Studio once, or:
gradle wrapper --gradle-version 8.9
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Install:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Permissions (Android 12–15)

Runtime:

- `BLUETOOTH_SCAN`  
- `BLUETOOTH_CONNECT`  
- `POST_NOTIFICATIONS` (API 33+)  

Legacy (API ≤ 30): `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION`

Grant when prompted. If denied, Scan will request again.

---

## Termux / Python integration

1. Install and **open** the Android app (starts foreground service + API).  
2. In Termux (same phone):

```bash
pkg install python
pip install requests
python bluetooth_nearby_termux_bridge.py
```

Sample client (save as `bluetooth_nearby_termux_bridge.py`):

```python
#!/usr/bin/env python3
"""Bluetooth Nearby Bridge — Termux client for Android Companion API."""
import json
import time
import urllib.request
import urllib.error

BASE = "http://127.0.0.1:8765"

def get(path: str):
    url = BASE + path
    try:
        with urllib.request.urlopen(url, timeout=30) as r:
            return json.loads(r.read().decode())
    except urllib.error.URLError as e:
        return {"status": "error", "message": str(e)}

def main():
    print("Status:", json.dumps(get("/status"), indent=2, ensure_ascii=False))
    print("Starting 10s scan…")
    print(json.dumps(get("/scan?seconds=10"), indent=2, ensure_ascii=False))
    time.sleep(11)
    print("Devices:", json.dumps(get("/devices"), indent=2, ensure_ascii=False))
    print("Paired:", json.dumps(get("/paired"), indent=2, ensure_ascii=False))

if __name__ == "__main__":
    main()
```

**Note:** Termux and the app must run on the **same device**. The API is not reachable from a PC unless you use `adb reverse`:

```bash
adb reverse tcp:8765 tcp:8765
curl http://127.0.0.1:8765/status
```

---

## Troubleshooting

| Issue | Fix |
|-------|-----|
| API connection refused | Open the app; keep it (or service) running |
| Empty scan | Turn on Bluetooth; grant permissions; wait full scan duration |
| No MAC on some devices | Android privacy may hide addresses for non-paired BLE |
| Disconnect does nothing silent | By design opens **system Settings** for paired devices only |
| Port 8765 in use | Force-stop other apps; reboot; or change `LocalApiServer.PORT` |

---

## Security

- Server binds **`127.0.0.1` only**  
- Rejects non-loopback clients in `serve()`  
- MAC validated before disconnect  
- Disconnect only if address is in **bonded** set of this phone  

---

## Project layout

```
BluetoothNearbyBridge/
  app/src/main/java/com/nearbybridge/bluetooth/
    MainActivity.kt
    BridgeService.kt
    BluetoothScanner.kt
    LocalApiServer.kt
    DeviceRepository.kt
    DeviceAdapter.kt
    Models.kt
    PermissionHelper.kt
    BridgeApp.kt
  app/src/main/AndroidManifest.xml
  app/build.gradle.kts
  README.md
```
