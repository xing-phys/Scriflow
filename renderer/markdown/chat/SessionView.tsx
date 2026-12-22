// Adapted from DeepSeek chat-demo v0.1.4, components/session/SessionView (MIT).
import type { CSSProperties } from 'react'
import { ChatInput } from './ChatInput'
import { IconCloseOutline16 } from './icons'
import { MessageList } from './MessageList'
import type { Dispatch, Session, Turn } from './types'

export function SessionView({ session, turns, dispatch }: {
  session: Session; turns: Turn[]; dispatch: Dispatch
}) {
  return <main className="session-view" style={{
    '--chat-size': `${session.textSize}px`,
    '--chat-attachment-height': `${session.attachmentHeight}px`,
  } as CSSProperties}>
    <MessageList session={session} turns={turns} dispatch={dispatch} />
    <footer className="session-footer">
      {session.context && <button className="context-meter" type="button"
        aria-label="Chat context and compaction" disabled={!session.ready}
        onClick={() => dispatch({ action: 'context', pathRevision: session.pathRevision, modelRevision: session.modelRevision })}>
        <span>Context ≈ {session.context.limit > 0
          ? Math.ceil(100 * session.context.used / session.context.limit) + '%'
          : session.context.used.toLocaleString() + ' tokens'}{session.context.summarized > 0 && ' · compacted'}</span>
        {session.context.limit > 0 && <span>{session.context.used.toLocaleString()} / {session.context.limit.toLocaleString()}</span>}
        <span aria-hidden="true">›</span>
      </button>}
      {session.status && <div className="session-status">
        <div role="status">{session.status}</div>
        {session.toolBusy && session.voice !== 'transcribing' && <button className="icon-button"
          type="button" title="Cancel action" aria-label="Cancel action"
          onClick={() => dispatch({ action: 'cancel-tool' })}><IconCloseOutline16 /></button>}
      </div>}
      <ChatInput session={session} dispatch={dispatch} />
    </footer>
  </main>
}
