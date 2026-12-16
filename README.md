# Asistente AG Electrónica · DOCTOR4-ROBOT (v1.0)

Aplicación Android nativa (Kotlin + Jetpack Compose + SQLite FTS5 + NVIDIA NIM SSE + Voz `es-MX`) diseñada para la pantalla vertical de 27" (16:9) en modo kiosko del robot **DOCTOR4-ROBOT** (Android 10 / API 29 / `arm64-v8a`).

## Compilación a `.apk`

1. Abre la carpeta `Doctor4RobotAssistant` en **Android Studio** (Iguana / Jellyfish o superior con JDK 17).
2. Deja que Gradle sincronice dependencias (`minSdk = 26`, `targetSdk = 29`, `abiFilters = arm64-v8a`).
3. Genera el instalador:
   - Desde Android Studio: `Build > Build Bundle(s) / APK(s) > Build APK(s)`.
   - Por terminal: `./gradlew assembleDebug` (salida en `app/build/outputs/apk/debug/app-debug.apk`).
4. Instala en el robot vía ADB:
   `adb install -r app/build/outputs/apk/debug/app-debug.apk`

## Archivos editables de configuración

- `app/src/main/assets/config/ai_config.json`: Endpoint de NVIDIA NIM, API Key, modelo activo (`nvidia/nemotron-3-super` o `nvidia/llama-3.1-nemotron-ultra-253b-v1`) y PIN del panel técnico (`2026`).
- `app/src/main/assets/config/sucursal_config.json`: Datos opcionales de sucursal, dirección, horario y teléfono. También editables en vivo desde el ícono de engrane (PIN `2026`).
- `app/src/main/assets/knowledge/catalog_prebuilt.db`: Base SQLite FTS5 pre-indexada con los 34,461 productos válidos de `num partes.json`. Si actualizas `num partes.json`, ejecuta `python3 scripts/build_catalog_db.py` para regenerarla.

## Integración futura del SDK físico del robot

La interfaz `robot/RobotHardwareController.kt` está desacoplada mediante Hilt (`di/AppModule.kt`). Cuando agregues el `.aar` de DOCTOR4-ROBOT en `app/libs/`, crea una implementación real que reemplace a `StubRobotController.kt`.
