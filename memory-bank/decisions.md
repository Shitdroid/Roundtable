# Decisions

- Do not make design decisions alone. Ask the user and confirm before changing behavior, UI or scope.
- Round table with four seats icon. Deep green `#225B49`, cream `#F9F8F2`, lime `#D8F58B`.
- All standard icon places carry the mark: Android adaptive, round and monochrome launcher icons, notification small icon, connector header; web favicon, Apple touch icon, manifest icons, header mark. Ktor serves icon and manifest files from the root.
- Server sends game data to clients: Love Letter card catalog, Werewolf outcome text, game list and host phase labels.
- `ProtocolContractTest` checks that Kotlin and TypeScript protocols agree. Protocol version is 4.
- No large file refactor was done on purpose; keep changes small and local.
- Use existing libraries only. Do not add unrelated features. Do not commit unless asked. Do not push or merge unless asked.
- README has no line references for the reader.
