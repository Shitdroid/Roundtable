# System patterns

## Protocol

- Wire DTOs live in `core/protocol/.../Protocol.kt` and are mirrored in `web-client/src/protocol.ts`. Bump the protocol version and update `ProtocolContractTest` when the wire format changes.
- The server sends data the clients display: `GameCatalog`, `LlCardInfo` card catalog, `WerewolfView.outcomeTitle` / `outcomeDetail`, and host phase labels. Keep text and rules on the server, not in the web client.
- Actions from the host browser arrive as `HostAction`. Only a host seat can send `KICK` or `HOST_ACTION`.

## Rooms and seats

- Each room has its own WebSocket path `/ws/<roomId>` and its own code, link, QR code, game, players and scores.
- The first player who joins a room is its host. If the host leaves, the role passes to the next player.
- A connector **Play here** link carries a per-room host key in the URL fragment (`#host=...`). The tab keeps the key in session storage and claims the host role on join. Use it for one room only.
- Guests get a random reconnect token. A reload rejoins the same seat. A newer tab moves the seat to that tab. A kicked or left seat's token stops working.
- Each seat gets its own private view. Hands, peeks, deck, Werewolf roles, night actions and secret numbers never go to other guests or to the host phone.

## Game flow

- Secret Number: host starts a round and picks a hidden number 1 to 100. Each guest guesses once. Host reveals; closest guess wins.
- Love Letter: 2 to 4 players, extra guests watch. 60 second turn timer; the server plays a random legal move on timeout. Private Priest notes. Official card rules on the server.
- Werewolf (one night): 3 to 10 players. Each match uses 3 center cards, so the deck has 3 more cards than the number of players. Night actions run in role order on the phones. Then discussion and a vote. Outcomes: Tanner voted out wins alone; Werewolf voted out gives the village the win; if no player holds a Werewolf and no one is voted out, the village wins; if someone is voted out instead, no player scores; otherwise Werewolves win.
- Scores key on a random browser player id. Renaming keeps the score. Scores are saved with the room and survive connector restarts.

## Security

- WebSocket rejects a non-matching `Origin`, limits frames to 64 KiB and caps a room at 20 seats.
- Guest page has a strict Content-Security-Policy and no external assets.
- Local network HTTP is unencrypted. Plain HTTP only on trusted private networks.
- Connector snapshots on disk hold the data needed to restore a room. The connector UI does not show hidden data.
