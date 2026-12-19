# Progress

## Done

- [x] Secret Number game with private target until reveal
- [x] Love Letter with private hands, Priest notes, tokens, 60 second turn timer, kick, watcher view
- [x] Werewolf one night with 8 roles, 3 center cards, night order, vote and outcome rules
- [x] Multi-room connector with per-room codes, links, QR codes and games
- [x] Host role in the browser, host handover, **Play here** host key
- [x] Scores per player and per game, saved across connector restarts, host reset
- [x] Rename in place, turn alerts, history undo, kick with confirmation
- [x] Android app icon, notification icon, connector header mark; web favicon, manifest, header mark
- [x] Release signing from env vars, R8 shrinking, CI runs `assembleRelease`
- [x] Protocol contract test between Kotlin and TypeScript
- [x] README updated for v0.3.0
- [x] Committed as `cc620b0` and pushed on `werewolf-branch`

## Next

- Build the Android app when an Android SDK is available and check the launcher, round/monochrome icons and header mark on a device.
- Play a full multi-phone Werewolf match to check the night flow and vote on real browsers.
- Decide with the user whether to merge `werewolf-branch` into `main`.

## How to run checks

```bash
# Server and protocol tests (restore JDK to /tmp/jdk first if missing)
./gradlew :core:protocol:test :server:ktor:test --no-daemon --no-parallel --max-workers=1 \
  -Dorg.gradle.jvmargs="-Xmx2200m -XX:MaxMetaspaceSize=384m" \
  -Dkotlin.daemon.jvmargs="-Xmx900m"

# Web client
cd web-client && npm ci --no-audit --no-fund && npm run typecheck && npm run build
```
