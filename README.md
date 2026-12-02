# SyncBoost

A small Android game booster. Open it, swipe to your game, tap **Boost & Play**. It clears background apps, checks your connection and heat, silences notifications, and opens the game.

## How it works

1. **Intro**: a 3 second landscape intro on a plain dark screen: your app icon pops in with a glow ring, then the SyncBoost name animates in with a light sweep and a loading line.
2. **Home screen**: a compact landscape cockpit over a slowly flying blue 3D tunnel with light beams in the corners.
   - **Left**: four live ring gauges (RAM, temperature, battery, ping), a RAM wave, and a "Device optimized" status.
   - **Middle**: your games in a swipe row. The selected one is larger, glows and gets a check badge. Arrows and page dots work too. Under it is the big **Boost & Play** button, with **Advanced** and **Ping** next to it.
   - **Right**: **Boost Mode**: Smart, Performance or Battery Saver.
   - **Bottom**: tools: Clear RAM, Cool Down, Network, Anti-Lag, Storage.
3. **Games are found automatically.** Nothing to add by hand. An app counts as a game when Android marks it as one, or when it is on the built-in list of popular games (PUBG Mobile and its regional versions, Call of Duty: Mobile, Minecraft, Free Fire, Mobile Legends, Genshin Impact, Roblox and more). Install a new game and it shows up next time you open the app.
4. **Boost & Play**: the button fills up as it works. It stops background apps (never the game you picked, so the RAM ring drops), tests your ping, mutes notifications (if allowed), then opens the game. The tunnel speeds up and sends out a shockwave while it boosts.

### Boost modes

| Mode | What it does |
| --- | --- |
| Smart | Stops background apps once, then opens the game. Mutes notifications except priority ones. |
| Performance | Stops background apps twice (catches apps that restart) and mutes everything except alarms. |
| Battery Saver | One gentle clear, and leaves your notifications alone. |

**Advanced** lets you turn off muting, the network check, or opening the game after the boost.

## What it can't do

SyncBoost can't make a weak phone faster, and it won't promise extra FPS. It frees memory and removes distractions, nothing more.

- Android only lets an app ask the system to stop *other* apps' background processes. Some apps restart on their own, and if Android had already freed the memory, the number may not change.
- Ping is measured against public servers (Google and Cloudflare). It shows your general connection quality, not the latency to the game's own servers.
- Cool Down can't cool the hardware. It stops background apps to cut load and shows tips that really help.
- Do Not Disturb (the Anti-Lag tool) needs a permission that you grant by hand in Settings. The app opens the right screen for you.
- A game that sets no category and isn't on the built-in list won't be detected.

## Get the APK from GitHub

Every push to `main` builds the app automatically. Open the **Actions** tab, click the latest **Build APK** run, and download **SyncBoost-debug-apk** from the Artifacts section. Unzip it and install the APK on your phone. You can also start a build by hand with **Run workflow**.

## Build it yourself

1. Install [Android Studio](https://developer.android.com/studio).
2. Clone this repo and choose **Open** in Android Studio.
3. Wait for Gradle sync to finish.
4. Plug in your phone with USB debugging on, then press **Run**.

## App icon

The app name under the icon is set in `app/src/main/res/values/strings.xml` (`app_name`). The icon is the PNG at:

```
app/src/main/res/mipmap-xxxhdpi/ic_launcher.png
```

Replace it with your own square PNG, keeping the exact same name.

## Intro font

The intro logo uses a condensed system font. To use your own font, add a file named `brand_font.ttf` (or `.otf`) to `app/src/main/res/font/`. It is picked up automatically.

## Tweaking

| What | Where |
| --- | --- |
| Intro length | `DURATION_MS` in `SplashActivity.kt` |
| Tunnel speed, blur, colours, corner beams | constants at the bottom of `BoostBackgroundView.kt` |
| Brightness of the tunnel behind the screen | `intensity` in `BoostBackgroundView.kt` |
| Popular games list | `knownGames` in `GameDetector.kt` |

## Project layout

```
app/src/main/java/com/syncboost/app/
  SplashActivity.kt        the 3 second intro
  WordmarkView.kt          animated SyncBoost logo
  MainActivity.kt          home screen: swipe row, Boost & Play
  GameDetector.kt          finds installed games automatically
  GameAdapter.kt           the cards in the swipe row
  RingGauge.kt             animated round gauge (RAM, temperature, battery, ping)
  SparkView.kt             the live RAM wave
  PageDots.kt              dots under the game row
  BoostButton.kt           the Boost & Play button that fills as it works
  BoostMode.kt             Smart / Performance / Battery Saver
  ToolReports.kt           text and readings for the bottom tools
  Palette.kt               colours used by the drawn views
  BoostBackgroundView.kt   3D tunnel background
  Fullscreen.kt            fullscreen, no black edges around the camera cut-out
  BoostEngine.kt           stops background apps, measures freed RAM
  GameLauncher.kt          opens the selected game
  PingChecker.kt           connection latency test
  DeviceStatus.kt          RAM, battery, temperature, throttling
  DndController.kt         Do Not Disturb on/off
```

## Permissions

| Permission | Why |
| --- | --- |
| `KILL_BACKGROUND_PROCESSES` | Ask Android to stop background apps |
| `INTERNET` | Ping test |
| `ACCESS_NETWORK_STATE` | Show whether you are on Wi-Fi or mobile data |

That is all. The app has no ads, no analytics, no accounts, and sends no personal data anywhere. The only network traffic is the ping test to Google (8.8.8.8) and Cloudflare (1.1.1.1). It can see which apps have a launcher icon, only to find your games and to know which apps to stop.

## Google Play Protect warning

When you install the APK, Play Protect may say "App blocked to protect your device" or "unknown developer". That is normal for any app that isn't from the Play Store: the APK is built by GitHub and signed with a debug key, and Play Protect hasn't seen that key before. Tap **Install anyway** (the small text in the box). You can read every line of the code in this repo, and the APK is built straight from it by the **Build APK** workflow.
