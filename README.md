# Fronus Solar (Android)

Android app for the [Fronus ESP32 logger](https://github.com/kha333n/fronus-logger-esp32) and its
[backend](https://github.com/kha333n/fronus-logger-server). Runs on **Android 8.0 and newer**.

- **Home:** the house with live energy flow (solar, battery, home, grid), a battery card with
  the relay and low-battery marks, and today's use split into sun, battery and grid with money
  saved and wasted. Away from home it shows data via the backend (about 10–20 s behind the
  inverter). On the same Wi-Fi as the logger it reads the logger directly, a few seconds old.
- **All readings:** every live value grouped like the logger's own page: grid, output, battery,
  solar, inverter state and flags, the inverter's current settings, and the logger itself
  (firmware, Wi-Fi signal, memory, uptime, queue).
- **Charts:** day curves (where the house's power came from, solar, battery %), month, year and
  all-time bars, an energy balance (in, out, losses) and savings with the sums behind them.
  Tap or drag a chart to read a point.
- **Control:** grid relay mode and battery % limits, output and charger priority, every other
  inverter setting the backend offers, electricity price with its history. A save sends only
  what changed; inverter changes need a review and a second confirmation.
- **Alerts:** active alerts and a day-by-day history. Push notifications when Firebase is set up
  (see below); a background check every 15 minutes covers the rest.

Grid import is an estimate: the inverter does not measure it.

## Build

Kotlin, Jetpack Compose (Material 3), OkHttp, kotlinx.serialization, DataStore, WorkManager.
Charts are drawn with Compose Canvas, without a chart library.

```sh
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease    # shrunk; signed with the debug key until a release key is set
```

Needs JDK 17 and the Android SDK (compile SDK 37).

### Push notifications (optional)

Create a Firebase project with an Android app `com.kha333n.fronus` and copy its values into
`local.properties` (not committed):

```properties
FCM_API_KEY=...
FCM_APP_ID=1:...:android:...
FCM_PROJECT_ID=...
FCM_SENDER_ID=...
```

No `google-services.json` or Google Services plugin is needed. Without these values the app
builds and runs as before and relies on the 15-minute alert check. The backend needs the
matching service account (`FCM_CREDENTIALS`) to send.

## Using it

1. Run the backend and create a login there (`php artisan fronus:user <name>`).
2. Open the app and enter the server address (`https://your-server`), username and password.

The app allows plain HTTP because the logger's own web page on the home network has no
HTTPS. Use HTTPS for the backend.

## License

MIT. The [Geist](https://vercel.com/font) font is under the SIL Open Font License 1.1
([GEIST-OFL.txt](GEIST-OFL.txt)). The house illustrations were generated with Magnific.
