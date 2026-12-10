# Fronus Solar (Android)

Android app for the [Fronus ESP32 logger](https://github.com/kha333n/fronus-logger-esp32) and its
[backend](https://github.com/kha333n/fronus-logger-server). Runs on **Android 8.0 and newer**.

- **Home:** live energy flow (solar, battery, home, grid) with today's totals and savings.
  Away from home it shows data via the backend (about 10–20 s behind the inverter). On the
  same Wi-Fi as the logger it reads the logger directly, with values a few seconds old.
- **Charts:** day curves (solar, load, battery %), month, year and all-time bars, totals,
  self-powered share and savings. Tap or drag a chart to read a point.
- **Control:** grid relay mode and battery % limits, inverter output and charger priority,
  electricity price. Changes reach the logger with its next upload.
- **Alerts:** active alerts and history. A background check every 15 minutes notifies new ones.

Grid import is an estimate: the inverter does not measure it.

## Build

Kotlin, Jetpack Compose (Material 3), OkHttp, kotlinx.serialization, DataStore, WorkManager.
Charts are drawn with Compose Canvas, without a chart library.

```sh
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease    # shrunk; signed with the debug key until a release key is set
```

Needs JDK 17 and the Android SDK (compile SDK 37).

## Using it

1. Run the backend and create a login there (`php artisan fronus:user <name>`).
2. Open the app and enter the server address (`https://your-server`), username and password.

The app allows plain HTTP because the logger's own web page on the home network has no
HTTPS. Use HTTPS for the backend.

## License

MIT
