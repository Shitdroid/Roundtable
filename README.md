# Roundtable

Roundtable is an offline-first hub for party games. One Android phone hosts a room. Guests join from their own phone browser on the same Wi-Fi. No internet and no account are needed.

## Status (v0.2.0)

Two games are playable:

- **Secret Number.** The host starts a round and picks a hidden number from 1 to 100. Every guest guesses once. The host reveals the target and the closest guess wins. The host phone never sees the secret number until the reveal.
- **Love Letter.** 2 to 4 players take part; extra guests watch. Private hands, private Priest notes, discards, tokens and the official card rules are implemented. Handmaid protection, the Countess rule, Baron comparison, Prince draw, deck-empty tie breaks and match targets (7 tokens for 2 players, 5 for 3, 4 for 4) all follow the official rules. The host phone has no secret card data.

Room and guest features:

- Join with a name, no account. The guest page saves your name and a reconnect token, so a reload or dropped connection rejoins the same seat on its own. Opening the link in a newer tab moves the seat to that tab.
- The header has small buttons: **Players** opens a drawer with the connected players, **Use a different name**, and **Leave room**; **Rules** opens a drawer with the rules for the current game, card text and room help; **Theme** opens a drawer with color presets and custom background and accent colors. Text colors adjust to stay readable. The theme is saved on the device.
- **Host controls in the browser.** For the host browser tab, the Players drawer becomes the **Host** drawer. It has game selection, start round, reveal, new round, start match, next round, new match and kick. Confirmations match the Android app. While the room is in the lobby, the host also sees a join card with a QR code, the guest link, and a **Copy link** button. The host phone only keeps the room open.
- **Turn timer.** In Love Letter every turn has a 60 second timer, shown in the guest page. When time runs out, the server plays a random legal move (random card, random valid target, random Guard guess) for that player. This keeps the game moving when a player is disconnected.
- **Kick.** The Android host app and the host browser tab can remove a player when no round is in play. Kick is blocked while Secret Number is in `GUESSING` or Love Letter is `PLAYING`. A kicked guest is told they were removed and loses their seat.
- **Confirmations.** Destructive actions ask first: stopping hosting (app button and notification action), kicking a player, starting a new Love Letter match, switching away from a finished Love Letter match, revealing Secret Number with missing guesses, and leaving the room or changing name in the guest page.
- **Private views.** Each seat gets its own view. Hands, peeks, deck and hidden cards never go to other guests or to the host phone.

Not built yet:

- More games (Werewolf and others). The rules drawer is structured so a new game can add its own rules, roles and wake order.
- Android local-only hotspot setup. Hosting already runs in a foreground service with a wake lock, so the screen can turn off.
- Release signing, R8/minified release validation and Play Store packaging.
- Remote play, iOS host, custom content packs.

## Project layout

```
app-android/              Android host app (Compose UI, embedded server lifecycle)
core/protocol/            Shared wire DTOs (pure Kotlin, kotlinx.serialization)
server/ktor/              Ktor module: static guest files, /health, /ws and room logic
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

### 3. Play on phones

1. Install the APK on an Android phone (Android 8.0+): `adb install -r app-android/build/outputs/apk/debug/app-android-debug.apk`.
2. Connect the host phone and the guest phones to the same Wi-Fi network.
3. Open Roundtable on the host phone and tap **Host a room**.
4. On Android 17+, allow the **local network** permission when asked. The app cannot accept guest connections without it.
5. On a guest phone, scan the QR code or open the shown `http://<host-ip>:8080/r/<code>` link in the browser. Allow the browser's local network permission if it appears. Enter a name and tap **Join room**.
6. To play on the host phone itself, tap **Play on this phone**. That link includes the host key, so the browser tab gets the **Host** drawer with all host controls and the lobby QR code. Do not share that link; the normal link and QR code do not contain the host key.
7. From the host browser tab, choose a game and start a round or a match in the **Host** drawer. The host phone shows only public game state.

Limits: hosting runs in a foreground service, so the screen can turn off, but Android may still restrict background network on some devices. Plain HTTP is used, so only use trusted private networks. The host phone must be reachable from guest phones; guest-isolated Wi-Fi blocks this. Guests join on the same Wi-Fi; a hotspot is a fallback if the router blocks device-to-device traffic.

## Testing

- JVM server tests in `server/ktor/src/test` cover `/health`, bundle serving, the QR image route, CSP headers, join and roster broadcasts, input errors, origin rejection, per-seat Love Letter privacy and reconnect, the Love Letter rules engine (including random auto-play and seat removal), the turn timer, host/guest kick rules, and host actions from the host browser tab.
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

## Security notes

- Guests get a random reconnect token stored in the browser. Tokens are not guessable and a kicked or left seat's token no longer exists.
- The host key is generated per room and lives only in the host phone's memory. It is passed to the host browser tab in the URL fragment (`#host=...`), kept in that tab's session storage and removed from the address bar. Only a seat that joined with the host key can send `KICK` or `HOST_ACTION`.
- The WebSocket rejects an `Origin` header that does not match the host, limits frames to 64 KiB and caps the room at 20 seats.
- The guest page is served with a strict Content-Security-Policy and no external assets.
- Local network HTTP is unencrypted. Do not use it on public or untrusted networks, and do not expose port 8080 to the internet.
- The host phone never receives hidden game data: hands, peeks, deck and secret numbers are only sent to the seats allowed to see them.
