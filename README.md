# Ableton Macro Control (Android + WebSocket Bridge)

App nativa de Android (**Kotlin + Jetpack Compose**) para controlar **Macros y FX de Ableton Live** por red local mediante un **bridge WebSocket en Python** con **autodescubrimiento UDP**.

## Estructura

- `bridge/` — Servidor WebSocket (`:8765`) + respondedor de autodescubrimiento UDP (`:8766`) conectado a **AbletonOSC** (con modo `--mock` para probar sin Ableton abierto).
- `android/` — Proyecto Android Studio nativo con Compose, OkHttp WebSocket, selector de tracks/dispositivos, bypass on/off y knobs rotativos multitouch (doble tap para resetear al 50%).

## 1. Ejecutar el bridge en tu PC

```bash
cd bridge
pip install -r requirements.txt

# Probar con pistas y macros simuladas:
python3 server.py --mock

# Conectar a Ableton Live (requiere AbletonOSC instalado en Remote Scripts):
python3 server.py
```

## 2. Compilar / instalar la app Android

1. Abre la carpeta `android/` en **Android Studio**.
2. Espera a que Gradle sincronice.
3. Conecta tu celular por USB (con depuración USB activada) y presiona **Run**.
4. Asegúrate de que tu PC y tu celular estén en el mismo Wi-Fi.
5. En la app, toca **Autodescubrir Ableton en Red Local** (o escribe la IP manualmente si tu router bloquea broadcast UDP).
