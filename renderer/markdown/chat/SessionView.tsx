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
      {session.status && <div className="session-status">
        <div role="status">{session.status}</div>
        {session.toolBusy && session.voice !== 'transcribing' && <button className="icon-button"
          type="button" title="Cancel DeepSeek tool" aria-label="Cancel DeepSeek tool"
          onClick={() => dispatch({ action: 'cancel-tool' })}><IconCloseOutline16 /></button>}
      </div>}
      <ChatInput session={session} dispatch={dispatch} />
    </footer>
  </main>
}
