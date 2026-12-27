# Veyra Player

A personal Android media app: video, music, and streaming between your own devices.
Package: `com.ironlogic.veyra`.

## New in 0.4.0 (not yet built against Android)

| Area | What it does |
|---|---|
| File details | Pencil edits name, date, shareable/private, tags and description; tap the title to open them |
| Tablet panels | Folders and files fold into thin handles; folders open level by level with an animation; sides can be swapped |
| Continue watching | Collapsible, with a divider line under it |
| Slime strips | Items squash into a drop at the edges and stretch back out |
| Liquid background and glass | Slow colour flow with a few palettes; glass edges bend it (Android 13+) |
| Live search | Names, folders, tags and descriptions; bubble or bottom sheet |
| Profile | Picture, name, username, device ID; the card folds into an island in portrait |
| Custom options | Pick which buttons sit under the tablet player |
| Audio | Sound only (also automatically with the screen off); save a video's audio to Music/Veyra |

Limits: renaming the real file needs Android 11+ and works for media library videos (otherwise the
new name is kept inside Veyra); an edited date is stored in Veyra only; audio can be saved from
AAC, MP3, Opus (Android 10+), Vorbis and AMR; streaming is unencrypted, so use trusted Wi-Fi only.

## Earlier versions

- 0.2.0: player, gestures, themes, library, tablet and phone layouts.
- 0.3.0: thumbnails, music tab, background playback, streaming.

## Layout of the code

```
app/src/main/java/com/ironlogic/veyra/
  MainActivity.kt          entry point, handles "Open with Veyra"
  VeyraViewModel.kt        all screen state; owns the player
  data/                    models, MediaStore loader, small SharedPreferences stores
  player/                  video and music players, background service
  stream/                  sharing between your devices over Wi-Fi
  util/                    FolderPath, Search, ResumeLogic, Format, DateGroup, ...  (mostly pure Kotlin, unit-tested)
  ui/theme/                colours and theme
  ui/components/           GlassSurface, NeuButton, touch ripple, SeekBar, chart, splash, icons
  ui/nav/                  FloatingDock (phone), SideRail (tablet), swipe-back host
  ui/screens/              TabletScreen, PhoneScreen, PlayerBox, PlayerPanels, Settings, library parts
```

## Building

### GitHub Actions
Push to GitHub. The workflow in `.github/workflows/build.yml` runs the unit tests, builds a debug
APK and uploads it as the `veyra-debug-apk` artifact.

### Termux
You do not need a Gradle wrapper; use the Gradle 9.2.0 you already installed:

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
```

Your Termux-only AAPT2 override must **not** go in this repo's `gradle.properties` (it would break
CI). Put it in `~/.gradle/gradle.properties` on the phone:

```
android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2
```

If you want a wrapper later, run `gradle wrapper --gradle-version 9.2.0` once and commit the result.

## Version notes

- `compileSdk`/`targetSdk` are 36, so the Android SDK needs `platforms;android-36`
  (in Termux: `sdkmanager "platforms;android-36"`).
- Library versions are at the top of `app/build.gradle.kts`. They are deliberately not the newest:
  Compose 1.12 and later need compileSdk 37 and a newer Android Gradle plugin.
- This code was written without an Android SDK. Syntax and the plain-logic unit tests are checked,
  but version 0.4.0 has not been built against Android yet. If it fails, send the errors from the log.
