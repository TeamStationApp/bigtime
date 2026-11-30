# Big Time

A full-screen Android clock for measuring video latency and A/V sync. It draws the
time as `HH:MM:SS.mmm` in large white digits on black and repaints every display
frame, so a camera filming the screen records the true time in every frame.

Big Time is part of [TeamStation](https://teamstation.app), where it is the
reference clock for testing live sports streams.

## Features

- **Millisecond clock.** Monospaced digits scaled to fill the width. The time is
  the device's local wall-clock time.
- **Clapperboard.** Plays a clap every 5–10 seconds, and the whole screen
  flashes grey at the same instant. Each clap is placed at the audio sample the
  output hardware reports will reach the speaker at the planned time, so a
  recording can measure its own A/V offset as the gap between the flash frame
  and the clap's onset. Claps start on at every launch; tap 🎬 in the
  bottom-right corner to stop them.
- **Volume slider.** While the claps are on, a vertical drag starting in the
  middle 75% of the screen sets the clap volume. It starts at 50% on every launch.
- **No network.** The app asks for no permissions and never goes online.

## Build

The build uses the Android SDK command-line tools directly, without Gradle, and
needs no third-party libraries.

Requirements: a JDK (8 or later), and Android SDK build-tools and platform
(36 by default).

```sh
./build.sh
adb install -r build/app-debug.apk
```

`build.sh` reads these environment variables:

| Variable | Default |
| --- | --- |
| `ANDROID_HOME` | `/opt/homebrew/share/android-commandlinetools` |
| `BUILD_TOOLS_VERSION` | `36.0.0` |
| `PLATFORM_API` | `36` |
| `DEBUG_KEYSTORE` | `~/.android/debug.keystore`, created if missing |

## Driving it over adb

```sh
adb shell am start -n app.teamstation.bigtime/.MainActivity --ez claps false
```

`--ez claps false` starts the clock with the clapperboard off.

Claps and flashes are logged to logcat under the tag `BigTimeClap`, and to
`claps.csv` in the app's external files directory
(`/sdcard/Android/data/app.teamstation.bigtime/files/claps.csv`):

```csv
event,index,epoch_ms,local_time
clap,1,1764370000123,14:46:40.123
flash,1,1764370000125,14:46:40.125
```

`clap` is when the sound reaches the speaker, and `flash` is when the first grey
frame is estimated to reach the screen.

## License

MIT. See [LICENSE](LICENSE).
