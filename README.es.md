[English](README.md) | [Español](README.es.md)

# Cowbleton Live 69

Un controlador nativo de Android (**Kotlin + Jetpack Compose**) y puente independiente para Windows para **Ableton Live**: controla Clips, Escenas, Mezclador, Macros y FX por Wi-Fi local.

**Última versión:** `v0.1.26`

## Descarga

Obtén la última versión en [GitHub Releases](https://github.com/OmgItsThecow/Cowbleton-Live-69/releases/latest):

| Plataforma | Artefacto | Notas |
| --- | --- | --- |
| **Android** | `CowbletonLive69-vX.X.X.apk` | APK de lanzamiento firmado con actualizador integrado |
| **Windows** | `CowbletonBridge.exe` | Puente independiente (no requiere Python) |

## Características

- **Clips y Escenas**: Lanza clips y escenas con sincronización en vivo de nombres, colores y estado mediante AbletonOSC.
- **Mezclador**: Faders verticales de canal, perilla de panorama (Pan), envíos (Sends) y tira Master.
- **Macros y FX**: Perillas rotatorias y XY Pad con sincronización con debounce y supresión de eco.
- **Rendimiento y UX**: Tap tempo, diseño dividido en modo horizontal, modo pantalla activa (keep-awake) e interfaz en inglés/español con selector de idioma al primer inicio.
- **Puente de Red Local**: Detección automática en LAN, reconexión automática, protección opcional con PIN y emparejamiento mediante código QR.
- **Modo Simulado (Mock)**: Prueba la aplicación sin Ableton Live usando `bridge/server.py --mock`.

## Tecnologías

- **App de Android**: Kotlin, Jetpack Compose, Gradle (`android/`)
- **Puente (Bridge)**: Python 3.12, `websockets`, `python-osc`, `qrcode`, `Pillow`, `pystray` (icono en bandeja de Windows), empaquetado con PyInstaller (`bridge/`)
- **Integración DAW**: Script remoto [AbletonOSC](https://github.com/ideoforms/AbletonOSC)

## Inicio rápido (Usuarios)

1. Descarga **`CowbletonLive69-vX.X.X.apk`** e instálalo en tu dispositivo Android.
2. Descarga **`CowbletonBridge.exe`** en tu PC con Windows y ejecútalo. Cuando el Firewall de Windows lo solicite, haz clic en **Permitir**.
3. Asegúrate de que **AbletonOSC** esté instalado y habilitado en los Remote Scripts de Ableton Live, y de que tu PC y teléfono estén en la misma red Wi-Fi.
4. En la app, toca **Auto-discover Ableton on Local Network** (o ingresa manualmente la dirección IP de tu PC).

## Compilar desde el código fuente

### Puente de Python

```bash
git clone https://github.com/OmgItsThecow/Cowbleton-Live-69.git
cd Cowbleton-Live-69/bridge
pip install -r requirements.txt

# Conectar a Ableton Live (requiere AbletonOSC):
python3 server.py

# Probar con pistas y macros simuladas:
python3 server.py --mock
```

### App de Android

Abre el directorio `android/` en **Android Studio**, sincroniza Gradle y ejecuta, o compila desde la terminal (JDK 17, Gradle 8.10.2):

```bash
cd android
gradle assembleRelease
```

---

Parte de la [Cow Music Suite](https://omgitsthecow.github.io).
