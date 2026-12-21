/**
 * Dev-only preview of the table with mock data. Not part of the production build.
 * Open /preview.html with `npm run dev`. Hash options (comma separated):
 *   sel, target, guess  – a lifted card, a chosen player, a named card
 *   theirs              – someone else's turn
 *   played              – a card just landed on the table
 *   out, watch          – you are out / watching
 *   round, match        – round or match result
 *   menu, pile          – open the menu or the deck sheet
 *   still               – switch animations off (for screenshots)
 * Secret Number: sn (add snpick, snwait, snreveal). Drawers: rules, how, scores (add ww for Werewolf rules)
 * Other screens: join, lobby (add guest, ww, many), and Werewolf: ww with night, nightact, day, vote, reveal
 */
import { StrictMode } from 'react'
import { flushSync } from 'react-dom'
import { createRoot } from 'react-dom/client'
import LoveLetterGame from '../LoveLetterGame'
import TableShell from '../TableShell'
import JoinScreen from '../JoinScreen'
import Lobby from '../Lobby'
import WerewolfGame from '../WerewolfGame'
import SecretNumberGame from '../SecretNumberGame'
import { AvatarsContext } from '../TableShell'
import { DeckDrawer, InfoDrawer, PlayersDrawer, ScoresDrawer, SettingsDrawer } from '../Drawers'
import type { GameId, LlCardInfo, LoveLetterView, PlayerView, WerewolfView, WwRoleInfo } from '../protocol'
import '../styles.css'
import '../table.css'

const hash = window.location.hash
const has = (key: string) => hash.split(/[#,]/).includes(key)

const catalog: LlCardInfo[] = [
  { value: 1, name: 'Guard', text: 'Name a card (not Guard). If the player you choose holds it, they are out.', needsTarget: true, needsOpponent: true, needsGuess: true, forcedByHold: [] },
  { value: 2, name: 'Priest', text: 'Look at another player’s hand.', needsTarget: true, needsOpponent: true, needsGuess: false, forcedByHold: [] },
  { value: 3, name: 'Baron', text: 'Compare hands privately. The lower card is out.', needsTarget: true, needsOpponent: true, needsGuess: false, forcedByHold: [] },
  { value: 4, name: 'Handmaid', text: 'Nobody can choose you until your next turn.', needsTarget: false, needsOpponent: false, needsGuess: false, forcedByHold: [] },
  { value: 5, name: 'Prince', text: 'Choose any player, even you. They discard and draw again.', needsTarget: true, needsOpponent: false, needsGuess: false, forcedByHold: [] },
  { value: 6, name: 'King', text: 'Trade hands with another player.', needsTarget: true, needsOpponent: true, needsGuess: false, forcedByHold: [] },
  { value: 7, name: 'Countess', text: 'You must play me if you also hold the King or Prince.', needsTarget: false, needsOpponent: false, needsGuess: false, forcedByHold: [5, 6] },
  { value: 8, name: 'Princess', text: 'If you discard me, you are out.', needsTarget: false, needsOpponent: false, needsGuess: false, forcedByHold: [] },
]

const bigN = Number(/n(\d+)/.exec(window.location.hash)?.[1] ?? 0)
const allNames0 = ['Maya', 'Theo', 'Priya', 'Sam', 'Noor', 'Jonas', 'Lea', 'Omar', 'Wren', 'Bartholomew', 'Ines', 'Kofi', 'Yuki', 'Ravi', 'Elodie', 'Zane', 'Mila', 'Hugo', 'Tara', 'Finn']
const allNames = allNames0.concat(Array.from({ length: 60 }, (_, i) => `Player ${i + 21}`))
const allIds = 'abcdefghijklmnopqrst'.split('').concat(Array.from({ length: 60 }, (_, i) => `p${i + 20}`))
const players: PlayerView[] = (bigN ? allIds.slice(0, bigN) : ['a', 'b', 'c', 'd']).map((seatId) => {
  return { seatId, name: allNames[allIds.indexOf(seatId)] } as PlayerView
})

const over = has('round') || has('match')
const base: LoveLetterView = {
  phase: over ? (has('match') ? 'MATCH_OVER' : 'ROUND_OVER') : 'PLAYING',
  roundNumber: 2,
  activeSeatIds: ['a', 'b', 'c', 'd'],
  seatNames: { a: 'Maya', b: 'Theo', c: 'Priya', d: 'Sam' },
  cardCatalog: catalog,
  tokens: { a: 1, b: 2, c: 0, d: has('match') ? 4 : 1 },
  tokenTarget: 4,
  turnSeatId: has('theirs') ? 'b' : 'a',
  protectedSeatIds: has('played') ? [] : ['c'],
  eliminatedSeatIds: has('out') ? ['a'] : [],
  deckCount: 9,
  setAsideCards: [],
  discardPile: [{ seatId: 'b', cardValue: 4 }],
  lastPlay: has('played')
    ? { actorSeatId: 'a', cardValue: 1, targetSeatId: 'b', guessedValue: 5, guardHit: false }
    : { actorSeatId: 'c', cardValue: 4 },
  hand: has('watch') ? [] : [1, 3],
  peeks: has('played') || has('sel') ? [{ targetSeatId: 'b', cardValue: 2 }] : [],
  roundWinnerSeatIds: over ? ['d'] : [],
  roundEndReason: over ? 'LAST_STANDING' : null,
  revealedHands: over ? [{ seatId: 'd', cardValue: 7 }, { seatId: 'a', cardValue: 3 }] : [],
  matchWinnerSeatId: has('match') ? 'd' : null,
  turnSecondsLeft: 41,
}

if (has('still')) {
  const style = document.createElement('style')
  style.textContent = '*,*::before,*::after{animation:none !important;transition:none !important}'
  document.head.appendChild(style)
}
const roles: WwRoleInfo[] = [
  ['WEREWOLF', 'Werewolf', 'WEREWOLF', 'You and the other Werewolves win if no Werewolf is voted out.'],
  ['SEER', 'Seer', 'VILLAGE', 'Look at one player’s card, or two center cards.'],
  ['ROBBER', 'Robber', 'VILLAGE', 'Swap your card with another player’s and look at your new card.'],
  ['TROUBLEMAKER', 'Troublemaker', 'VILLAGE', 'Swap the cards of two other players.'],
  ['INSOMNIAC', 'Insomniac', 'VILLAGE', 'Look at your own card at the end of the night.'],
  ['DRUNK', 'Drunk', 'VILLAGE', 'Swap your card with a center card without looking.'],
  ['TANNER', 'Tanner', 'TANNER', 'You win only if you are voted out.'],
  ['VILLAGER', 'Villager', 'VILLAGE', 'Find a Werewolf and vote it out.'],
].map(([id, name, side, text], index) => ({ id, name, text, side, nightOrder: index, actsAtNight: index < 6, maxCount: 2 }) as WwRoleInfo)

const manyPlayers = has('many')
const wwSeats = bigN ? allIds.slice(0, bigN) : manyPlayers ? ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i'] : ['a', 'b', 'c', 'd']
const wwNames: Record<string, string> = Object.fromEntries(allIds.map((id, i) => [id, allNames[i]]))
const wwPhase = has('reveal') ? 'REVEALED' : has('vote') ? 'VOTE' : has('day') ? 'DISCUSSION' : 'NIGHT'
const ww: WerewolfView = {
  phase: wwPhase,
  roundNumber: 1,
  activeSeatIds: wwSeats,
  seatNames: wwNames,
  roleCatalog: roles,
  deckRoles: [],
  centerCount: 3,
  nightStep: 'SEER',
  role: 'SEER',
  notes: has('day') || has('vote') ? [{ kind: 'SAW_ROLE', seatId: 'b', role: 'WEREWOLF' }, { kind: 'SWAPPED_TWO', seatId: 'c', otherSeatId: 'd' }] : [],
  review: has('wwreview') ? [{ kind: 'SAW_ROLE', seatId: 'b', role: 'WEREWOLF' }] : [],
  waitingOn: has('wwwait') ? ['b'] : [],
  timeline: has('reveal')
    ? (() => {
        const lay = (r: string[]) => wwSeats.map((id, i) => ({ seatId: id, role: (r[i] ?? 'VILLAGER') as WwRoleInfo['id'] }))
        const c0 = ['VILLAGER', 'WEREWOLF', 'TROUBLEMAKER'] as WwRoleInfo['id'][]
        const L0 = ['SEER', 'WEREWOLF', 'TROUBLEMAKER', 'ROBBER']
        const L1 = ['SEER', 'ROBBER', 'TROUBLEMAKER', 'WEREWOLF']
        const L3 = ['TROUBLEMAKER', 'ROBBER', 'SEER', 'WEREWOLF']
        return [
          { kind: 'DEALT', targets: [], seen: [], cards: lay(L0), center: c0 },
          { kind: 'WEREWOLVES', role: 'WEREWOLF', targets: [{ id: 'b', label: '' }], seen: [], cards: lay(L0), center: c0 },
          { kind: 'LOOKED', seatId: 'a', role: 'SEER', targets: [{ id: 'b', label: '' }], seen: ['WEREWOLF'], cards: lay(L0), center: c0 },
          { kind: 'ROBBED', seatId: 'd', role: 'ROBBER', targets: [{ id: 'b', label: '' }], seen: ['WEREWOLF'], cards: lay(L1), center: c0 },
          { kind: 'SWAPPED_TWO', seatId: 'c', role: 'TROUBLEMAKER', targets: [{ id: 'a', label: '' }, { id: 'c', label: '' }], seen: [], cards: lay(L3), center: c0 },
        ] as WerewolfView['timeline']
      })()
    : [],
  pendingAction: has('nightact')
    ? {
        allowSkip: false,
        skipLabel: '',
        modes: [
          { kind: 'INSPECT_ONE', label: 'A player', prompt: 'Whose card do you want to look at?', hint: 'Pick one player.', targets: wwSeats.filter((id) => id !== 'a').map((id) => ({ id, label: wwNames[id] })), choose: 1, submitLabel: 'Look', invalidMessage: '' },
          { kind: 'INSPECT_TWO_CENTER', label: 'Two center cards', prompt: 'Which two center cards?', hint: 'Pick two.', targets: [1, 2, 3].map((n) => ({ id: `c${n}`, label: `Center ${n}` })), choose: 2, submitLabel: 'Look', invalidMessage: '' },
        ],
      }
    : null,
  votedSeatIds: has('vote') ? ['b', 'c'] : [],
  myVoteTargetId: has('vote') ? 'b' : null,
  votes: has('reveal') ? wwSeats.map((id) => ({ voterSeatId: id, targetSeatId: id === 'b' ? 'c' : 'b' })) : [],
  finalRoles: has('reveal') ? wwSeats.map((id, index) => ({ seatId: id, role: (['SEER', 'WEREWOLF', 'VILLAGER', 'ROBBER', 'DRUNK', 'TANNER', 'VILLAGER', 'INSOMNIAC', 'VILLAGER'][index] ?? 'VILLAGER') as WwRoleInfo['id'] })) : [],
  finalCenterRoles: has('reveal') ? ['VILLAGER', 'WEREWOLF', 'TROUBLEMAKER'] : [],
  winningSide: has('reveal') ? 'VILLAGE' : null,
  winnerSeatIds: has('reveal') ? ['a', 'c'] : [],
  eliminatedSeatId: has('reveal') ? 'b' : null,
  outcomeTitle: has('reveal') ? 'The village wins!' : null,
  outcomeDetail: has('reveal') ? 'A Werewolf was voted out.' : null,
}

const isSn = has('sn') || has('snpick') || has('snwait') || has('snreveal')
const gameId: GameId = isSn ? 'SECRET_NUMBER' : has('ww') || has('night') || has('nightact') || has('day') || has('vote') || has('reveal') ? 'WEREWOLF' : 'LOVE_LETTER'
const gamesList = [
  { id: 'SECRET_NUMBER' as const, name: 'Secret Number' },
  { id: 'LOVE_LETTER' as const, name: 'Love Letter' },
  { id: 'WEREWOLF' as const, name: 'Werewolf' },
]
const isWw = gameId === 'WEREWOLF'
const skinName = isWw ? 'night' : isSn ? 'plum' : 'walnut'
document.documentElement.dataset.skin = skinName

function Preview() {
  if (has('join')) {
    return <JoinScreen roomId="4F2K" name="" avatar="c3-rocket" onAvatar={() => {}} connecting={false} error={has('error') ? 'That room is full.' : null} onName={() => {}} onJoin={() => {}} />
  }
  const shell = (children: React.ReactNode) => (
    <TableShell skin={skinName} title={isWw ? 'Werewolf' : isSn ? 'Secret Number' : 'Love Letter'} roomId="4F2K" youAreHost={!has('guest')} onOpen={() => {}} onOpenInfo={() => {}} onLeave={() => {}}>
      {children}
    </TableShell>
  )
  if (has('lobby')) {
    return shell(
      <Lobby
        roomId="4F2K"
        game={isWw ? 'WEREWOLF' : 'LOVE_LETTER'}
        games={gamesList}
        players={players.concat(manyPlayers ? [{ seatId: 'e', name: 'Noor' }, { seatId: 'f', name: 'Jonas' }, { seatId: 'g', name: 'Lea' }] : [])}
        seatId="a"
        youAreHost={!has('guest')}
        canSwitchGame
        canStart={!has('wait')}
        startLabel="Start match"
        startHint={has('wait') ? 'At least 2 players must be connected to start.' : ''}
        shareLabel=""
        onSelectGame={() => {}}
        onStart={() => {}}
        onShare={() => {}}
        onCopyLink={async () => true}
        onHowToPlay={() => {}}
      />,
    )
  }
  if (has('rules') || has('how') || has('scores') || has('hostsheet') || has('settings') || has('deck')) {
    const games = gamesList.map((g) => ({ ...g, minPlayers: 1, maxPlayers: 10 })) as never
    const noop = () => {}
    const sheet = has('scores') ? (
      <ScoresDrawer
        games={games}
        scoreboard={{ entries: [
          { playerId: 'p1', name: 'Maya', wins: { LOVE_LETTER: 3, SECRET_NUMBER: 1 } },
          { playerId: 'p2', name: 'Theo', wins: { LOVE_LETTER: 2 } },
          { playerId: 'p3', name: 'Priya', wins: { LOVE_LETTER: 2, SECRET_NUMBER: 2 } },
        ] } as never}
        currentGame="LOVE_LETTER"
        players={players}
        canReset
        onResetScores={noop}
        onClose={noop}
      />
    ) : has('hostsheet') ? (
      <PlayersDrawer
        players={players}
        seatId="a"
        myName="Maya"
        canAct
        youAreHost
        kickDisabled={false}
        kickDisabledReason=""
        shareLabel="Share link"
        avatar="c1-tree"
        onAvatar={noop}
        onShare={noop}
        onRename={noop}
        onKick={noop}
        onLeave={noop}
        onClose={noop}
      />
    ) : has('deck') ? (
      <DeckDrawer ww={ww} playerCount={players.length} onSetDeck={noop} onResetDeck={noop} onStart={noop} onClose={noop} />
    ) : has('settings') ? (
      <SettingsDrawer alertsEnabled reduceMotion={false} onToggleAlerts={noop} onToggleReduceMotion={noop} onClose={noop} />
    ) : (
      <InfoDrawer
        game={gameId}
        roleCatalog={ww.roleCatalog}
        cardCatalog={catalog}
        tab={has('how') ? 'how' : 'rules'}
        onTabChange={noop}
        onClose={noop}
      />
    )
    // Drawers render beside the table, as in the real app, not inside it.
    return (
      <>
        {shell(<div />)}
        {sheet}
      </>
    )
  }
  if (isSn) {
    const revealed = has('snreveal')
    const guessers = has('snpick') ? [] : ['b', 'c']
    return shell(
      <SecretNumberGame
        roundState={revealed ? 'REVEALED' : 'GUESSING'}
        seatId="a"
        players={players}
        guessedSeatIds={revealed ? ['a', 'b', 'c', 'd'] : has('snwait') ? ['a', ...guessers] : guessers}
        target={revealed ? 42 : null}
        guesses={revealed ? [{ seatId: 'a', name: 'Maya', value: 50 }, { seatId: 'b', name: 'Theo', value: 38 }, { seatId: 'c', name: 'Priya', value: 71 }, { seatId: 'd', name: 'Sam', value: 44 }] : []}
        winnerSeatId={revealed ? 'd' : null}
        youAreHost={!has('guest')}
        onGuess={() => {}}
        onReveal={() => {}}
        onNewRound={() => {}}
      />,
    )
  }
  if (isWw) {
    return shell(
      <WerewolfGame
        view={ww}
        seatId="a"
        players={wwSeats.map((id) => ({ seatId: id, name: wwNames[id] }) as PlayerView)}
        youAreHost={!has('guest')}
        onStartVote={() => {}}
        onFinishVote={() => {}}
        onNewMatch={() => {}}
        onAction={(targets) => console.log('action', targets)}
        onVote={(target) => console.log('vote', target)}
        onContinue={(seats) => console.log('continue', seats)}
      />,
    )
  }
  return shell(
    <LoveLetterGame
      view={base}
      seatId={has('watch') ? 'z' : 'a'}
      players={players}
      onPlay={(card, target, guess) => console.log('play', card, target, guess)}
      youAreHost
      onNextRound={() => {}}
      onNewMatch={() => {}}
    />,
  )
}

document.documentElement.classList.add('table-mode')
const root = createRoot(document.getElementById('root')!)
flushSync(() =>
  root.render(
    <StrictMode>
      <AvatarsContext.Provider value={{ a: 'c1-tree', b: 'c2-star', c: 'c4-rocket' }}>
        <Preview />
      </AvatarsContext.Provider>
    </StrictMode>,
  ),
)

// Drive the UI synchronously so a screenshot taken at load already shows the state.
const click = (selector: string, index = 0) => {
  const el = document.querySelectorAll<HTMLElement>(selector)[index]
  el?.click()
  flushSync(() => {})
  return !!el
}
const log: string[] = []
const step = (selector: string, index = 0) => log.push(`${selector}[${index}]=${click(selector, index)}`)
if (has('sel') || has('target') || has('guess')) step('.tb-hand-card')
if (has('target') || has('guess')) step('.tb-opp.targetable')
if (has('guess')) step('.tb-chip', 3)
if (has('menu')) step('[aria-label="Menu"]')
if (has('pile')) step('.tb-pile')
if (has('debug')) {
  const pre = document.createElement('pre')
  pre.style.cssText = 'position:fixed;left:0;bottom:0;z-index:99;color:#0f0;background:#000;font:10px monospace;margin:0'
  pre.textContent = log.join('\n')
  document.body.appendChild(pre)
}
