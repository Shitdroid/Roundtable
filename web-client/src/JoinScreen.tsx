import BrandMark from './BrandMark'
import { RoomCode } from './Lobby'

interface Props {
  roomId: string
  name: string
  connecting: boolean
  error: string | null
  onName: (name: string) => void
  onJoin: () => void
}

/** The first screen a guest sees: the room code and a name. */
export default function JoinScreen({ roomId, name, connecting, error, onName, onJoin }: Props) {
  return (
    <main className="table-app walnut tb-join" id="main-content">
      <div className="tb-join-inner">
        <BrandMark className="tb-join-mark" />
        <p className="tb-eyebrow-lt">Roundtable · local party games</p>
        <h1>You are invited</h1>
        <RoomCode code={roomId} />
        <form
          className="tb-join-form"
          onSubmit={(event) => {
            event.preventDefault()
            onJoin()
          }}
        >
          <label htmlFor="tb-name">Your name</label>
          <input
            id="tb-name"
            className="tb-input"
            value={name}
            maxLength={24}
            onChange={(event) => onName(event.target.value)}
            placeholder="e.g. Maya"
            autoComplete="off"
            autoCapitalize="words"
            enterKeyHint="go"
            disabled={connecting}
          />
          <button type="submit" className="tb-primary" disabled={!name.trim() || connecting}>
            {connecting ? 'Taking a seat…' : 'Take a seat'}
          </button>
          <p className="tb-hint">No account needed. Everyone in this room can see your name.</p>
        </form>
        {error ? (
          <p className="tb-warn" role="alert">
            {error}
          </p>
        ) : null}
      </div>
    </main>
  )
}
