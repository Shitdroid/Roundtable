# Roundtable

Roundtable is an offline-first hub for party games: social deduction, trivia, drawing, word games and more. One Android phone hosts a room. Guests join from their own phone browser on the same Wi-Fi. No internet and no account are needed.

## Status: network spike (v0.1.0)

This repository contains the first project scaffold and a network test. It is **not** a playable game yet.

What works:

- Android host app in Kotlin and Jetpack Compose (`:app-android`).
- Embedded Ktor server (CIO engine) with HTTP and WebSocket routes (`:server:ktor`).
- Versioned protocol DTOs shared by the host and the guest client (`:core:protocol`).
- React + TypeScript guest client (`web-client`) bundled inside the APK.
- Lobby flow: the host opens a room, a guest opens the link, enters a name and joins. Everyone sees the player list.
- GitHub Actions CI for the web client and the Android app, plus Dependabot updates.

Not built yet:

- One simple game is playable: Secret Number. More game rules and game screens are not built yet.
- QR codes, room lock, kick, ready state, reconnection tokens and seat recovery.
- Android local-only hotspot setup. The host no longer needs to keep the screen on: hosting runs in a foreground service with a wake lock.
- Release signing, R8/minified release validation and Play Store packaging.
- Remote play, iOS host, custom content packs.

## Project layout

```
app-android/              Android host app (Compose UI, embedded server lifecycle)
core/protocol/            Shared wire DTOs (pure Kotlin, kotlinx.serialization)
server/ktor/              Ktor module: static guest files, /health, /ws lobby
web-client/               React + TypeScript + Vite guest client (own package.json + lockfile)
gradle/libs.versions.toml Single Gradle version catalog
.github/workflows/        CI: web-client.yml and android.yml
.github/dependabot.yml    Weekly dependency update pull requests
```

Dependency direction: `:app-android` -> `:server:ktor` -> `:core:protocol`. The web client does not share packages with Gradle modules.

## Requirements

- JDK 17 or newer.
- Android SDK with `platforms;android-37.2` and `build-tools;37.0.0` (compile SDK 37.2, target SDK 37, min SDK 26).
- Node.js 22 or newer for the guest web client.

## Build and run

### 1. Build the guest web client

```bash
cd web-client
npm ci
npm run build
```

Output goes to `web-client/dist`. The Android build copies this folder into the APK assets and fails with a clear message when `dist/index.html` is missing.

For live UI work on a desktop browser, run `npm run dev` in `web-client`. The Vite dev server proxies `/ws` to `ws://localhost:8080`.

### 2. Run server tests and build the debug APK

```bash
./gradlew :core:protocol:test :server:ktor:test :app-android:assembleDebug
```

The debug APK is written to `app-android/build/outputs/apk/debug/app-android-debug.apk`.

### 3. Test the spike on phones

1. Install the APK on an Android phone (Android 8.0+): `adb install -r app-android/build/outputs/apk/debug/app-android-debug.apk`.
2. Connect the host phone and the guest phone to the same Wi-Fi network.
3. Open Roundtable on the host phone and tap **Host a room**.
4. On Android 17+, allow the **local network** permission when asked. The app cannot accept guest connections without it.
5. On the guest phone, open the shown `http://<host-ip>:8080/r/<code>` link in the browser.
6. Allow the browser's local network permission if it appears. Enter a name and tap **Join room**.

Limits of this spike: hosting runs in a foreground service, so the screen can turn off, but Android may still restrict background network on some devices. Plain HTTP is used, so only use trusted private networks. The host phone must be reachable from the guest phone; guest-isolated Wi-Fi blocks this. Guests auto-reconnect after a dropped connection and keep their name on this phone. Guests join on the same Wi-Fi; a hotspot is a fallback if the router blocks device-to-device traffic.

## Testing

- JVM server tests in `server/ktor/src/test` use Ktor's `testApplication` to check `/health`, bundle serving, CSP headers, join and roster broadcasts, input errors and origin rejection.
- Web client checks: `npm run typecheck` and `npm run build`.
- CI runs both on every push and pull request that touches the related files.

## CI and dependency updates

Two workflows keep the apps independent:

- `.github/workflows/web-client.yml` installs from `web-client/package-lock.json`, type-checks and builds the guest client.
- `.github/workflows/android.yml` first builds the guest client from its lockfile, then runs Gradle server tests and builds the debug APK. It uploads the APK as a workflow artifact.

Each app owns its dependencies:

- **Web client:** `web-client/package.json` and `web-client/package-lock.json`. CI uses `npm ci`, so an unexpected version cannot slip in.
- **Android / Gradle:** `gradle/libs.versions.toml` pins every dependency and plugin; `gradle/wrapper/gradle-wrapper.properties` pins Gradle 9.6.0.

Dependabot opens weekly pull requests per ecosystem (Gradle, npm, GitHub Actions), grouped by area. A Gradle update cannot touch the npm lockfile, and the other way around. Both workflows run on pull requests, so a broken update is caught before merge.

To update on purpose:

- Web: run `npm update <package>` in `web-client` and commit the new lockfile.
- Gradle: edit versions in `gradle/libs.versions.toml`, then run the Gradle build and tests.

## Security notes for the spike

- Guests are identified by a connection seat only. There are no resume tokens yet.
- The WebSocket rejects an `Origin` header that does not match the host, limits frames to 64 KiB and caps the room at 20 seats.
- The guest page is served with a strict Content-Security-Policy and no external assets.
- Local network HTTP is unencrypted. Do not use it on public or untrusted networks, and do not expose port 8080 to the internet.
- The host sends only the public lobby view. Private per-seat views come with the game engine milestone.
