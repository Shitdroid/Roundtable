# Active context

## State

- Branch: `werewolf-branch` (renamed from the chat branch). Commit `cc620b0` adds Werewolf, the multi-room connector, scores, rename, turn alerts, release signing, the app icon and the protocol contract test. It is pushed to `origin`.
- Commit `9f0ca3a` adds the memory bank and is pushed.
- Uncommitted look-and-feel step 1: Love Letter card faces, hand layout and played-card center in `web-client/src/LoveLetterGame.tsx` and `web-client/src/styles.css`. Typecheck, build and a browser preview at phone size (light and dark themes) passed.
- Uncommitted look-and-feel step 2: `web-client/src/WhatNow.tsx` ("What now?" banner with phase name, one line and a timer ring), used in Love Letter, Werewolf and Secret Number; Werewolf night screen now shows only a night message and hint, with the action prompt replacing it during the player's action. The role card shows only in NIGHT (and the reveal lists final cards); private notes show in a notes block during DISCUSSION and VOTE. The Love Letter timer ring uses a fixed 60 second total (`LL_TURN_SECONDS`) because the view sends only the seconds left. Typecheck, build and a browser preview at phone size (light and dark themes) passed. Not committed yet; the user has not asked for a commit.
- Uncommitted look-and-feel step 3: `web-client/src/ResultOverlay.tsx` (full-screen result overlay for Love Letter round/match over and Werewolf reveal; the host gets Next round / New match buttons inside it), `web-client/src/SecretNumberGame.tsx` (Secret Number moved out of `App.tsx`; slider, − / + steps, big number, 1–100 number line with target mark and guess pins, progress bar while waiting), `web-client/src/Drawers.tsx` (Rules drawer opens with "How to play" steps for the current game, then the rules, then room info), `web-client/src/WhatNow.tsx`, `LoveLetterGame.tsx`, `WerewolfGame.tsx` (game title row with a "How to play" button that opens the Rules drawer), `App.tsx`, `styles.css` (overlay, Secret Number stage, reveal and banner motion). Typecheck, build and a browser preview at phone size (light and dark themes, mock data) passed. Not committed yet; the user has not asked for a commit.
- Table redesign, step 1 (uncommitted, on `main`'s working tree): Love Letter in play (any phase except LOBBY) now renders full-screen through `web-client/src/TableShell.tsx` (slim top bar, one Menu sheet, Sheet/Pips/TimerRing/Avatar helpers) and a rewritten `LoveLetterGame.tsx` (opponent avatars on top, felt table, hand and one action button at the bottom, result sheet). Card faces are in `LoveLetterCards.tsx` (name top-left, value seal, one-line effect). Styles are all in `src/table.css`, prefixed `tb-` and `--t-*`, scoped so they never touch the theme variables; the table has its own fixed walnut/felt/paper skin and ignores the Theme drawer for now. `App.tsx` switches to table mode with `tableMode`; the lobby and the other two games still use the old page layout. Old `.ll-*`, `.hand` and `.result-hand*` rules were removed from `styles.css`. The design prototype is `web-client/prototypes/love-letter-table.html`. Dev preview with mock data: `npm run dev`, open `/preview.html#sel` (options in `src/dev/preview.tsx`). Typecheck, build and headless Firefox screenshots at 390x844, 360x640 and desktop passed. NOT tested against the live server with several phones.
- `main` is behind; merge or push to `main` only when the user asks.

## Look-and-feel step 4 (uncommitted, not asked to commit)

- `App.tsx`: top bar while in a room (`topbar`) with a hamburger menu on phone and an inline navbar on screens 640px and wider. The big header (`Join the table.`), the room row (outside the lobby), the `You are in as…` line and the footer hint are hidden while in a room. The shell gets `in-room` and `in-play` classes for the compact layout.
- `styles.css`: compact play layout (smaller banner, players, hand cards, table row, Secret Number stage, night card) and a short-height rule (`max-height: 700px`) so the main play screen fits without scrolling (checked at 390x680 and 360x640; `scrollHeight` equals `innerHeight`).
- `LoveLetterGame.tsx`: each card face shows a one-line reminder (`CARD_REMINDER`, e.g. Guard: “Guess another player’s card”). The mini table card and result hand cards hide the reminder.
- `Drawers.tsx`: Rules drawer now has 3 tabs (`Game rules` default, `How to play`, `Room systems`); the game-head “How to play” button opens the `How to play` tab. Scores drawer has a game dropdown at the top and shows one leaderboard for the chosen game. Theme drawer: one row of background swatches and one row of accent swatches, each ending with a rainbow wheel + pencil button; it opens a clean editor with hex input and separate R, G, B, A values (0–255).
- `theme.ts`: supports `#rrggbbaa` colors (alpha), `cssColor`, `over`, `hexToRgba`, `rgbaToHex`, `inkOn`, `isHexColor`, `BACKGROUND_SWATCHES`, `ACCENT_SWATCHES`; `--paper-backdrop` sits under a see-through paper color.
- Checked in a real browser (temporary Node mock server on port 3000 serving `dist` and fake views; deleted after the check): main Love Letter play screen fits at 390x680 and 360x640, hamburger menu lists Host, Scores, Rules, Theme, Rules tabs switch correctly, leaderboard dropdown changes the list, theme swatches and the custom hex / RGBA editor update the CSS variables, desktop 900px shows the navbar and hides the hamburger. Typecheck, build and `git diff --check` passed. Not yet tried on a real phone.

## Last verification

- Played one full round of each game against a real local Ktor server in three browser tabs each (host plus two guests, portrait phone size): Secret Number (slider, + / - steps, guessing progress, confirm on reveal, number line and winner), Love Letter (timer ring, card play, full-screen result panel with host Next round / New match buttons, next round starts for all), Werewolf (role card, night prompt for actors, night card and hint for waiting players, no step name, private notes in day and vote, reveal overlay, host New match). The Rules drawer opened with How to play first. No app bugs found; no code changes were made after this check.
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

- Merge of origin/main into ui-revamp: main's `infoTab`, Rules tabs, Scores leaderboard and theme picker are kept (`Drawers.tsx`, `theme.ts`). Rules and Scores now render as table sheets; `InfoDrawer` needs `tab` and `onTabChange`, `ScoresDrawer` needs `currentGame`. Hooks `useFocusTrap`/`useEscape` live in `dialogHooks.ts`. Icons: `Icon name=...` from `Icons.tsx` (Material, add new paths there). Secret Number preview hashes: `sn`, `snpick`, `snwait`, `snreveal`; drawers: `rules`, `how`, `scores`. Not tested on a live server with several phones.

- Decisions by the user: no themes (removed `theme.ts` and the Theme drawer); Settings sheet instead; one table skin per game (`walnut`, `plum`, `night` in `table.css`, chosen in `App.tsx`); avatars are a palette color (0-7) plus an emblem id, validated by the server only by shape (`^c[0-7]-[a-z]{2,12}$`), the emblem list lives in `web-client/src/avatars.ts` and the icon paths in `Icons.tsx` (emblem ids are Icon names). All sheets (Players, Rules, Scores, Settings) use `Sheet`; the old drawers' theme variables are overridden inside `.tb-sheet`. Overlays render outside `.table-app`, so shared table variables are defined on `.table-app, .tb-layer`.

- Profile sheet (`PlayersDrawer`, menu item "Profile") is only avatar, name, share, leave, plus kick list for the host. Host game controls were removed from it: game switching and Start live in the lobby, round buttons in the game screens and result sheets, Reset scoreboard in Scores. Werewolf deck builder is its own `DeckDrawer` (drawer kind `deck`), opened from the lobby link. Scores uses a dropdown; Rules tabs share the full width. Avatar emblem `tree` replaced `bird`. Sheets and scrolling panels use `overscroll-behavior: none` to stop the Android blue glow in the rounded corners (not verified on a device).
