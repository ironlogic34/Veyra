# Veyra Player

A personal Android media app: video, music, and streaming between your own devices.
Package: `com.ironlogic.veyra`.

## New in 0.7.0

| Area | What it does |
|---|---|
| Pin labels | Important, Doubt, Formula, Revision and your own, each with a colour |
| Quick pin | A small floating box: pick a label, type a line, save; "Draw on frame" opens the full editor |
| Study sync | Lectures, pins (with drawings) and labels are kept the same on paired devices |
| Chapters | Each lecture has a subject and chapter; pins are listed and filtered by them |
| PDF export | The listed pins as A4 notes, with pictures and drawings |
| Dashboard | Revision due, study time and streak, open doubts, weak chapters |
| Tablet | Study and Stream have a big left area and a side panel |

Sync: pair once in the Stream tab and keep hosting on at the device you paired with. That device
does not need to pair back. To play a lecture, hosting must be on at the device that has the file.
Adding a video to Study makes that one file visible to paired devices unless it is marked private.
Comments of a streamed video stay on the device that has the file.

## New in 0.6.0

| Area | What it does |
|---|---|
| Study tab | Lectures grouped by subject, with their own page: player, pins and comments |
| Memory pins | Bookmark a moment in any video, name it, add a note and draw on the frame |
| Revision (flashcards) | Lecture pins come back after 1, 3, 7, 14 and 30 days |
| Tags and delete | Assign tags from the player or a video's menu; delete the real file |
| Stream | Browse the other device by folder, with videos and audio apart; the cast bar folds into a bubble |
| Player | Rotate button, "Follow phone" orientation, pin marks on the timeline |
| Watch graph | A second line for listening time |

## New in 0.4.0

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
- The GitHub Actions workflow is what compiles this against Android and runs the unit tests.
- Updates install over the old app only when every build is signed with the same key. Add the key
  once as a GitHub secret named `VEYRA_KEYSTORE_B64` (Settings, Secrets and variables, Actions).
  The key file is never committed. Without the secret each build gets a new throwaway key, and
  installing it means uninstalling first, which removes comments, tags, pins and settings.
