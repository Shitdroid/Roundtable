# Tech context

## Layout

- `app-android/`: Android connector app. Compose UI, embedded server lifecycle, foreground service, release signing and R8.
- `core/protocol/`: shared wire DTOs, pure Kotlin with kotlinx.serialization. Protocol version 4.
- `server/ktor/`: Ktor module. Static guest files, `/health`, `/qr`, `/ws/<roomId>`, room and game logic. Multi-room via `RoomRegistry`.
- `web-client/`: React + TypeScript + Vite guest client. Own `package.json` and lockfile.
- `gradle/libs.versions.toml`: single Gradle version catalog.
- `.github/workflows/`: CI (`web-client.yml`, `android.yml`) and `dependabot.yml`.
- `memory-bank/`: notes for later agents. Not part of the app.

Dependency direction: `:app-android` -> `:server:ktor` -> `:core:protocol`.

## Toolchain

- JDK 17 or newer. This VM has no permanent JDK; restore it to `/tmp/jdk` when missing:
  `mkdir -p /tmp/jdk && curl -fsSL -o /tmp/jdk.tar.gz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse" && tar -xzf /tmp/jdk.tar.gz -C /tmp/jdk --strip-components=1`
- Android SDK: compile SDK 37.2, target SDK 37, min SDK 26. `local.properties` points to `/tmp/android-sdk`, which was missing on this VM. The Android app could not be built or viewed here.
- Node.js 22 or newer. Install web deps with `cd web-client && npm ci --no-audit --no-fund`.

## Key files

- `server/ktor/.../RoomHub.kt`: rooms, host role, scoreboard, kick lock, host phase label.
- `server/ktor/.../RoomRegistry.kt`: multi-room registry.
- `server/ktor/.../RoomServer.kt`: multi-room WebSocket plus static icon and manifest routes.
- `server/ktor/.../WerewolfMatch.kt`: Werewolf rules engine, deck helper, outcome text.
- `server/ktor/.../LoveLetterMatch.kt`: Love Letter rules, card catalog, forced-card moves.
- `server/ktor/src/test/.../ProtocolContractTest.kt`: Kotlin/TS wire contract test.
- `web-client/src/protocol.ts`: TypeScript mirror of the protocol.
- `web-client/src/App.tsx`, `Drawers.tsx`, `LoveLetterGame.tsx`, `WerewolfGame.tsx`, `BrandMark.tsx`, `styles.css`: web UI.
- `app-android/.../MainActivity.kt`, `HostService.kt`, `HostSession.kt`: connector UI and hosting.
- `app-android/src/main/res/drawable/`, `res/mipmap-anydpi-v26/`, `res/values/colors.xml`: launcher, notification and header icons.

## Icon

Round table with four seats. Colors: deep green `#225B49`, cream `#F9F8F2`, lime `#D8F58B`. Android uses adaptive, round and monochrome launcher icons, the host header mark and the notification small icon. Web uses SVG/ICO/PNG favicon, Apple touch icon, manifest 192/512/maskable icons and the header mark, served by Ktor at root.
