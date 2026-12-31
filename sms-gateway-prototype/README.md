# Joghonnno Food SMS Gateway — Compatibility Test

This is an isolated Android compatibility test project. It is not connected to the live Joghonnno Food website, Cloudflare Worker, or customer database.

## Purpose
- Confirm that the device has telephony hardware.
- Check whether Android grants `SEND_SMS`.
- Manually send one test SMS using the device's default SMS subscription.

## Requirements
- Android 12 (API 31) or newer.
- A working SIM and SMS balance.
- Android Studio / JDK 17.
- The APK installer/device policy must allowlist the hard-restricted `SEND_SMS` permission. A runtime permission prompt alone cannot guarantee this.

## Build
Open this folder in Android Studio and build the debug APK, or run:

```bash
gradle :app:assembleDebug
```

Output:
`app/build/outputs/apk/debug/app-debug.apk`

## Important
The app intentionally does not run a background service, poll Cloudflare, store API credentials, import contacts, or send bulk messages. Those features will be added only after the device permission and SIM test succeeds.

## CI build
A GitHub Actions workflow at `.github/workflows/sms-gateway-android-build.yml` builds the debug APK on pushes to the `sms-gateway-prototype` branch and stores it as a 14-day artifact.
