# Skynet Broadband Network

Android app for managing support tickets, internet packages, customer billing, team members, and business contact links.

## Build

Add the Firebase Android configuration file at `app/google-services.json`, then build the debug APK:

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The app does not read WhatsApp notifications or send automatic replies. WhatsApp sharing and click-to-chat links are user-initiated.
