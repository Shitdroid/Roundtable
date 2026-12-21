# Active context

## State

- Branch: `werewolf-branch` (renamed from the chat branch). Commit `cc620b0` adds Werewolf, the multi-room connector, scores, rename, turn alerts, release signing, the app icon and the protocol contract test. It is pushed to `origin`.
- Commit `9f0ca3a` adds the memory bank and is pushed.
- Uncommitted look-and-feel step 1: Love Letter card faces, hand layout and played-card center in `web-client/src/LoveLetterGame.tsx` and `web-client/src/styles.css`. Typecheck, build and a browser preview at phone size (light and dark themes) passed.
- Uncommitted look-and-feel step 2: `web-client/src/WhatNow.tsx` ("What now?" banner with phase name, one line and a timer ring), used in Love Letter, Werewolf and Secret Number; Werewolf night screen now shows only a night message and hint, with the action prompt replacing it during the player's action. The role card shows only in NIGHT (and the reveal lists final cards); private notes show in a notes block during DISCUSSION and VOTE. The Love Letter timer ring uses a fixed 60 second total (`LL_TURN_SECONDS`) because the view sends only the seconds left. Typecheck, build and a browser preview at phone size (light and dark themes) passed. Not committed yet; the user has not asked for a commit.
- Uncommitted look-and-feel step 3: `web-client/src/ResultOverlay.tsx` (full-screen result overlay for Love Letter round/match over and Werewolf reveal; the host gets Next round / New match buttons inside it), `web-client/src/SecretNumberGame.tsx` (Secret Number moved out of `App.tsx`; slider, − / + steps, big number, 1–100 number line with target mark and guess pins, progress bar while waiting), `web-client/src/Drawers.tsx` (Rules drawer opens with "How to play" steps for the current game, then the rules, then room info), `web-client/src/WhatNow.tsx`, `LoveLetterGame.tsx`, `WerewolfGame.tsx` (game title row with a "How to play" button that opens the Rules drawer), `App.tsx`, `styles.css` (overlay, Secret Number stage, reveal and banner motion). Typecheck, build and a browser preview at phone size (light and dark themes, mock data) passed. Not committed yet; the user has not asked for a commit.
- Table redesign, step 1 (uncommitted, on `main`'s working tree): Love Letter in play (any phase except LOBBY) now renders full-screen through `web-client/src/TableShell.tsx` (slim top bar, one Menu sheet, Sheet/Pips/TimerRing/Avatar helpers) and a rewritten `LoveLetterGame.tsx` (opponent avatars on top, felt table, hand and one action button at the bottom, result sheet). Card faces are in `LoveLetterCards.tsx` (name top-left, value seal, one-line effect). Styles are all in `src/table.css`, prefixed `tb-` and `--t-*`, scoped so they never touch the theme variables; the table has its own fixed walnut/felt/paper skin and ignores the Theme drawer for now. `App.tsx` switches to table mode with `tableMode`; the lobby and the other two games still use the old page layout. Old `.ll-*`, `.hand` and `.result-hand*` rules were removed from `styles.css`. The design prototype is `web-client/prototypes/love-letter-table.html`. Dev preview with mock data: `npm run dev`, open `/preview.html#sel` (options in `src/dev/preview.tsx`). Typecheck, build and headless Firefox screenshots at 390x844, 360x640 and desktop passed. NOT tested against the live server with several phones.
- `main` is behind; merge or push to `main` only when the user asks.

## Last verification

- Gradle tests passed earlier: `:core:protocol:test :server:ktor:test`.
- Web checks passed: `npm run typecheck` and `npm run build`.
- `git diff --check` clean.
- The web header mark was viewed in a browser earlier. Generated icon PNGs were viewed and approved.

## Not verified

- The Android app was never built or viewed on this VM because the Android SDK was missing (`local.properties` points to `/tmp/android-sdk`). The launcher icon, round and monochrome icons and the Android host header mark are unverified visually and by build.
- Werewolf was checked by server tests only, not by a full multi-phone game.

## Known review notes

- In the host deck UI, adding or removing cards can send a deck without a Werewolf. The server rejects it and the UI stays the same.
- Deck size must match the current connected participant count before Start is enabled.

## Open choices for the user

- None pending. Ask the user before any design decision.

- Table redesign, steps 2 and 3 (uncommitted): Werewolf now uses the table layout with a `night` skin (`WerewolfGame.tsx`, `WerewolfCards.tsx`), and the join and lobby screens are new (`JoinScreen.tsx`, `Lobby.tsx`). `App.tsx` picks `join | lobby | table | page`; only Secret Number in play still uses `page`. `werewolfDeckReady` is exported from `Drawers.tsx`. Preview hashes: `join`, `lobby`, `guest`, `ww`, `night`, `nightact`, `day`, `vote`, `reveal`, `many`, `still` (no animation, use this for screenshots). Typecheck and build pass; checked by headless Firefox screenshots only. NOT tested against the live server with several phones. The `/qr` image only loads with the real connector. The table skin is fixed per game and the Theme drawer does not pick skins yet; the serif is a system font stack.
