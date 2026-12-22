# Android support launcher

This Android app is a small launcher for the existing view-only support page. It asks for an HTTPS server address, then opens the share or join page in the user's browser. The browser handles WebRTC and Android's system screen-sharing prompt. Screen sharing is never started silently, and the Android app does not request screen-capture, accessibility, or file permissions.

The support web app and its signaling endpoint must be deployed on the HTTPS server first. The browser must be able to reach that server's `/api/support/ws` endpoint over secure WebSockets.

## Build a debug APK

Install JDK 17, Android SDK Platform 35, Android Build Tools, and Gradle 8.9 or newer, then run:

```sh
cd android
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
