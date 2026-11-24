# Windsor

An unofficial Android app for the MG Windsor EV. It talks to MG India's iSMART
servers directly from the phone. There is no server of our own.

The MG protocol code in `app/src/main/java/com/anandu/windsor/mg/` is a Kotlin
port of [mg-ismart-india-client](https://github.com/john-lazarus/mg-ismart-india-client)
v0.3.0 (MIT licence, © 2026 John Lazarus).

## What it does

- **Car**: battery %, range, charging power and time to full, lock and door/window
  state, tyre pressures, 12V battery, temperatures, location. Remote lock, unlock,
  AC, find my car, plus tailgate and windows if the car supports them.
- **Trips**: daily km (calendar and 14-day chart), km per kWh, cost per km, and
  savings versus a petrol car.
- **Charging**: every charging session the app sees, with energy added and cost.
- **Health**: usable battery capacity over time, battery lost while parked, 12V and
  tyre history.
- **Alerts**: charging stopped or target reached, low battery, car left unlocked or
  open, low tyre, weak 12V battery.

The car keeps no trip log the app can read, so all history is built from the
readings this app records, every 15/30/60 minutes and every 10 minutes while
charging. History starts on the day the app is installed.

## Layout

| Folder | What lives there |
| --- | --- |
| `mg/` | UPER codec, TAP framing, signing/encryption, HTTP client |
| `store/` | Room database (readings, charge sessions), encrypted settings |
| `domain/` | Daily stats, cost, battery health, alert rules (pure, unit-tested) |
| `work/` | Repository (one mutex around every MG call), background poll, notifications |
| `ui/` | Compose screens |

## Build

```
set JAVA_HOME=D:\android-tools\jdk\jdk-17.0.20.1+1
set ANDROID_HOME=D:\android-tools\sdk
gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```
