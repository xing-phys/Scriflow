// Adapted from DeepSeek chat-demo v0.1.4, components/messages and services/chat/branches (MIT).
import { memo, useEffect, useLayoutEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import {
  IconChevronRightOutline14, IconCopyOutline16, IconEditOutline16, IconPlayMediaOutline16,
  IconRefreshOutline16, IconStopFill16,
} from './icons'
import type { Branch, Dispatch, Session, Turn } from './types'

type Version = { id: number; branch: number }

// A user or assistant turn's other versions are the children of the same
// preceding turn. The IDs stay ordered during streaming and branch navigation.
function messageVersions(ids: number[], branches: Branch[], index: number): Version[] {
  const versions = new Map<number, Version>([[ids[index], { id: ids[index], branch: -1 }]])
  branches.forEach(({ ids: alternate }, branch) => {
    const id = alternate[index]
    if (id !== undefined && id !== ids[index] && (index === 0 || alternate[index - 1] === ids[index - 1])) {
      versions.set(id, { id, branch })
    }
  })
  return [...versions.values()].sort((a, b) => a.id - b.id)
}

export function MessageList({ session, turns, dispatch }: {
  session: Session; turns: Turn[]; dispatch: Dispatch
}) {
  const scroll = useRef<HTMLDivElement>(null)
  const column = useRef<HTMLDivElement>(null)
  const sticky = useRef(true)
  const restore = useRef<{ index: number; top: number } | null>(null)
  const follow = () => {
    if (sticky.current && scroll.current) scroll.current.scrollTop = scroll.current.scrollHeight
  }
  useLayoutEffect(() => {
    const list = scroll.current
    if (restore.current && list) {
      const { index, top } = restore.current
      const marker = column.current?.querySelector(`[data-turn-index="${index}"]`)
      if (marker) list.scrollTop += marker.getBoundingClientRect().top - top
      restore.current = null
    } else follow()
  }, [session.pathRevision, session.stream, session.sendMode])
  useEffect(() => {
    const observer = new ResizeObserver(follow)
    if (column.current) observer.observe(column.current)
    if (scroll.current) observer.observe(scroll.current)
    return () => observer.disconnect()
  }, [])

  const action: Dispatch = request => dispatch({ ...request, pathRevision: session.pathRevision })
  return <div className="message-scroll" ref={scroll} aria-label="AI chat messages"
    onScroll={event => {
      const list = event.currentTarget
      sticky.current = list.scrollHeight - list.scrollTop - list.clientHeight < 40
    }}>
    <div className="message-column" ref={column}>
      {turns.length === 0 && <div className="welcome">
        <h1>What can I help with?</h1>
      </div>}
      {turns.map((turn, index) => {
        const versions = messageVersions(session.ids, session.branches, index)
        const switcher = <BranchSwitcher versions={versions} active={turn.id} enabled={session.ready}
          select={(branch, node) => {
            const marker = node.closest('[data-turn-index]')
            if (marker) restore.current = { index, top: marker.getBoundingClientRect().top }
            action({ action: 'switch-branch', index: branch })
          }} />
        return <article key={turn.id} className={`message ${turn.role}`} data-turn-index={index}>
          {turn.role === 'user'
            ? <UserMessage turn={turn} index={index} session={session} dispatch={action} switcher={switcher} />
            : <AssistantMessage turn={turn} index={index} session={session} dispatch={action} switcher={switcher} />}
        </article>
      })}
      {(session.sendMode === 'stop' || session.stream || session.streamEvidence) && <article className="message assistant">
        <div className="message-origin">{session.provider} · {session.model}</div>
        {session.stream ? <Markdown content={session.stream} streaming={session.sendMode === 'stop'} />
          : session.sendMode === 'stop' && !session.status && <p className="generating">Generating…</p>}
        {session.streamEvidence && <Evidence text={session.streamEvidence} label="Web search activity" />}
      </article>}
    </div>
  </div>
}

type MessageProps = {
  turn: Turn
  index: number
  session: Session
  dispatch: Dispatch
  switcher: ReactNode
}

function UserMessage({ turn, index, session, dispatch, switcher }: MessageProps) {
  const [editing, setEditing] = useState(false)
  const [draft, setDraft] = useState(turn.content)
  const canEdit = session.ready && Boolean(draft.trim() || turn.files.length || turn.evidence)
  return <>
    {turn.files.length > 0 && <div className="message-files">
      {turn.files.map(file => <figure key={file.id}>
        {file.image && <img alt={file.name} src={`chat-attachment/${file.id}.png`} />}
        <figcaption>{!file.image && <span className="pdf-mark">{file.document ? 'File' : 'PDF'}</span>}{file.name}</figcaption>
      </figure>)}
    </div>}
    {turn.origin && <div className="message-origin">{turn.origin}</div>}
    {editing ? <form className="edit-question" onSubmit={event => {
      event.preventDefault()
      if (canEdit) {
        dispatch({ action: 'edit', index, text: draft })
        setEditing(false)
      }
    }}>
      <textarea autoFocus aria-label="Edit question" rows={3} value={draft} maxLength={128 * 1024} inputMode="none"
        onChange={event => setDraft(event.target.value)} />
      <div className="turn-actions">
        <button type="button" onClick={() => setEditing(false)}>Cancel</button>
        <button type="submit" disabled={!canEdit}>Send edit</button>
      </div>
    </form> : <>
      <div className="user-bubble">{turn.content}</div>
      {turn.evidence && <Evidence text={turn.evidence} />}
      <div className="turn-actions">
        <IconAction label="Copy question" run={() => dispatch({ action: 'copy', index })}><IconCopyOutline16 /></IconAction>
        <IconAction label="Edit question" disabled={!session.ready}
          run={() => { setDraft(turn.content); setEditing(true) }}><IconEditOutline16 /></IconAction>
        {switcher}
      </div>
    </>}
  </>
}

function TokenUsage({ usage }: { usage: NonNullable<Turn['usage']> }) {
  const { input, output, cached, written } = usage
  const rate = input > 0 && cached >= 0 ? Math.round(1000 * cached / input) / 10 : null
  const counters = [
    ['Input', input], ['Output', output], ['Cache read', cached], ['Cache write', written],
  ] as const
  return <details className="token-usage">
    <summary>Tokens{rate !== null && ` · ${rate === 0 && cached > 0 ? '<0.1' : rate}% cached`}</summary>
    <div>{counters.filter(([, count]) => count >= 0)
      .map(([label, count]) => `${label} ${count.toLocaleString()}`).join(' · ')}</div>
  </details>
}

function AssistantMessage({ turn, index, session, dispatch, switcher }: MessageProps) {
  const speaking = session.speaking === index
  const speechLabel = speaking ? 'Stop audio' : !session.chatGpt ? 'Read aloud'
    : session.onlineTools ? 'Read aloud with DeepSeek' : 'Set up DeepSeek read aloud'
  return <>
    <div className="message-origin">{turn.origin || 'AI'}</div>
    <Markdown content={turn.content} />
    {turn.evidence && <Evidence text={turn.evidence} label="Web sources" />}
    <div className="turn-actions">
      {switcher}
      <IconAction label="Copy reply" run={() => dispatch({ action: 'copy', index })}><IconCopyOutline16 /></IconAction>
      {(session.chatGpt || session.onlineTools) && <IconAction label={speechLabel}
        disabled={!session.ready && !speaking} run={() => dispatch({ action: 'speak', index })}>
        {speaking ? <IconStopFill16 /> : <IconPlayMediaOutline16 />}
      </IconAction>}
      <IconAction label="Regenerate reply" disabled={!session.ready}
        run={() => dispatch({ action: 'regenerate', index })}><IconRefreshOutline16 /></IconAction>
      {session.hasCurrentNote && <button className="add-to-note" type="button" disabled={!session.ready}
        aria-label="Add to note" onClick={() => dispatch({ action: 'add-to-note', index })}>Add to note</button>}
      {turn.usage && <TokenUsage usage={turn.usage} />}
    </div>
  </>
}

function BranchSwitcher({ versions, active, enabled, select }: {
  versions: Version[]; active: number; enabled: boolean; select: (branch: number, node: HTMLElement) => void
}) {
  if (versions.length < 2) return null
  const current = versions.findIndex(version => version.id === active)
  return <div className="branch-switcher" aria-label="Message versions">
    <button className="icon-button previous" type="button" title="Previous version" aria-label="Previous version"
      disabled={!enabled || current === 0} onClick={event => select(versions[current - 1].branch, event.currentTarget)}>
      <IconChevronRightOutline14 />
    </button>
    <span>{current + 1} / {versions.length}</span>
    <button className="icon-button" type="button" title="Next version" aria-label="Next version"
      disabled={!enabled || current === versions.length - 1}
      onClick={event => select(versions[current + 1].branch, event.currentTarget)}><IconChevronRightOutline14 /></button>
  </div>
}

function IconAction({ label, run, disabled, children }: {
  label: string; run: () => void; disabled?: boolean; children: ReactNode
}) {
  return <button className="icon-button" type="button" title={label} aria-label={label}
    onClick={run} disabled={disabled}>{children}</button>
}

export function Evidence({ text, draft, label, remove }: { text: string; draft?: boolean; label?: string; remove?: () => void }) {
  return <details className={draft ? 'evidence draft-evidence' : 'evidence'}>
    <summary>{label ?? (draft ? 'Sources attached' : 'Tool results and sources')}</summary>
    <div className="source-text">
      {text.split('\n').map((line, index) => {
        const href = /^https:\/\/[^\s]+$/i.test(line) ? line : undefined
        return <div key={index}>{href ? <a href={href}>{line}</a> : line || '\u00a0'}</div>
      })}
    </div>
    {remove && <button type="button" onClick={remove}>Remove sources</button>}
  </details>
}

// Keep Scriflow's scientific Markdown engine and cache the DOM between
// changes to composer state, tool status and other messages.
const Markdown = memo(function Markdown({ content, streaming }: { content: string; streaming?: boolean }) {
  const body = useRef<HTMLDivElement>(null)
  const latest = useRef(content)
  const [partial, setPartial] = useState(content)
  latest.current = content
  useEffect(() => {
    if (!streaming) return
    // Merge token bursts before submitting work to the serialized MathJax renderer.
    const timer = setInterval(() => setPartial(latest.current), 450)
    return () => clearInterval(timer)
  }, [streaming])
  const shown = streaming ? partial : content
  useLayoutEffect(() => {
    const node = body.current
    if (!node) return
    const engine = window.ScriflowMarkdown
    if (engine) return engine.chatTurn(node, shown)
    node.textContent = shown
  }, [shown])
  return <div ref={body} className="assistant-content" />
})

declare global {
  interface Window {
    ScriflowMarkdown?: { chatTurn: (node: HTMLElement, source: string) => () => void }
  }
}
