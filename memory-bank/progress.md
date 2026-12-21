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

## Look-and-feel steps (started on `werewolf-branch`, not committed yet)

Visual choices confirmed by the user:

- Flat card illustrations that follow the theme accent color.
- Portrait card faces: value corner, art center, name banner. Full rule text in a panel below the hand.
- Hand: cards in a row; tap lifts a card and opens its rule and play panel.
- Played card: slide-and-flip into a center table spot, then the result line. The table stays on screen through the round.
- Werewolf night screen: only a night message with a hint to pretend to be busy. The action prompt replaces it when the player's turn comes, then returns. The night step name is never shown.
- "What now?" banner: always at the top of the game with phase name, one line on what happens now, and a timer ring when a timer runs.
- No sound. Use motion and vibration only.
- No round-table seat layout (clutters with more players).

- [x] Step 1: Love Letter card faces, hand layout, played-card center with animation
- [x] Step 2: "What now?" banner in all three games, simple Werewolf night screen (uncommitted)
- [x] Step 3: full-screen result overlays (Love Letter, Werewolf), "How to play" first in the Rules drawer, Secret Number stage (slider + −/+ picker, number line reveal), motion, design pass (uncommitted)

## Table redesign (direction approved by the user: warm and tactile, game first)

Goals: the game is the centre of attention; no persistent round counter or scorecard (round shows as a splash, scores live in the menu or a tap on an avatar, hearts under avatars stay); card name at the top of the card; one radius/spacing/type rhythm; cozy paper-and-felt look.

- [x] Step 1: Love Letter in play (shell, table, hand, result sheet, menu), uncommitted
- [x] Werewolf on the table layout (night skin, role cards, vote on avatars), uncommitted
- [x] Step 2b: Secret Number on the table layout (`SecretNumberGame.tsx`); no screen uses the old page shell any more
- [x] Rules and Scores are now paper bottom sheets (`Sheet` in `TableShell.tsx`); Players and Theme drawers still use the old light `DrawerFrame`
- [x] Material icons (rounded, inlined paths) in `Icons.tsx`: top bar, menu, sheets, Secret Number
- [x] Merged origin/main (PR #6) into ui-revamp; main's top bar and menu code is superseded by `TableShell`
- [x] Step 3: lobby (`Lobby.tsx`) and join (`JoinScreen.tsx`) screens, uncommitted. The old page shell remains only for Secret Number in play
- [ ] Step 4: let the Theme drawer choose between table skins (walnut, parchment, evening); bundle a serif font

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
