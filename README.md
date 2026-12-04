# SyncBoost

A small Android game booster. Open it, swipe to your game, tap **Boost & Play**. It clears background apps, checks your connection and heat, silences notifications, and opens the game.

## How it works

1. **Intro**: a 3 second landscape intro on a plain dark screen, then the home screen over a slowly flying 3D tunnel.
2. **Home screen** (compact): a bar across the top with live rings (RAM, heat, battery, storage) and readings (free RAM, ping, network, **Lag Watch**), your auto-detected games on a stage in the middle (swipe or tap; the selected card is big and the others turn away), and on the selected card: the game name, the boost mode, small tools (Clear RAM, Network, Audio, Anti-Lag, Storage, Game files) and the **Start** button. The ⋮ button on the card picks the boost mode.
3. **Boost & Play**:
   1. Clears background apps and checks your ping.
   2. If the force-stop helper is on, force-stops your running user apps (never system apps, SyncBoost, your launcher, your keyboard or the game).
   3. Starts the game guard (below), mutes notifications if allowed, then opens the game.

### Force-stop helper (optional, separate app)

Android doesn't let a normal app force-stop other apps, and Google Play Protect blocks any app that declares the accessibility service needed to do it ("App blocked to protect your device"). So that part is a second, optional APK, **SyncBoost Helper** (`helper-debug.apk`, in the same download). SyncBoost itself has no accessibility service and installs normally.

The helper does what you would do by hand: it opens each running app's App info page in Settings and taps the system's Force stop button. It only runs when SyncBoost sends it a request (only SyncBoost can, through a signature permission), it only touches Settings screens, it refuses system apps, and a full-screen notice with a Skip button shows while it works.

To use it: install `helper-debug.apk` (if Play Protect blocks it, turn off "Scan apps with Play Protect" in the Play Store while you install, then turn it back on), open SyncBoost Helper once, turn it on in Accessibility (on Android 13+ you may first need its App info > three dots > *Allow restricted settings*). Giving SyncBoost **Usage access** limits the force-stop to apps used in the last 6 hours, which makes it much faster. If you reinstall SyncBoost, reinstall the helper from the same download.

### Game guard (keeps SyncBoost alive while you play)

Boost & Play starts a foreground service with a notification. Android doesn't close it when you leave the app. **Lag Watch** (also live on the home screen) reads free memory, heat (including Android's own thermal forecast) and ping every few seconds. In Performance mode it reacts earlier and clears again sooner. While the guard runs, SyncBoost also pauses automatic background sync (Options > *Pause background sync*) and turns it back on when the guard stops. If memory runs low it clears background apps again. It can't read the game's FPS (Android doesn't allow that) and it can't cool the hardware, so heat and network problems are shown in the notification, not fixed. For phones that still kill it, allow **Keep running in background** in Setup. It stops itself after 3 hours, or with the Stop button.

### Game files (PUBG Mobile / PUBG Flash)

The **Game files** tool opens the selected game's settings files (UserCustom.ini, Active.sav and other .ini/.sav files under `Saved`). You connect the game's folder once with the system folder picker (Android > data > the game's package). You can edit text files, do same-length find & replace in binary files (text or hex), back up everything, and restore. Every write is backed up first. This works on Android 10 to 12; Android 13 and newer block apps from opening other apps' data folders. SyncBoost does not ship any "120 FPS" values: whether a value works depends on the game and your phone, and the game may reset it. Editing game files can get an account restricted. It does not touch .pak files.


### Game panel, sound and voice

- **Game panel**: a small round button that floats over the game (it needs "Display over other apps", asked in Setup). Its ring is green, amber or red with Lag Watch. Tap it for RAM, heat and ping and four actions: Clear RAM, Volume, Mute, Hide. Drag it anywhere.
- **Volume+**: loudness gain and a sound shape (footsteps and shots, heavy bass, clear voices) using Android's own audio effects on the whole output. It turns on with the game and off when the guard stops. Some phones and games ignore effects on the whole output; the app says so when that happens.
- **Voice**: records 4 seconds and plays it back as Deep, High, Robot or Echo. It can't change your voice inside PUBG voice chat (Android doesn't allow it). The microphone permission is asked only when you press Record.

### Why a game could close

Boosting used to clear all apps again every 12 to 20 seconds while you played. On a phone with little memory that made apps restart again and again, and Android could close the game. Now nothing is cleared for the first minute, at most three clears happen after that, two minutes or more apart, and only when memory is really low. Heat never triggers a clear. Apps from the game's own publisher, Google Play services and Discord are never stopped.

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

`helper/` is the separate Helper app (accessibility service, request receiver). `app/` is SyncBoost.

```
app/src/main/java/com/syncboost/app/
  SplashActivity.kt        the 3 second intro
  WordmarkView.kt          animated SyncBoost logo
  MainActivity.kt          home screen: swipe row, Boost & Play
  GameDetector.kt          finds installed games automatically
  GameAdapter.kt           the cards in the swipe row
  RingStat.kt              small ring gauge in the top bar
  TrayDrawable.kt          the dark top bar shape
  SlantFrame.kt            the leaning card / panel shape with an orange outline
  StageView.kt             the glow and round platform under the selected card
  Shapes.kt                helper for the leaning, rounded outlines
  LagWatch.kt              reads RAM, heat (thermal headroom) and ping to spot stutter causes
  SyncPause.kt             pauses background sync while you play, then restores it
  PageDots.kt              dots under the game row
  BoostButton.kt           the Start button that fills as it works
  BoostMode.kt             Smart / Performance / Battery Saver
  BoostFlow.kt             which apps to stop, opening the game
  HelperLink.kt            talks to the optional Helper app
  GameGuardService.kt      background guard while you play
  SetupStatus.kt           which permissions are on
  ConfigActivity.kt        game files editor
  GameFiles.kt             reading, writing and backing up game files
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
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` | The game guard and its notification |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Ask Android not to close the guard |
| `PACKAGE_USAGE_STATS` (you grant it in Settings) | Know which apps ran recently, so the force-stop helper is faster |
| Accessibility service, in the separate Helper app only (you turn it on in Settings) | The force-stop helper |
| `ACCESS_NETWORK_STATE` | Show whether you are on Wi-Fi or mobile data |

That is all. The app has no ads, no analytics, no accounts, and sends no personal data anywhere. The only network traffic is the ping test to Google (8.8.8.8) and Cloudflare (1.1.1.1). It can see which apps have a launcher icon, only to find your games and to know which apps to stop.

## Google Play Protect warning

When you install the APK, Play Protect may say "App blocked to protect your device" or "unknown developer". That is normal for any app that isn't from the Play Store: the APK is built by GitHub and signed with a debug key, and Play Protect hasn't seen that key before. Tap **Install anyway** (the small text in the box). You can read every line of the code in this repo, and the APK is built straight from it by the **Build APK** workflow.
