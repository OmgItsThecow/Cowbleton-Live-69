# Cowbleton Live 69 (Android + Windows Bridge)

App nativa de Android (**Kotlin + Jetpack Compose**) para controlar **Clips, Mixer, Macros y FX de Ableton Live** por Wi-Fi local mediante **CowbletonBridge.exe**.

## Uso rápido (usuarios)

1. Ve a [**Releases**](https://github.com/OmgItsThecow/Cowbleton-Live-69/releases/latest).
2. Descarga **`CowbletonLive69-vX.X.X.apk`** e instálalo en tu teléfono Android.
3. Descarga **`CowbletonBridge.exe`** en tu PC con Windows y ábrelo (no requiere Python). Cuando Windows Firewall pregunte, haz clic en **Allow / Permitir**.
4. Asegúrate de tener **AbletonOSC** instalado y activo en Ableton Live, y que tu PC y teléfono estén en el mismo Wi-Fi.
5. En la app, toca **Autodescubrir Ableton en Red Local** (o escribe la IP de tu PC manualmente).

## Para desarrolladores (desde el código fuente)

### Bridge en Python

```bash
git clone https://github.com/OmgItsThecow/Cowbleton-Live-69.git
cd Cowbleton-Live-69/bridge
pip install -r requirements.txt

# Conectar a Ableton Live (requiere AbletonOSC instalado en Remote Scripts):
python3 server.py

# Probar con pistas y macros simuladas:
python3 server.py --mock
```

### App Android

Abre la carpeta `android/` en **Android Studio**, sincroniza Gradle y ejecuta **Run**.
