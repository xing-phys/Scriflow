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

function showKeyboard(field: EventTarget | null) {
  if (!(field instanceof HTMLTextAreaElement) || field.readOnly || field.disabled) return
  const { left, top, right, bottom } = field.getBoundingClientRect()
  dispatch({ action: 'keyboard', keyboardBounds: [left, top, right, bottom], viewportWidth: window.innerWidth })
}

document.addEventListener('focusin', event => showKeyboard(event.target))
document.addEventListener('click', event => showKeyboard(event.target))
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
