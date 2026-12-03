# rabbitOS 3 Launcher (Android)

Launcher minimalista para Android diseñado para convertir un **Pixel 4a con LineageOS** en un dispositivo dedicado estilo **rabbit r1**, ejecutando exclusivamente **rabbit OS3** (`https://os3.rabbit.tech`) con una interfaz de ajustes coherente en negro OLED y naranja `#FF4D00`.

## Qué incluye

- **Launcher dedicado (`CATEGORY_HOME`)**: reemplaza la pantalla de inicio de Android, sin cajón de apps ni distracciones. El botón **Home** siempre vuelve a rabbit OS3 y el botón **Atrás** nunca cierra el launcher.
- **WebView optimizado para `os3.rabbit.tech`**:
  - Cookies persistentes y soporte para flujos de login Auth0 / SSO (sin token `; wv` en el User-Agent y soporte para ventanas popup OAuth).
  - Permisos de **micrófono**, **cámara** (WebRTC y subida de fotos directa) y archivos.
  - Pantalla **offline** con estética rabbit OLED y acceso en 1 toque al panel de Wi-Fi, con reconexión automática al recuperar red.
- **Menú de Ajustes integrado con estética rabbit r1**:
  - Se abre tocando el ícono de ajustes en la barra superior, **deslizando hacia abajo** desde el borde superior, **agitando el teléfono** (gesto clásico del r1) o con doble toque en Volumen Abajo (opcional).
  - **Accesos rápidos**: Wi-Fi (abre el panel nativo flotante de Android sin salir del launcher), Bluetooth, Silencio y **Modo Docked** (pantalla siempre encendida mientras carga).
  - **Red y dispositivos**: estado de Wi-Fi (SSID, señal, IP), todas las redes, Bluetooth y dispositivos vinculados, red móvil / modo avión.
  - **Pantalla**: brillo en tiempo real, brillo automático, tiempo de suspensión (`30s`–`30m`), modo inmersivo (oculta barras de Android) y barra superior OS3 ocultable.
  - **Sonido y háptica**: volumen multimedia, volumen de voz/llamada y vibración táctil.
  - **OS3 y controles**: recargar, limpiar caché, cerrar/reiniciar sesión, modo Desktop UA y URL personalizable.
  - **Telemetría del Pixel 4a**: RAM libre/total en vivo, batería y temperatura, almacenamiento libre, permisos y salida de emergencia a Ajustes de LineageOS / selector de launcher.
- **Scripts de optimización y debloat para Pixel 4a + LineageOS (`scripts/`)**:
  - Desactiva apps innecesarias de forma **100% reversible** (`pm disable-user --user 0`) sin tocar `WebView`, `SystemUI`, `Settings` ni teclado.
  - Activa el modo oscuro del sistema (`cmd uimode night yes`) para que los paneles nativos de Wi-Fi y Bluetooth combinen con el negro OLED.
  - Otorga permisos automáticamente, excluye el launcher de Doze y libera RAM activando `cached_apps_freezer`.

## Descargar o compilar el APK

- **Desde GitHub Actions (más fácil)**: cada push a `main` genera automáticamente el APK optimizado (R8, ~3 MB) en la pestaña **Actions -> Build rabbitOS 3 Launcher APK -> Artifacts -> `rabbitOS3-launcher-apk`**.
- **Localmente**:
```bash
./gradlew assembleRelease
```

El APK optimizado quedará en:
`app/build/outputs/apk/release/app-release.apk`

## Instalar y optimizar el Pixel 4a con LineageOS

1. Activa **Depuración USB** en tu Pixel 4a y conéctalo a tu PC.
2. Ejecuta el script de instalación y debloat:

**Linux / macOS:**
```bash
chmod +x scripts/*.sh
./scripts/debloat-pixel4a-lineageos.sh --apk app/build/outputs/apk/release/app-release.apk
```

**Windows (PowerShell):**
```powershell
.\scripts\debloat-pixel4a-lineageos.ps1 -ApkPath .\app\build\outputs\apk\release\app-release.apk
```

### Banderas opcionales del script

- `--no-phone` / `-NoPhone`: desactiva también Teléfono y Mensajes si usarás el Pixel 4a solo por Wi-Fi como un r1 puro.
- `--disable-gapps` / `-DisableGapps`: desactiva apps pesadas de Google/MindTheGapps (YouTube, Maps, Gmail, Fotos, etc.) manteniendo intacto Android/Google WebView.
- `--disable-stock-launcher` / `-DisableStockLauncher`: desactiva Trebuchet (el launcher de LineageOS) una vez configurado `rabbit OS3` como Home predeterminado.
- `--dry-run` / `-DryRun`: muestra los comandos sin modificar el dispositivo.

### Restaurar todo (reversible)

Si algún día quieres volver a usar tu Pixel 4a como teléfono normal:

```bash
./scripts/restore-lineageos.sh
```
