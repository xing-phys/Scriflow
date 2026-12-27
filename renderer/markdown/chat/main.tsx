import { createRoot } from 'react-dom/client'
import { SessionView } from './SessionView'
import type { Dispatch, Session, Turn } from './types'
import './theme.css'

// Native owns the only conversation and provider state. The page receives
// presentation data and sends semantic actions over a port scoped to this view.
const root = createRoot(document.getElementById('chat-root')!)
const turns = new Map<number, Turn>()
let port: MessagePort | undefined

const dispatch: Dispatch = action => port?.postMessage(JSON.stringify(action))

let selected = false
function showKeyboard(field: EventTarget | null) {
  if (!(field instanceof HTMLTextAreaElement) || field.readOnly || field.disabled) return
  const { left, top, right, bottom } = field.getBoundingClientRect()
  selected = field.selectionStart !== field.selectionEnd
  dispatch({ action: 'keyboard', keyboardBounds: [left, top, right, bottom], viewportWidth: window.innerWidth,
    selected, composer: Boolean(field.closest('.composer')) })
}

// A long press can select in an already focused editor without a click.
function selectionChanged() {
  const field = document.activeElement
  if (!(field instanceof HTMLTextAreaElement) || field.readOnly || field.disabled) return
  if (selected === (field.selectionStart !== field.selectionEnd)) return
  if (!selected) showKeyboard(field)
  else {
    selected = false
    dispatch({ action: 'selectionCleared' })
  }
}
document.addEventListener('selectionchange', selectionChanged)
document.addEventListener('select', selectionChanged)
document.addEventListener('input', selectionChanged)
document.addEventListener('focusin', event => showKeyboard(event.target))
// Some WebViews turn a stationary finger or pen hold into a plain caret click.
// Keep the platform range when it supplied one. Otherwise expand that caret.
let press: PointerEvent | undefined
document.addEventListener('pointerdown', event => {
  press = event.isPrimary && event.target instanceof HTMLTextAreaElement ? event : undefined
})
document.addEventListener('pointercancel', () => { press = undefined })
document.addEventListener('pointermove', event => {
  if (press && Math.hypot(event.clientX - press.clientX, event.clientY - press.clientY) > 10) press = undefined
})
document.addEventListener('click', event => {
  const field = event.target
  const down = press
  press = undefined
  if (down && down.target === field && event.timeStamp - down.timeStamp >= 500
      && field instanceof HTMLTextAreaElement && !field.readOnly && !field.disabled
      && field.selectionStart === field.selectionEnd && field.value) {
    const text = field.value
    const at = Math.min(field.selectionStart, text.length - 1)
    const index = at && /\s/.test(text[at]) ? at - 1 : at
    if (typeof Intl.Segmenter === 'function') {
      const word = new Intl.Segmenter(undefined, { granularity: 'word' }).segment(text).containing(index)
      if (word) field.setSelectionRange(word.index, word.index + word.segment.length)
    } else {
      const words = /[\p{L}\p{M}\p{N}_]+|./gu
      let word
      while ((word = words.exec(text)) && words.lastIndex <= index) { /* advance to caret */ }
      if (word) field.setSelectionRange(word.index, words.lastIndex)
    }
  }
  showKeyboard(field)
})
document.addEventListener('focusout', event => {
  if (event.target instanceof HTMLTextAreaElement) dispatch({ action: 'keyboard' })
})

window.addEventListener('message', event => {
  if (event.data !== 'scriflow-chat' || event.ports.length !== 1 || port) return
  port = event.ports[0]
  port.onmessage = packet => {
    const update = JSON.parse(packet.data) as
      { turn: Turn } | { state: Session } | { focus: boolean }
    if ('turn' in update) {
      turns.set(update.turn.id, update.turn)
    } else if ('state' in update) {
      const session = update.state
      const visible = session.ids.map(id => turns.get(id)).filter((turn): turn is Turn => !!turn)
      const active = new Set(session.ids)
      for (const id of turns.keys()) if (!active.has(id)) turns.delete(id)
      root.render(<SessionView session={session} turns={visible} dispatch={dispatch} />)
    } else {
      const editor = document.querySelector<HTMLTextAreaElement>('.composer textarea')
      if (update.focus && editor) {
        editor.focus({ preventScroll: true })
        showKeyboard(editor)
      }
      else if (document.activeElement instanceof HTMLElement) document.activeElement.blur()
    }
  }
  dispatch({ action: 'ready' })
})
