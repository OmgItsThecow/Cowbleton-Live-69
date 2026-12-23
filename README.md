[English](README.md) | [Español](README.es.md)

# Cowbleton Live 69

A native Android controller (**Kotlin + Jetpack Compose**) and standalone Windows bridge for **Ableton Live** — control Clips, Scenes, Mixer, Macros, and FX over local Wi-Fi.

**Latest version:** `v0.1.26`

## Download

Get the latest release from [GitHub Releases](https://github.com/OmgItsThecow/Cowbleton-Live-69/releases/latest):

| Platform | Artifact | Notes |
| --- | --- | --- |
| **Android** | `CowbletonLive69-vX.X.X.apk` | Signed release APK with in-app updater |
| **Windows** | `CowbletonBridge.exe` | Standalone bridge (no Python required) |

## Features

- **Clips & Scenes**: Launch clips and scenes with live AbletonOSC name, color, and status sync.
- **Mixer**: Vertical channel faders, Pan knob, Sends, and Master strip.
- **Macros & FX**: Rotary knobs and XY Pad with debounced sync and echo suppression.
- **Performance & UX**: Tap tempo, landscape split layout, keep-awake mode, and English/Spanish UI with first-launch language picker.
- **Local Network Bridge**: LAN auto-discovery, auto-reconnect, optional PIN protection, and QR code pairing.
- **Mock Mode**: Test the app without Ableton Live using `bridge/server.py --mock`.

## Tech Stack

- **Android App**: Kotlin, Jetpack Compose, Gradle (`android/`)
- **Bridge**: Python 3.12, `websockets`, `python-osc`, `qrcode`, `Pillow`, `pystray` (Windows tray icon), packaged via PyInstaller (`bridge/`)
- **DAW Integration**: [AbletonOSC](https://github.com/ideoforms/AbletonOSC) Remote Script

## Quick Start (Users)

1. Download **`CowbletonLive69-vX.X.X.apk`** and install it on your Android device.
2. Download **`CowbletonBridge.exe`** on your Windows PC and run it. When Windows Firewall prompts, click **Allow**.
3. Ensure **AbletonOSC** is installed and enabled in Ableton Live's Remote Scripts, and that your PC and phone are on the same Wi-Fi network.
4. In the app, tap **Auto-discover Ableton on Local Network** (or enter your PC's IP address manually).

## Build from Source

### Python Bridge

```bash
git clone https://github.com/OmgItsThecow/Cowbleton-Live-69.git
cd Cowbleton-Live-69/bridge
pip install -r requirements.txt

# Connect to Ableton Live (requires AbletonOSC):
python3 server.py

# Test with simulated tracks and macros:
python3 server.py --mock
```

### Android App

Open the `android/` directory in **Android Studio**, sync Gradle, and run, or build via CLI (JDK 17, Gradle 8.10.2):

```bash
cd android
gradle assembleRelease
```

---

Part of the [Cow Music Suite](https://omgitsthecow.github.io).
