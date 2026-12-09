# Shuffle4Android

Android app for copying MP3, M4A, and WAV files from a phone to an iPod shuffle
(4th generation) over USB OTG. It uses Android's Storage Access Framework, so
the user selects both folders and grants persistent access; the app does not
access USB storage through `java.io.File`.

## Build

Install JDK 17 and Android SDK Platform 36, then run:

```sh
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Use

1. Connect the iPod in USB mass-storage mode using a compatible OTG adapter.
2. Select a phone folder containing music, then select the iPod's top-level
   storage folder in Android's folder picker.
3. Tap **Auf iPod synchronisieren** and keep the iPod connected until completion.

The sync replaces supported audio files under `iPod_Control/Music`, writes
ASCII-named tracks and regenerates `iPod_Control/iTunes/iTunesSD`. Audio files
are copied as-is, not transcoded; compatibility still depends on the codecs
supported by the iPod. Keep a separate backup of music on the iPod before
synchronizing.
