# Veyra Player

A personal Android media app. This repository is the fresh restart of Veyra: **V1 is video only**
(audio and streaming are V2). Package: `com.ironlogic.veyra`.

## What is in version 0.2.0

| Area | Status |
|---|---|
| Player screen: top bar, transport buttons, timeline with scrub preview, quick icons, gear menu | done |
| Gestures: brightness, volume, seek, hold for 2x, double-tap skip, lock | done |
| Speed, aspect (Fit / Fill / Stretch / Original), audio and subtitle tracks, subtitle look | done |
| Queue, related drawer, repeat, A-B loop, sleep timer, volume boost, screenshot, picture-in-picture | done |
| Theme colour bars, mood presets, background, glass density, button corners | done |
| Animation style, touch effect, page transition, opening animation, haptics | done |
| Library: List / Cards / By date, pinned folders, swipe actions, details | done |
| Settings: two columns on tablet, pages on phone; swipe back | done |
| Phone portrait design | placeholder until the phone design is shared |

## Not built yet

1. Real video thumbnails (cards show a gradient placeholder).
2. Seek-preview thumbnails, subtitle delay, pinch to zoom.
3. Background playback and notification controls.
4. Folder picker (the library uses MediaStore only).
5. V2: music, streaming, casting.

## Layout of the code

```
app/src/main/java/com/ironlogic/veyra/
  MainActivity.kt          entry point, handles "Open with Veyra"
  VeyraViewModel.kt        all screen state; owns the player
  data/                    models, MediaStore loader, small SharedPreferences stores
  player/                  VeyraPlayer (ExoPlayer wrapper), AspectMode
  util/                    FolderPath, ResumeLogic, Format, DateGroup, SystemControls  (pure Kotlin, unit-tested)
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
- This code was written without an Android SDK. Syntax and the plain-logic unit tests were checked,
  but the Android build itself has never run. If it fails, send the first error from the log.
