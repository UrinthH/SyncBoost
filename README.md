# SyncBoost

A small Android game booster for **PUBG Mobile**. One tap clears background apps, checks your connection and heat, silences notifications, and opens the game.

## What it does

- **Boost & launch PUBG**: stops background apps, tests your ping, turns on Do Not Disturb (if allowed), then opens PUBG Mobile.
- **Boost only**: the same cleanup without launching the game.
- **Status card**: free RAM, battery temperature, battery level, and ping.
- **Heat warning**: tells you when Android is already throttling your phone.
- **Do Not Disturb**: toggle it on or off from the app.

Supported builds: PUBG Mobile Global, Korea, Vietnam, Taiwan, Battlegrounds Mobile India, and PUBG Mobile Lite. The first one installed on your phone is used.

## What it can't do

SyncBoost can't make a weak phone faster, and it won't promise extra FPS. It frees memory and removes distractions, nothing more.

- Android only lets an app ask the system to stop *other* apps' background processes. Some apps restart on their own, and if Android had already freed the memory, the number may not change.
- Ping is measured against public servers (Google and Cloudflare). It shows your general connection quality, not the latency to PUBG's own servers.
- Do Not Disturb needs a permission that you grant by hand in Settings. The app opens the right screen for you.

## Build it

1. Install [Android Studio](https://developer.android.com/studio).
2. Clone this repo and choose **Open** in Android Studio.
3. Wait for Gradle sync to finish. If Android Studio offers to upgrade the Android Gradle Plugin, accept it.
4. Plug in your phone with USB debugging on, then press **Run**.

To get an APK to install by hand, choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

## Get the APK from GitHub

Every push to `main` builds the app automatically. Open the **Actions** tab, click the latest **Build APK** run, and download **SyncBoost-debug-apk** from the Artifacts section. Unzip it and install the APK on your phone. You can also start a build by hand with **Run workflow**.

## App icon

The app name shown under the icon is set in `app/src/main/res/values/strings.xml` (`app_name`).

To use your own icon, replace this file with your PNG, keeping the exact same name:

```
app/src/main/res/mipmap-xxxhdpi/ic_launcher.png
```

Use a square PNG, 192 x 192 px, named `ic_launcher.png` (lowercase, no spaces). For the best look on every phone, you can instead right-click `res` in Android Studio and choose **New > Image Asset**, which makes all the sizes for you.

## Project layout

```
app/src/main/java/com/syncboost/app/
  MainActivity.kt    screen and button logic
  BoostEngine.kt     stops background apps, measures freed RAM
  GameLauncher.kt    finds and opens PUBG Mobile
  PingChecker.kt     connection latency test
  DeviceStatus.kt    RAM, battery, temperature, throttling
  DndController.kt   Do Not Disturb on/off
```

## Permissions

| Permission | Why |
| --- | --- |
| `KILL_BACKGROUND_PROCESSES` | Ask Android to stop background apps |
| `QUERY_ALL_PACKAGES` | List installed apps and find PUBG Mobile |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Ping test |

`QUERY_ALL_PACKAGES` is restricted on Google Play, so this version is meant for installing directly, not for a Play Store release.

## Ideas for later

- Call of Duty Mobile and other games
- A floating overlay with live FPS and temperature
- A list of apps the cleaner should never touch
- Minecraft Java booster for PC
