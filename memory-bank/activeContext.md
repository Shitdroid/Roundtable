# Active context

## State

- Branch: `werewolf-branch` (renamed from the chat branch). Commit `cc620b0` adds Werewolf, the multi-room connector, scores, rename, turn alerts, release signing, the app icon and the protocol contract test. It is pushed to `origin`.
- Working tree is clean.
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
