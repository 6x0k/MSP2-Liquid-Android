<p align="center">
  <img src="githubimage.png" alt="MSP2 LIQUID" width="920">
</p>

<h1 align="center">MSP2 LIQUID ANDROID</h1>

<p align="center">
  <strong>Profile tools, pets, homes, quests, bots, signatures, fake shop items, online presence, live chat helpers and event collectors — everything in one Android app for MovieStarPlanet 2.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-APK-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK">
  <img src="https://img.shields.io/badge/Kotlin-Native-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Version-1.11.0-09b37e?style=for-the-badge" alt="Version">
  <img src="https://img.shields.io/badge/Game-MSP2-ff5f8f?style=for-the-badge" alt="MSP2">
</p>

<p align="center">
  <a href="#-features"><b>Features</b></a> •
  <a href="#-installation"><b>Installation</b></a> •
  <a href="#-usage"><b>Usage</b></a> •
  <a href="#-how-it-works"><b>How it works</b></a> •
  <a href="#-building-from-source"><b>Building</b></a> •
  <a href="#disclaimer"><b>Disclaimer</b></a>
</p>

<p align="center"><i>The full 6x0k Space toolset in a standalone Android WebView app — no modified game APK required.</i></p>

---

## ✨ Features

| Area | Highlights |
|---|---|
| 👤 **Profile** | Mood & status (permanent), pull/apply other players' moods, custom avatar & room images, look publishing with your own image, outfit copy, profile lookup, online/offline presence |
| 🐾 **Pets** | Own Pets section, built-in catalog of **253 pets** with images, search by name or template ID, swap your profile-popup pet and recolor it per slot |
| 🛒 **Fake Shop** | Toggle in the profile pane: the game shop shows diamond, VIP and package items for 1 soft — buys & inventory stay local only (not permanent) |
| 🏠 **Homes** | Apply bundled homes, harvest & save your own homes, home list management |
| 🎯 **Quests & Events** | Run daily/weekly/event quests, claim rewards & chests, collect event orbs (**up to 35/day**) with live counter and progress bar |
| 🤖 **Bots & Signatures** | Autographer for single/multiple targets, original greeting icons, event signatures, instant mode, send-to-all, repeat mode, quiz bot & dress-up bot |
| 👥 **Friends & Messages** | Accept/reject requests, delete friends by level/VIP/all, auto-liker, read & clear DMs |
| 💬 **Live Chat & Room** | Live room player list, profile cards, copy IDs, apply moods from player cards, plaza follow, ghost join, position restore |
| 🛡️ **Spam Shield** | DM lockdown/burst mode, automatic spam blocking, AFK auto-reply with incoming DM list |
| 🧩 **Extras** | Emoji library with favorites, offers & VIP packages, automations (scheduler, loops, quest engine), command palette `Ctrl+K`, resizable panel, speed settings, 10 languages, token status |
| 📱 **Android app** | The complete web tool inside a native WebView app: desktop user agent, image uploads, downloads, and a token capture that reconnects the panel automatically after login |

<details>
<summary><b>📋 Full feature list</b> (click to expand)</summary>

<br>

**👤 Profile**
- Set mood and status text (applied permanently on the server)
- Pull and apply another player's mood
- Upload a custom avatar image and a custom room image
- Publish a look with your own image as the snapshot (checks the daily look limit first, 5/day)
- Copy outfits between profiles
- Profile lookup & inspect: profile ID, VIP, level/XP, mood, status, room, last login
- Online/offline status via the presence socket, friends list with search and clickable profiles, green online dots
- Embedded profile and color-code views inside the profile pane (no popup windows)
- Change gender, restore appearance, restore room position

**🐾 Pets**
- Dedicated Pets section for your own profile
- Built-in catalog of 253 pets with images included (no external image hosts)
- Search pets by name or template ID, or enter a template ID manually
- Swap the pet shown in your profile popup and recolor it per color slot

**🛒 Fake Shop**
- Toggle in the profile pane: the game shop shows diamond, VIP and package items for 1 soft (embedded catalog of 16,553 items)
- Purchases and inventory additions stay local — no soft/diamonds charged, looks using fake items are not saved by the server
- Turn OFF to restore the normal shop; fake items then disappear from the game inventory

**🏠 Homes**
- Apply bundled homes, harvest and save your own homes, manage your saved home list

**🎯 Quests & Events**
- Run quests (daily, weekly and event quests) and claim rewards and chests
- Collect event orbs — up to 35 per day — including Xmas plaza pickups and machine shakes, Halloween ghosts and other event pickups
- Live status, counter and progress in the Collect Event card

**🤖 Bots & Signatures**
- Autographer: send signatures to a single target or multiple targets (search by nick or ID)
- Styles: Normal (free), Star (1 diamond), Love (5 diamonds), Rainbow (15 diamonds), Party (25 diamonds), Super Star (50 diamonds)
- Event signatures (Halloween / Christmas) cost 1 diamond and are only active while the server offers them during the event
- Instant mode, send-to-all mode, cooldown- and VIP-aware waiting between sends
- Original greeting icons embedded (no emojis), repeat mode with custom interval (default 2m05s) for standard autographs
- Send to all friends at once for diamond styles (confirmation shows the total diamond cost first)
- Quiz bot (auto-answers questions) and Dress-Up bot

**👥 Friends & Messages**
- Accept or reject friend requests, delete friends by level, by VIP, or all friends
- Auto-liker for received requests, read incoming DMs and clear unread messages

**💬 Live Chat & Room**
- Live room player list with profile cards
- Copy profile IDs and apply a player's mood directly from their card
- Plaza follow (walk to / join a target player), ghost join (enter rooms invisibly), room position restore

**🛡️ Spam Shield**
- DM lockdown / burst mode against message spam
- Automatic spam blocking with instant block
- AFK auto-reply with incoming DM list

**🧩 Extras**
- Emoji library with search, favorites and quick actions
- Offers & VIP packages overview
- Automations: scheduler, loops and quest engine
- Command palette (`Ctrl+K`) to run actions quickly
- Per-task speed settings (very slow to very fast action delays)
- Custom accent color picker (replaces the preset theme circles) and 10 interface languages
- Session/token status indicator (logged in, expiring, expired)
- Custom panel backgrounds (image upload or URL, compressed & stored locally)

</details>

---

## 🚀 Installation

**Requirements:** Android 8.0 (API 26) or newer. A **64-bit** system image/device is strongly recommended — the MSP2 web client is a heavy Unity WebGL app.

1. Download `app-debug.apk` from the latest **Build Android APK** workflow run (GitHub Actions → Artifacts → `6x0k-space-android-debug`), or build it yourself (see [Building from source](#-building-from-source)).
2. Copy the APK to your device/emulator and open it. Allow installation from unknown sources for your file manager/browser when prompted.
   - Emulator/BlueStacks: simply drag & drop the APK onto the emulator window.
3. Open **6x0k Space** and log in to MovieStarPlanet 2 in the web view as usual.
4. Wait until the plaza/game world is fully loaded — the tool panel connects automatically a few seconds after login (see [Usage](#-usage)).

> The debug APK is signed with the Android debug key: installable as-is, but treat it as a personal build. See [Building from source](#-building-from-source) for release signing notes.

---

## 🎮 Usage

| Goal | How |
|---|---|
| 🧩 **Show/hide the tool** | Tap the floating droplet button (bottom right in game) to open the panel, tap the panel's close button to hide it again. |
| 🔑 **Login / connection** | Log in inside the game as usual and wait until the world is fully loaded. The panel connects automatically once the session token was captured — this can take ~10–30 seconds after login. Don't reload during that window. |
| 🐾 **Change your profile pet** | Open the Pets section → pick a pet (or enter a template ID) → set the colors per slot → *Save pet in profile*. |
| 📸 **Publish a look with your image** | Choose an image and publish your latest look with that image as its snapshot. The remaining daily limit is checked before publishing. |
| 🎯 **Collect event orbs** | Open the Collect Event card → *Collect all event orbs*. Claims the currently active event pickups (up to 35/day). |
| ✍️ **Send signatures** | Pick a signature style → search & select target player(s) → start. Event styles enable automatically while their event is running. |
| 🛒 **Try shop items for a look** | Profile pane → Fake Shop ON → open the game shop/wardrobe and buy items for 1 soft. Turn Fake Shop OFF afterwards; fake items are local only. |
| 🔙 **Back button** | Goes back in the web view history; exits the app at the start page. |

---

## ⚙️ How it works

- This app is a native shell around the MSP2 **web client**: a full-screen `WebView` (desktop Chrome user agent — so the game serves its full web client instead of a mobile page) with cookies, DOM storage, file uploads and downloads enabled.
- The tool scripts are bundled as APK assets and injected in the same order as in the browser extension:
  1. At document start (host-gated to `*.moviestarplanet2.com`): Android shim → `bridge.js` → `xbhook.js` → `seed.js` → `stub.js`
  2. Natively on the game's request: `boot.js` (+ an Android-only auth sniffer, see below)
  3. `app.js` only after `boot.js`' play/login gate fired, with a short delay — parsing the ~10 MB tool while Unity grows its wasm heap during login can abort the renderer with `abort("OOM")` on constrained devices.
- `bridge.js` expects the iOS-style `window.webkit.messageHandlers.xbBridge`. A tiny shim defines that object and forwards to the Android `JavascriptInterface` (`XbBridge.kt`), so **all web scripts stay byte-identical** to the extension/iOS builds. The native side mirrors the background handlers of `bg.js`: `xb:boot`, `xb:pack`, `xb:catalog`, `xb:home`, `xb:prefetch`, `xb:input`, `xb:injectMain`, `xb-clipboard-write`, `xbAgSchedule/xbAgClear`. (CDP clicks via `chrome.debugger` don't exist on Android — `xb:input` falls back to synthetic DOM mouse events.)
- **Token capture:** the panel needs the session token as a live `__xbAuth` message. The app captures it from authenticated requests/storage and replays it to the freshly loaded core; a captured token is also kept in the app's private preferences so restored sessions can reconnect on later starts. Token values are never written to logs.
- The same tool also exists as a browser extension and as an iOS dylib — see the [MSP2-Liquid-dylib guide](https://github.com/6x0k/MSP2-Liquid-dylib/blob/main/README.md) for the iOS side.

---

## 🔨 Building from source

### GitHub Actions (recommended)

Push to `main` (changes under `android/**` trigger it) or run **Build Android APK** manually in the Actions tab. The workflow (`.github/workflows/build-android.yml`, Ubuntu runner) installs JDK 17 + Android SDK 35, generates the Gradle wrapper (Gradle 8.9 — intentionally not committed), builds `:app:assembleDebug`, verifies the bundled assets inside the APK, and uploads **`6x0k-space-android-debug`** (`app-debug.apk`).

### Locally

- **Android Studio:** open the `android/` folder (or the repo root if the project lives there), let it sync, run the `app` configuration on a device/emulator (API 26+).
- **Command line** (JDK 17 + Android SDK):

```bash
gradle wrapper --gradle-version 8.9   # once, if gradlew is missing
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

**Refreshing the bundled JS** after changing the extension/iOS layout files (Windows, from the repo root of the monorepo):

```powershell
robocopy "ios-tweak\layout\Library\Application Support\XbTweak" "android\app\src\main\assets\xbtweak" app.js boot.js stub.js seed.js bridge.js xbhook.js d1.json d2.json d3.json xmas-card-bg.jpg
```

**Release signing:** debug APKs use the debug key. For a distributable release, create a keystore, add a `signingConfig` in `app/build.gradle.kts`, and build `:app:assembleRelease`.

---

## 🔧 Troubleshooting

| Symptom | Fix |
|---|---|
| `abort("OOM")` at login | Use a **64-bit** instance/device (Android 11/13, x86_64 or ARM64), update **Android System WebView** via the Play Store, enable hardware graphics, cold-boot the emulator instead of restoring a snapshot, and give it ≥4–8 GB RAM. On BlueStacks, avoid old 32-bit Android 9 instances. |
| Panel stays **OFFLINE** | Wait 30–60 s after the world fully loaded (token capture + replay). Still offline? Check the log (below) for `auth:replay sent` / `auth:captured`. |
| Panel doesn't appear at all | Make sure you logged in inside the app and waited — `app.js` intentionally loads only after the login/play gate. After ~90 s a fallback injects it anyway. |
| Image upload doesn't open | The file chooser needs a stock Android file picker; in emulators, make sure a Documents/file picker app is installed. |

**Reading the app log** (tag `XbBridge`). On a PC with `adb` (e.g. from the scrcpy ZIP or platform-tools):

```powershell
adb connect 127.0.0.1:5555        # BlueStacks default instance; port per instance in BlueStacks settings
adb -s 127.0.0.1:5555 logcat -s XbBridge
```

Key lines: `DOCSTART ok` (injection bundle ran), `STAGE js:app-asset … design=NEW`, `STAGE inject:app scheduled` (login gate fired), `STAGE js app.js ok`, `STAGE auth:captured/replay …` (token flow). Debug A/B without injection: `adb shell am start -n com.six0k.space/.MainActivity --ez noinject true`.

---

## Disclaimer

This project is provided for educational and personal use.

MovieStarPlanet, MSP2 and related trademarks belong to their respective owners. This project is not affiliated with or endorsed by them.

Use browser automation and game-related functionality responsibly and at your own risk. Game rules, APIs and client behavior may change without notice.

<br>

<p align="center"><i>MSP2 LIQUID by 6x0k Space — one tool for everything around your MSP2 account.</i></p>
