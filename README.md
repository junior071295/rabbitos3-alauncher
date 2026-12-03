# r1 Personal AI Launcher (Gemini + Offline AI)

Launcher dedicado para Android que convierte un **Pixel 4a con LineageOS** en un asistente personal estilo **rabbit r1 / rabbitOS 3**, combinando:
- **Gemini Cloud (Interactions API v1)** online (`gemini-4-hydrogen`, `gemini-4-argon`, `gemini-4-neon`, `gemini-3.5-flash-lite`) con **Google Search** y **Rabbit Vision Camera**.
- **IA Offline 100% local en el dispositivo** mediante **Google LiteRT-LM (`0.19.1`)** (corre modelos `.litertlm` como **Qwen3 0.6B** o **Gemma 4 E2B** directamente en el Pixel 4a sin internet).
- **Memoria local persistente + Contexto de Gemini unificados**: una sola conversación continua y una bóveda local SQLite (`LocalMemoryDb`) compartida entre Gemini online y el modelo offline.

## Qué incluye

- **Launcher dedicado (`CATEGORY_HOME`) en negro OLED `#000000` + naranja `#FF4D00`**:
  - **Rabbit Companion Orb** animado que reacciona en vivo a `idle`, `listening` (nivel del micrófono), `thinking`, `speaking` y modo `local offline`.
  - **Botón físico Push-to-Talk (PTT)**: usa **Volumen Abajo** del Pixel 4a como botón físico del r1 para hablarle, más micrófono en pantalla, cámara Vision y teclado.
  - **Respuestas habladas (TTS)** que funcionan también 100% offline.
- **Acceso a tu contexto de Gemini + Memoria local (`memory & context`)**:
  - Pega o importa tu **Gemini Saved Info** (`gemini.google.com/saved-info`), instrucciones de Gems o perfil personal; se guarda en SQLite local y se inyecta tanto en **Gemini Cloud** como en el **modelo offline**.
  - **Guardado automático de memoria**: di *"recuerda que..."* / *"remember that..."* (funciona incluso sin internet) o deja que Gemini extraiga hechos duraderos automáticamente con `[MEMORY: ...]`.
  - **Continuidad Online ↔ Offline**: cuando conversas offline, los turnos quedan guardados en local y se sincronizan automáticamente al contexto de Gemini la próxima vez que te conectes a Wi-Fi.
  - **Respaldo / Importación JSON** en 1 toque.
- **IA Offline en 1 toque (LiteRT-LM)**:
  - Descarga **Qwen3 0.6B (~600 MB, sin token, súper rápido en Pixel 4a)** o **Gemma 4 E2B (~2.6 GB)** directo desde **Settings → Offline Local AI**, o importa cualquier `.litertlm` por USB/ADB.
  - Control de RAM: botón **Preload / Unload RAM** y soporte CPU + GPU (OpenCL con fallback automático a CPU).
- **Menú de Ajustes coherente estilo rabbit r1**:
  - Se abre tocando el ícono superior, **deslizando hacia abajo** desde el borde superior o **agitando el Pixel 4a**.
  - Wi-Fi (panel nativo flotante), Bluetooth, brillo en vivo, auto-suspensión, **Docked mode**, volúmenes, háptica, telemetría del Pixel 4a (RAM libre, batería/°C, almacenamiento) y salida de emergencia a Ajustes de LineageOS.

## Descargar o compilar el APK

- **Desde GitHub Actions (más fácil)**: cada push a `main` compila automáticamente el APK optimizado en **Actions → Build rabbitOS 3 Launcher APK → Artifacts → `rabbitOS3-launcher-apk`**.
- **Localmente**:
```bash
./gradlew assembleRelease
```
El APK optimizado quedará en `app/build/outputs/apk/release/app-release.apk`.

## Instalar y limpiar LineageOS en Pixel 4a (`sunfish`)

Conecta tu Pixel 4a con **Depuración USB** activada:

**Linux / macOS:**
```bash
chmod +x scripts/*.sh
./scripts/debloat-pixel4a-lineageos.sh --apk app/build/outputs/apk/release/app-release.apk
```

**Windows (PowerShell):**
```powershell
.\scripts\debloat-pixel4a-lineageos.ps1 -ApkPath .\app\build\outputs\apk\release\app-release.apk
```

### Banderas opcionales
- `--no-phone` / `-NoPhone`: desactiva Teléfono y Mensajes para usarlo como r1 puro por Wi-Fi.
- `--disable-gapps` / `-DisableGapps`: desactiva apps pesadas de Google (mantiene servicios de voz/TTS y WebView intactos).
- `--disable-stock-launcher` / `-DisableStockLauncher`: desactiva Trebuchet tras configurar el launcher como Home predeterminado.
- `--push-model <archivo.litertlm>` (Linux/macOS): copia un modelo `.litertlm` directo a la carpeta privada de la app por ADB.

### Restaurar LineageOS (100% reversible)
```bash
./scripts/restore-lineageos.sh
```
