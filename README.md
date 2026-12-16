# Tombstone

A dead man's switch for Android. Set a countdown; if you don't check in before it runs out, Tombstone sends your last message to the people you chose, by SMS and email, with your last known GPS location.

## Install

Download **`Tombstone-1.1.0.apk`** from [Releases](../../releases) and open it on your phone (allow installing from this source when Android asks). Android 10 or newer.

## How it works

- **Arm it**: enter the countdown (days, hours, minutes) on the Matrix-style start screen. The deadline is a fixed time, armed as an exact alarm, so it fires even in Doze.
- **Check in**: one hour before the deadline a warning notification appears with an **I'm alive** button that resets the timer.
- **If you don't**: Tombstone takes a last GPS fix and sends your message to your contacts by **SMS** and by **email from your Gmail** (SMTP with a Gmail app password), optionally with a OneDrive link and the location. It keeps retrying for up to a day if there's no signal or internet, even while the phone is locked.
- **Survives restarts**: settings live in device-protected storage, so the switch re-arms after a reboot before the phone is unlocked. The Gmail app password is encrypted with a key held in the Android Keystore.
- **Battery-friendly checks**: once a day while more than 24 h are left, hourly in the last day, every 15 minutes in the last 3 hours.
- **Test it**: send a test to yourself; a settings page shows which permissions are still missing (SMS, location, exact alarms, battery optimisation).

## Build from source

Open the folder in Android Studio, or:

```
gradlew assembleRelease     # → app\build\outputs\apk\release\app-release.apk
```

The release build is signed with the debug key (it's a personal sideloaded app).

## License

MIT, © 2026 Tomoroga Cezar-Severus. See [LICENSE](LICENSE).
