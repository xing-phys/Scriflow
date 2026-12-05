// Adapted from DeepSeek chat-demo v0.1.4, components/session/SessionView (MIT).
import { useState } from 'react'
import type { CSSProperties } from 'react'
import { ChatInput } from './ChatInput'
import { IconChevronDownOutline14, IconCloseOutline16 } from './icons'
import { MessageList } from './MessageList'
import type { Dispatch, Session, Turn } from './types'

export function SessionView({ session, turns, dispatch }: {
  session: Session; turns: Turn[]; dispatch: Dispatch
}) {
  const [branches, setBranches] = useState(false)
  return <main className="session-view" style={{
    '--chat-size': `${session.textSize}px`,
    '--chat-attachment-height': `${session.attachmentHeight}px`,
    '--chat-top-inset': `${session.headerInset}px`,
  } as CSSProperties}>
    <header className="session-header">
      <div className="session-title" title={session.title}>{session.title}</div>
      {session.branches.length > 0 && <div className="branch-menu">
        <button className="branch-menu-button" type="button" aria-expanded={branches && session.ready}
          disabled={!session.ready} onClick={() => setBranches(value => !value)}>
          Branches <IconChevronDownOutline14 />
        </button>
        {branches && session.ready && <>
          <button type="button" className="dismiss-menu" aria-label="Dismiss branches"
            tabIndex={-1} onClick={() => setBranches(false)} />
          <div className="branch-options" aria-label="Conversation branches">
            {session.branches.map(({ title }, index) => <button type="button" key={index}
              onClick={() => {
                setBranches(false)
                dispatch({ action: 'switch-branch', index, pathRevision: session.pathRevision })
              }}>{title}</button>)}
          </div>
        </>}
      </div>}
    </header>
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
