<div align="center">

<img src="docs/logo.png" alt="Orbit Browser Mobile logo" width="120">

# Orbit Browser Mobile

**A clean, fast and private web browser for your phone.**
The mobile companion to [Orbit Browser](https://github.com/tofikdeveloper/OrbitBrowser) for Windows.

[![Download APK](https://img.shields.io/badge/Download-APK-6a4be8?style=for-the-badge&logo=android&logoColor=white)](https://github.com/tofikdeveloper/OrbitBrowserMobile/releases)
&nbsp;
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)
&nbsp;
![Status: beta](https://img.shields.io/badge/status-beta-f0a04b?style=for-the-badge)

</div>

> [!WARNING]
> **Orbit Browser Mobile is in beta.** It is available for **Android only** for now, and it may still be unstable: expect bugs, rough edges and changes between versions. If something breaks, please [open an issue](https://github.com/tofikdeveloper/OrbitBrowserMobile/issues).

<div align="center">

<img src="docs/screenshots/home.png" alt="New tab page with a wallpaper in dark mode" width="250">&nbsp;&nbsp;
<img src="docs/screenshots/browse.png" alt="Browsing a page with the address bar at the bottom" width="250">&nbsp;&nbsp;
<img src="docs/screenshots/tabs.png" alt="Tab grid with a tab group" width="250">

<img src="docs/screenshots/reader.png" alt="Reader mode" width="250">&nbsp;&nbsp;
<img src="docs/screenshots/menu.png" alt="Browser menu" width="250">&nbsp;&nbsp;
<img src="docs/screenshots/appearance.png" alt="Appearance settings" width="250">

</div>

## Why Orbit

Orbit stays out of your way. There are no ads, no telemetry and no account. Everything you do stays on your phone. The address bar, the tab button and the menu sit at the bottom of the screen, where your thumb can reach them.

## Features

**Browsing**
- 🛡️ **Built-in ad and tracker blocking** using EasyList and EasyPrivacy, with a counter for each page
- 👆 **Gestures**: swipe the address bar to switch tabs, swipe from the screen edge to go back or forward, pull down to reload
- 🗂️ **Tabs and tab groups**: a thumbnail grid you can drag and drop, plus named, colour-coded groups
- 🕶️ **Incognito tabs**: a separate profile that is wiped when you close it. It locks when you leave Orbit and is hidden from screenshots and the recent apps screen
- 📖 **Reader mode**: a clean, adjustable view of articles
- 📥 **Read later**: save pages and read them offline

**Everyday tools**
- 🔑 **Password manager**: encrypted on your device and unlocked with your fingerprint, face or PIN
- ⬇️ **Downloads manager** with pause, resume and a Wi-Fi-only option
- 📷 **QR code scanner** that works with the camera or a picture
- 🎵 **Background play**: music and videos keep playing with a media notification, and videos continue in picture-in-picture
- 🔐 **Site permissions**: Orbit-style prompts for camera, microphone and location, plus a list of what each site is allowed to use

**Make it yours**
- 🎨 Light, dark or system theme, six accent colours and new-tab wallpapers
- ↕️ Address bar at the bottom or the top, and adjustable text size
- 🔎 Google, DuckDuckGo, Bing or Brave Search
- 🌍 English and Polish

**Works with Orbit on your computer**
- 💻 **Sync with Orbit Browser for Windows**: open `orbit://phone` on your computer and scan the QR code. Bookmarks and open tabs then move between devices directly over your Wi-Fi, end-to-end encrypted, with no server in between. Requires Orbit Browser 0.25.0 or newer.
- 🔄 **In-app updates**: Orbit checks this repository for new releases and verifies each download before installing it

## Install

1. Download `Orbit-Browser-Mobile-<version>.apk` from [Releases](https://github.com/tofikdeveloper/OrbitBrowserMobile/releases).
2. Open it on your phone. If Android asks, allow your browser or file manager to install unknown apps.
3. Optional: in Orbit, go to **Settings → Set as default browser**.

Requires **Android 10** or newer. Orbit uses the Android System WebView (Chromium) engine, so keep it up to date from Google Play.

## Building from source

You need JDK 17 or newer and the Android SDK (platform 35). Set `sdk.dir` in `local.properties`, then run:

```
gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`. Beta builds are signed with a preview key. Builds signed with a different key can't update an installed copy, so uninstall it first.

## License

MIT. The filter lists in `app/src/main/assets/filters` keep their own licence (CC BY-SA 3.0, included in that folder).
