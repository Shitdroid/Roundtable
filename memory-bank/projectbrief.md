# Project brief

Roundtable is an offline-first hub for party games. One Android phone runs a local Ktor server as the **connector**. Guests join from their own phone browser on the same Wi-Fi. No internet and no account are needed.

## Current scope (v0.3.0)

Playable games:

- Secret Number
- Love Letter (2 to 4 players, extra guests watch)
- Werewolf, one night (3 to 10 players)

Connector features: several rooms on one phone, host role in the browser, join without an account, invite QR card, scores, rename, turn alerts, kick, private views.

## Hard rules

- The host phone never gets secret game data. Only public room state goes to the connector UI.
- Local network only. No remote play, no account, no internet dependency.
- Config-driven: the server sends game data, card catalogs, outcome text and phase labels to the web client.
- Wire protocol version is 4. Keep Kotlin (`core/protocol`) and TypeScript (`web-client/src/protocol.ts`) in sync; `ProtocolContractTest` enforces this.

## Not built

- Android local-only hotspot setup
- Play Store upload and a real signing key
- Remote play, iOS host, custom content packs
