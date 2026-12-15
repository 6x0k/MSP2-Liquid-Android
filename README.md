# 6x0k Space — Android app (standalone WebView client)

The same MSP2 tool as the browser extension and the iOS tweak, packaged as a
small native Android app. It loads the MSP2 web client
(`https://www.moviestarplanet2.com/`, desktop user agent) in an
`android.webkit.WebView` and injects the tool into it — no modified official
APK required, the official app stays untouched.

## How it works

| Piece | Android |
|---|---|
| Web client | `WebView` (desktop Chrome UA, DOM storage + cookies on, file chooser for uploads, downloads via `DownloadManager`) |
| Document-start scripts | `androidx.webkit` `WebViewCompat.addDocumentStartJavaScript`, host-gated to `*.moviestarplanet2.com`: Android shim → `bridge.js` → `xbhook.js` → `seed.js` → `stub.js` (+ JS error trap → logcat) |
| Heavy tool | On the `xbhook` inject request the native side seeds the default panel background, then injects `boot.js` → `app.js` (deduped per document, like iOS) |
| Native bridge | `XbBridge.kt` (`@JavascriptInterface`) mirrors the handlers of `bg.js`: `xb:boot`, `xb:pack`, `xb:catalog`, `xb:home`, `xb:prefetch`, `xb:input`, `xb:injectMain`, `xb-clipboard-write`, `xbAgSchedule/xbAgClear`. Replies go through `window.__xbBridgeResolve`, pushed alarm events through `window.__xbBridgeDispatch` |
| Data packs | `d1.json` / `d2.json` / `d3.json` in `app/src/main/assets/xbtweak/`, parsed once and cached |

`bridge.js` talks to `window.webkit.messageHandlers.xbBridge` (the WKWebView
API). A ~15-line shim installed at document start defines that object and
forwards to the Android `JavascriptInterface`, so **all web scripts stay
byte-identical** to the iOS/extension builds.

After changing the JS in the extension/iOS layout, refresh the assets:

```powershell
# from the repo root (Windows)
robocopy "ios-tweak\layout\Library\Application Support\XbTweak" "android\app\src\main\assets\xbtweak" app.js boot.js stub.js seed.js bridge.js xbhook.js d1.json d2.json d3.json xmas-card-bg.jpg
```

## Build

### GitHub Actions (recommended)

Push to `main` (paths under `android/**` trigger it) or run **Build Android
APK** manually. The workflow (`.github/workflows/build-android.yml`, Ubuntu
runner) installs JDK 17 + Android SDK 35, generates the Gradle wrapper
(Gradle 8.9 — the wrapper jar is intentionally not committed), builds
`:app:assembleDebug`, verifies the APK contains the bundled `app.js`, and
uploads **`6x0k-space-android-debug`** (`app-debug.apk`, signed with the
debug key — directly installable).

### Locally

- Android Studio: open the `android/` folder, let it sync, run the `app`
  configuration on a device/emulator (API 26+).
- Command line (JDK 17 + Android SDK):

```bash
cd android
gradle wrapper --gradle-version 8.9   # once, if gradlew is missing
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Install

Copy `app-debug.apk` to the phone and open it (allow “install via unknown
sources” for your file manager/browser once). The app then behaves like the
web client in a browser: log in as usual — the tool panel appears in-game,
with its own floating button to hide/show the panel.

## Notes / limits

- **Signing:** `assembleDebug` APKs are signed with the Android debug key
  (installable, but treat as a personal build). For a release build, create
  a keystore, add a `signingConfig` in `app/build.gradle.kts`, and build
  `:app:assembleRelease`.
- **CDP clicks:** `bg.js` uses `chrome.debugger` for synthetic clicks; that
  does not exist here. `xb:input` falls back to `elementFromPoint` +
  dispatched mouse events (same approach as the iOS tweak) — DOM elements
  work, Canvas/WebGL game content does not.
- **Process death:** renderer-crash recovery uses the platform default
  (the app process restarts); a custom `onRenderProcessGone` handler is not
  exposed by the API-35 stub used here.
- **Login:** cookies + third-party cookies are enabled so the normal MSP2
  web login (including redirects) works inside the WebView.
