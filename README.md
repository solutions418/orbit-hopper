# Orbit Hopper

<img src="docs/icon.png" width="96" align="right" alt="App icon">

A one-tap arcade game for Android. Your little ship circles a planet. Tap and it shoots off in a straight line, the way it was heading, and it has to catch the orbit of a planet further up the screen. Catch it and you're carried round that planet instead. Miss and you drift off into space, and the run is over.

- Planets come in different sizes and spin at different speeds. Some spin the other way, and the little arrows on each ring show which way.
- Score = planets reached. Fly past one planet into the orbit of the next and both count.
- Best score is kept on the phone.
- It gets harder slowly: faster spins, tighter rings and wider gaps, building up over the first 80 planets.
- Tap again straight after a crash to play again.
- The faded ⓘ in the top corner shows the version and this page.

No ads, no tracking, no accounts, and **no permissions at all** (not even internet).

| Title | Flying | Lost in space | About |
|---|---|---|---|
| <img src="docs/title.png" width="200"> | <img src="docs/flying.png" width="200"> | <img src="docs/game_over.png" width="200"> | <img src="docs/about.png" width="200"> |

## Install

Download `orbit-hopper-1.0.0.apk` from the [latest release](https://github.com/solutions418/orbit-hopper/releases/latest) and open it on the phone (allow installing from your browser or file manager when asked). Android 10 or newer.

## Build

```
./gradlew testDebugUnitTest assembleRelease
```

The release APK is signed if `~/.android-keys/orbit-hopper.properties` exists (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); otherwise it is built unsigned.

`GameTest` runs the game without Android and has a bot play 160 planets on several seeds and screen shapes, checking that every planet can be reached. `ScreenshotTest` uses Robolectric to drive the real screen off-device and writes PNGs to `app/build/screenshots/`.

## Licence

GNU General Public License v3.0. See [LICENSE](LICENSE).
