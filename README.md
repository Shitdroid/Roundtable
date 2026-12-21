# Roundtable

Roundtable is an offline-first hub for party games. One Android phone runs a small local server as the **connector**. Guests join from their own phone browser on the same Wi-Fi. No internet and no account are needed.

## Status (v0.3.0)

Three games are playable:

- **Secret Number.** The host starts a round and picks a hidden number from 1 to 100. Every guest guesses once. The host reveals the target and the closest guess wins. The host phone never sees the secret number until the reveal.
- **Love Letter.** 2 to 4 players take part; extra guests watch. Private hands, private Priest notes, discards, tokens and the official card rules are implemented. The host phone has no secret card data.
- **Werewolf (one night).** 3 to 10 players get secret roles on their own phones. Roles: Werewolf, Seer, Robber, Troublemaker, Drunk, Insomniac, Tanner and Villager. Each match uses 3 center cards, so the host chooses a deck with 3 more cards than the number of players. A lone Werewolf may look at one center card. The Seer looks at one other player’s card or two center cards. The night runs in role order on the phones. Then the table talks and every player votes for another player or votes to skip. If the Tanner is voted out, the Tanner wins alone. If a Werewolf is voted out, the village wins. If no player holds a Werewolf and no one is voted out, the village wins; if someone is voted out instead, the village loses and no player scores. Otherwise the Werewolves win. The host phone never sees roles, night actions or votes before the reveal.

Room and connector features:

- **Several rooms on one phone.** The Android app is only the connector. Tap **New room** to open more rooms on the same server. Every room has its own code, link, QR code, game and players. Close one room without touching the others.
- **Host role.** The first player who joins a room is its host. A host who leaves passes the role to the next player. The host browser tab gets the **Host** drawer. To play in one room, the connector taps **Play here** on that room; this link carries a private host key and makes that tab the host. In other rooms the connector does not join and the first guest is the host. Use **Play here** in one room only.
- **Join without an account.** The guest page saves the name and a reconnect token, so a reload or dropped connection rejoins the same seat. Opening the link in a newer tab moves the seat to that tab.
- **Invite card and sharing.** In every lobby, each player sees a card with the QR code, the room link, **Share link** and **Copy link**. The Players drawer also has a share button. Share uses the phone's share menu where it exists; otherwise the link is copied.
- **App icon.** The Android app and the guest web page use the same round table with four seats mark. It appears in the launcher icon, the notification icon, the connector header, the browser tab, the home screen icon and the web app manifest.
- **Header buttons.** **Profile** opens a sheet with the avatar picker, the name field, Share link and Leave room; the host also gets a list to kick players when no round is in play. The Werewolf host picks the deck with **Choose the cards** in the lobby, before each match. **Scores** opens the scoreboards. **Rules** opens the rules for the current game. **Settings** has the turn-vibration switch and a reduce-motion switch. Each game has its own table colors: walnut and felt for Love Letter, plum and brass for Secret Number, moonlit navy for Werewolf. Players pick an avatar (a color and an emblem) when they join and can change it in the Players sheet; the choice is saved on the device.
- **Host controls in the browser.** For the room host, the drawer has game selection, Secret Number controls, Love Letter controls, Werewolf controls (deck choice, start match, start vote, finish vote, new match), kick, and reset scoreboard. Confirmations match the Android app. The host phone only keeps the rooms open.
- **Rename in place.** A guest changes their name in the Players drawer and keeps the same seat, hand, tokens and score. A confirmation asks first.
- **Scores saved across sessions.** Wins are counted per player and per game: Secret Number rounds, Love Letter matches and Werewolf matches. Scores are saved with the room and survive connector restarts. Each game has its own leaderboard. The room host can reset the scoreboard with a confirmation.
- **Turn alerts.** Each guest can turn vibration on or off. The phone vibrates when it becomes their turn in Love Letter, when Werewolf needs their night action, when discussion starts, and when their vote is needed. The browser may block vibration if the phone is on silent.
- **Turn timer (Love Letter).** Every turn has a 60 second timer. When time runs out, the server plays a random legal move for that player.
- **Kick.** The host browser tab can remove a player when no round or match is in play. A kicked guest is told they were removed and loses their seat.
- **Private views.** Each seat gets its own view. Hands, peeks, deck, Werewolf roles, night actions and secret numbers never go to other guests or to the host phone.
- **Accessibility.** The web page has a skip link, focus handling in drawers and dialogs, keyboard support, visible focus rings, larger touch targets, live status text, labeled controls, `prefers-reduced-motion` support and a reduce-motion switch. The connector app uses large buttons and labeled QR images.

Not built:

- Android local-only hotspot setup. Hosting runs in a foreground service with a wake lock, so the screen can turn off.
- Play Store upload and a real signing key. Signing is configured from environment variables; see **Release build** below.
- Remote play, iOS host and custom content packs.

## Project layout

```
app-android/              Android connector app (Compose UI, embedded server lifecycle)
core/protocol/            Shared wire DTOs (pure Kotlin, kotlinx.serialization)
server/ktor/              Ktor module: static guest files, /health, /qr, /ws and room logic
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

For live UI work on a desktop browser, run `npm run dev` in `web-client`. The Vite dev server proxies `/ws` to `ws://localhost:8080`; open a room path such as `/r/ABCD` and create the same room in the Android connector or a local server.

### 2. Run server tests and build the debug APK

```bash
./gradlew :core:protocol:test :server:ktor:test :app-android:assembleDebug
```

The debug APK is written to `app-android/build/outputs/apk/debug/app-android-debug.apk`.

### 3. Play on phones

1. Install the APK on an Android phone (Android 8.0+): `adb install -r app-android/build/outputs/apk/debug/app-android-debug.apk`.
2. Connect the connector phone and the guest phones to the same Wi-Fi network.
3. Open Roundtable on the connector phone and tap **Start hosting**.
4. On Android 17+, allow the **local network** permission when asked. The app cannot accept guest connections without it.
5. The connector already has one room. Tap **New room** for each extra group. Every room card shows a code, link and QR code.
6. On a guest phone, scan the room's QR code or open its `http://<connector-ip>:8080/r/<code>` link. Allow the browser's local network permission if it appears. Enter a name and tap **Join room**. The first player in that room becomes its host.
7. To play in one room with the connector, tap **Play here** on that room card before or after others join. It opens the room with the host key in the URL fragment, so that tab is the host. Do not share that link. Use it for one room only.
8. From the host browser tab, choose a game and use the **Host** drawer. The connector phone shows only public room state.

Limits: hosting runs in a foreground service, so the screen can turn off, but Android may still restrict background network on some devices. Plain HTTP is used, so only use trusted private networks. The connector phone must be reachable from guest phones; guest-isolated Wi-Fi blocks this. Guests join on the same Wi-Fi; a hotspot is a fallback if the router blocks device-to-device traffic.

## Release build

Release builds enable R8 code shrinking and resource shrinking. Signing is read from four environment variables and is never stored in the repository:

- `ROUNDTABLE_KEYSTORE_FILE`: path to the keystore file.
- `ROUNDTABLE_KEYSTORE_PASSWORD`: keystore password.
- `ROUNDTABLE_KEY_ALIAS`: key alias.
- `ROUNDTABLE_KEY_PASSWORD`: key password.

When all four are set, `assembleRelease` and `bundleRelease` produce signed artifacts. When none are set, the release build is still minified and validated but stays unsigned. Setting only some of the four stops the build with a clear message.

```bash
export ROUNDTABLE_KEYSTORE_FILE=/secure/path/roundtable-release.jks
export ROUNDTABLE_KEYSTORE_PASSWORD=...
export ROUNDTABLE_KEY_ALIAS=roundtable
export ROUNDTABLE_KEY_PASSWORD=...

./gradlew :app-android:assembleRelease :app-android:bundleRelease
```

Outputs: `app-android/build/outputs/apk/release/app-android-release.apk` and `app-android/build/outputs/bundle/release/app-android-release.aab`. Uploading the bundle to Play Console needs your Play account and is not automated here. Keep the keystore and passwords out of git; `.gitignore` covers `*.jks` and `*.keystore`.

## Testing

- JVM server tests in `server/ktor/src/test` cover `/health`, bundle serving, the QR image route, CSP headers, join and roster broadcasts, input errors, origin rejection, per-seat Love Letter privacy and reconnect, the Love Letter rules engine, the turn timer, host/guest kick rules, host actions from the host browser tab, multiple rooms on one server, first-player host role and host handover, rename, scoreboard counting and restore, and Werewolf privacy plus the Werewolf rules engine (decks with 3 center cards, night order, swaps, lone Werewolf center look, Seer center choice, Insomniac, Tanner, skip votes, no-Werewolf wins, voting, ties and absent votes).
- `ProtocolContractTest` reads `web-client/src/protocol.ts` and fails when the Kotlin and TypeScript protocols drift apart: shared constants, game ids, actions, message types and message or view fields.
- The server tests also check icon and web manifest serving, server-sent Love Letter card data, server-sent Werewolf outcome text and host phase labels.
- Web client checks: `npm run typecheck` and `npm run build`.
- CI runs the tests, typecheck and build, builds the debug APK and validates a minified release APK on every push and pull request that touches the related files.

## CI and dependency updates

Two workflows keep the apps independent:

- `.github/workflows/web-client.yml` installs from `web-client/package-lock.json`, type-checks and builds the guest client.
- `.github/workflows/android.yml` first builds the guest client from its lockfile, then runs Gradle server tests and builds the debug and minified release APKs. It uploads the debug APK as a workflow artifact.

Each app owns its dependencies:

- **Web client:** `web-client/package.json` and `web-client/package-lock.json`. CI uses `npm ci`, so an unexpected version cannot slip in.
- **Android / Gradle:** `gradle/libs.versions.toml` pins every dependency and plugin; `gradle/wrapper/gradle-wrapper.properties` pins Gradle 9.6.0.

Dependabot opens weekly pull requests per ecosystem (Gradle, npm, GitHub Actions), grouped by area. A Gradle update cannot touch the npm lockfile, and the other way around. Both workflows run on pull requests, so a broken update is caught before merge.

To update on purpose:

- Web: run `npm update <package>` in `web-client` and commit the new lockfile.
- Gradle: edit versions in `gradle/libs.versions.toml`, then run the Gradle build and tests.

## Security notes

- Guests get a random reconnect token stored in the browser. Tokens are not guessable and a kicked or left seat's token no longer exists.
- A new room's first joined seat is host. A connector **Play here** link carries a per-room host key in the URL fragment (`#host=...`); the tab keeps it in session storage and removes it from the address bar. Joining with that key claims the host role for that room. Only a host seat can send `KICK` or `HOST_ACTION`.
- Each room has its own WebSocket path (`/ws/<roomId>`). The WebSocket rejects an `Origin` header that does not match the host, limits frames to 64 KiB and caps a room at 20 seats.
- The guest page is served with a strict Content-Security-Policy and no external assets.
- Local network HTTP is unencrypted. Do not use it on public or untrusted networks, and do not expose port 8080 to the internet.
- The host phone never receives hidden game data: hands, peeks, deck, Werewolf roles, night actions and secret numbers are only sent to the seats allowed to see them. Connector snapshots on disk hold the data needed to restore a room after a restart; the connector UI does not show it.
- Scores key on a random browser player id. Renaming keeps the score. Clearing browser storage creates a new score identity.
