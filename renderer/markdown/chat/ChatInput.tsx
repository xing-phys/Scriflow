// Adapted from DeepSeek chat-demo v0.1.4, components/chatInput (MIT).
import { useLayoutEffect, useRef, useState } from 'react'
import {
  IconChevronDownOutline14, IconCloseOutline16, IconDataOutline16, IconGlobeLanguageOutline14,
  IconLinkOutline14, IconMicFill16, IconMicOutline16, IconPaperclipOutline16,
  IconRefreshOutline16, IconSendOutline16, IconStopFill16,
} from './icons'
import { Evidence } from './MessageList'
import type { Dispatch, Session } from './types'

export function ChatInput({ session, dispatch }: { session: Session; dispatch: Dispatch }) {
  const [draft, setDraft] = useState(session.draft.text)
  const [attachmentsOpen, setAttachmentsOpen] = useState(false)
  const editor = useRef<HTMLTextAreaElement>(null)
  const paperclip = useRef<HTMLButtonElement>(null)
  const { revision, text, cursor } = session.draft
  const recording = session.voice === 'recording'
  const { sendMode } = session
  const canSend = sendMode === 'stop' || (sendMode !== 'send'
    ? session.ready
    : session.drafting && Boolean(draft.trim() || session.files.length || session.evidence))

  // Host-originated changes include lasso text, dictation, branch selection and Send.
  // Updates to status and streamed replies never replace the local Android IME composition.
  useLayoutEffect(() => {
    setDraft(text)
    const field = editor.current
    if (field) {
      field.value = text
      field.setSelectionRange(cursor, cursor)
    }
  }, [revision, text, cursor])

  const withDraft = (action: string) => {
    const field = editor.current
    dispatch({ action, revision, text: field?.value ?? draft,
      start: field?.selectionStart, end: field?.selectionEnd })
  }
  const selectAttachment = (action: string) => {
    setAttachmentsOpen(false)
    withDraft(action)
  }
  const sendLabel = { send: 'Send message (Ctrl+Enter)', stop: 'Stop generating',
    retry: 'Retry last message', save: 'Retry saving chat' }[sendMode]

  return (
    <form className="composer" onSubmit={event => { event.preventDefault(); if (canSend) withDraft('send') }}>
      {session.files.length > 0 && <div className="draft-files" aria-label="Attachments">
        {session.files.map(file => <div className="draft-file" key={file.id}>
          {file.image && <img alt="" src={`chat-attachment/${file.id}.png`} />}
          {!file.image && <span className="pdf-mark" aria-hidden="true">PDF</span>}
          <span className="file-name" title={file.name}>{file.name}</span>
          <button type="button" className="icon-button remove-file" title={`Remove ${file.name}`}
            aria-label={`Remove ${file.name}`} disabled={!session.drafting}
            onClick={() => dispatch({ action: 'remove-file', index: file.id })}><IconCloseOutline16 /></button>
        </div>)}
      </div>}
      {session.evidence && <Evidence text={session.evidence} remove={session.drafting
        ? () => withDraft('remove-sources') : undefined} draft />}

      <div className="textarea-wrapper" onClick={() => { if (!recording) editor.current?.focus() }}>
        <textarea ref={editor} rows={2} className={recording ? 'recording-editor' : ''}
          aria-label="Message AI" placeholder="Message AI…" autoCapitalize="sentences" inputMode="none"
          maxLength={128 * 1024} disabled={!session.drafting && !recording}
          readOnly={recording} value={draft}
          onFocus={() => dispatch({ action: 'focus', focused: true })}
          onBlur={() => dispatch({ action: 'focus', focused: false })}
          onChange={event => {
            setDraft(event.target.value)
            withDraft('draft')
          }}
          onKeyDown={event => {
            if (event.key === 'Enter' && (event.ctrlKey || event.metaKey) && !event.nativeEvent.isComposing) {
              event.preventDefault()
              if (canSend) withDraft('send')
            }
          }}
        />
        {recording && <div className="spectrum" aria-label="Microphone level">
          {Array.from({ length: 20 }, (_, index) => <span key={index}
            style={{ height: `${2 + 22 * (session.levels[index] ?? 0)}px` }} />)}
          <time>{Math.floor(session.seconds / 60)}:{String(session.seconds % 60).padStart(2, '0')}</time>
        </div>}
        <div className="textarea-mirror" aria-hidden="true">{recording ? '\n' : `${draft}\n`}</div>
      </div>
      {session.chatGpt && <div className="chatgpt-plan">
        <span>{session.planActive ? 'Using ChatGPT plan' : 'ChatGPT plan offline'}</span>
        <span className="voice-provider">Voice via DeepSeek</span>
        <button type="button" onClick={() => dispatch({ action: 'manage-usage' })}>Manage usage</button>
      </div>}
      <div className={`composer-actions${session.effort ? ' has-effort' : ''}`}>
        <div className="composer-choices">
          <button className="model-picker" type="button" disabled={!session.ready}
            title={`${session.provider} · ${session.model}`}
            aria-label={`Choose model, ${session.model}, ${session.provider}`}
            onClick={() => withDraft('model')}>
            <span>{session.model || 'Choose model'}</span><IconChevronDownOutline14 />
          </button>
          {session.effort && <button type="button" className="effort-picker" disabled={!session.ready}
            title="Reasoning effort" aria-label={`Reasoning effort, ${session.effort}`} aria-haspopup="dialog"
            onClick={() => withDraft('effort')}>
            <span>Effort · {session.effort}</span><IconChevronDownOutline14 />
          </button>}
        </div>
        <div className="composer-right">
          {(session.chatGpt ? session.planActive : session.onlineTools) &&
            <button className="icon-button search-toggle" type="button" title={session.chatGpt ? 'ChatGPT web search' : 'Web search'}
              aria-label={session.chatGpt ? 'ChatGPT web search' : 'Web search'} aria-pressed={session.webSearch}
              disabled={!session.ready} onClick={() => withDraft('toggle-search')}>
              <IconGlobeLanguageOutline14 />
            </button>}
          {(session.chatGpt || session.onlineTools) &&
            <VoiceButton session={session} dispatch={dispatch} dictate={() => withDraft('dictate')} />}
          <div className="attachment-menu">
            <button className="icon-button" ref={paperclip} type="button" title="Add attachments"
              aria-label="Add attachments" aria-expanded={attachmentsOpen && session.drafting}
              disabled={!session.drafting} onClick={() => setAttachmentsOpen(open => !open)}>
              <IconPaperclipOutline16 />
            </button>
            {attachmentsOpen && session.drafting && <>
              <button type="button" className="dismiss-menu" aria-label="Dismiss attachment options"
                tabIndex={-1} onClick={() => setAttachmentsOpen(false)} />
              <div className="attachment-options" role="group" aria-label="Attachment options"
                onKeyDown={event => {
                  if (event.key === 'Escape') {
                    setAttachmentsOpen(false)
                    paperclip.current?.focus()
                  }
                }}>
                <button type="button" onClick={() => selectAttachment('attach-notebook')}>
                  <IconDataOutline16 />Attach a notebook
                </button>
                {session.onlineTools && <>
                  <button type="button" onClick={() => selectAttachment('read-file')}>
                    <IconPaperclipOutline16 />Read a file
                  </button>
                  <button type="button" onClick={() => selectAttachment('read-link')}>
                    <IconLinkOutline14 />Read a link
                  </button>
                  <button type="button" onClick={() => selectAttachment('search')}>
                    <IconGlobeLanguageOutline14 />Add web sources
                  </button>
                </>}
              </div>
            </>}
          </div>
          <button className="send-button" type="submit" title={sendLabel} aria-label={sendLabel}
            disabled={!canSend}>
            {sendMode === 'send' ? <IconSendOutline16 />
              : sendMode === 'stop' ? <IconStopFill16 /> : <IconRefreshOutline16 />}
          </button>
        </div>
      </div>
    </form>
  )
}

function VoiceButton({ session, dispatch, dictate }: {
  session: Session; dispatch: Dispatch; dictate: () => void
}) {
  const { voice } = session
  const label = voice === 'recording' ? 'Finish dictation'
    : voice === 'transcribing' ? 'Cancel transcription'
    : !session.chatGpt ? 'Dictate' : session.onlineTools ? 'Dictate with DeepSeek' : 'Set up DeepSeek dictation'
  return <button type="button" className={`icon-button voice-button voice-${voice}`}
    aria-label={label} title={label} aria-pressed={voice === 'recording'}
    disabled={voice === 'idle' && !session.drafting}
    onClick={() => voice === 'transcribing' ? dispatch({ action: 'cancel-tool' }) : dictate()}>
    {voice === 'recording' ? <IconMicFill16 />
      : voice === 'transcribing' ? <IconCloseOutline16 /> : <IconMicOutline16 />}
  </button>
}
