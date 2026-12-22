import { useLayoutEffect, useRef, useState } from 'react'
import { IconChevronRightOutline14 } from './icons'
import type { Session } from './types'

function Checkmark() {
  return <svg aria-hidden="true" width="18" height="18" viewBox="0 0 18 18" fill="none">
    <path d="M2.7 10l4.2 4.1L15.4 3.8" stroke="currentColor" strokeWidth="1.8"
      strokeLinecap="round" strokeLinejoin="round" />
  </svg>
}

export function ModelPicker({ session, choose, closeModels }: {
  session: Session
  choose: (action: 'model' | 'select-model' | 'effort' | 'manage-usage', index?: number) => void
  closeModels: () => void
}) {
  const { model, provider, effort, models, ready } = session
  const [page, setPage] = useState<'effort' | 'models' | null>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const popup = useRef<HTMLDivElement>(null)
  const current = effort?.levels[effort.selected]
  const shortName = session.chatGpt ? model.replace(/^GPT-(?=\d)/i, '') : model
  const openModels = () => {
    setPage('models')
    choose('model')
  }
  const close = () => {
    if (page === 'models') closeModels()
    setPage(null)
    trigger.current?.focus({ preventScroll: true })
  }
  const back = () => {
    if (!effort || page !== 'models') return close()
    closeModels()
    setPage('effort')
  }

  useLayoutEffect(() => {
    if (!page) return
    if (!ready) { setPage(null); return }
    // Reveal the active item in a short pane without scrolling the conversation.
    const item = popup.current?.querySelector<HTMLButtonElement>('[aria-checked="true"]')
      ?? popup.current?.querySelector<HTMLButtonElement>('[role="menuitemradio"]')
    const target = item ?? trigger.current
    target?.focus({ preventScroll: true })
    item?.scrollIntoView({ block: 'nearest' })
  }, [page, ready, models?.length])

  return <div className="model-control" role="group" aria-label="Model options" onKeyDown={event => {
    if (!page) return
    if (event.key === 'Escape') { event.preventDefault(); back(); return }
    if (event.key === 'Tab') { close(); return }
    if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return
    event.preventDefault()
    const items = Array.from(popup.current!.querySelectorAll('button'))
    if (!items.length) return
    const active = items.indexOf(document.activeElement as HTMLButtonElement)
    const next = active < 0 ? (event.key === 'ArrowDown' ? 0 : items.length - 1)
      : (active + (event.key === 'ArrowDown' ? 1 : -1) + items.length) % items.length
    items[next].focus()
  }}>
    <button className="model-picker" type="button" ref={trigger} disabled={!ready}
      title={`${provider} · ${model}${current ? ' · ' + current : ''}`}
      aria-label={`Choose model, ${model}, ${provider}${current ? ', reasoning effort ' + current : ''}`}
      aria-haspopup="menu" aria-expanded={!!page} aria-controls={page ? 'model-menu' : undefined}
      onClick={() => page ? close() : effort ? setPage('effort') : openModels()}>
      <span className="model-name">{shortName || 'Choose model'}</span>
      {current && <span className="model-level">{current}</span>}
    </button>
    {page && ready && <>
      <button type="button" className="dismiss-menu" tabIndex={-1} aria-label="Dismiss model options" onClick={close} />
      <div ref={popup} id="model-menu" className="model-popup" role="menu" aria-label={page === 'effort' ? 'Intelligence' : 'Model'}>
        {page === 'effort' && effort ? <>
          <div className="picker-caption">Intelligence</div>
          <div className="picker-list" role="group" aria-label="Reasoning effort">
            {effort.levels.map((level, index) =>
              <button type="button" role="menuitemradio" key={level} aria-checked={effort.selected === index}
                onClick={() => {
                  close()
                  if (index !== effort.selected) choose('effort', index)
                }}>
                {level}{index === effort.selected && <Checkmark />}
              </button>)}
          </div>
          <button type="button" className="model-row" role="menuitem" aria-haspopup="menu" onClick={openModels}>
            <span>Model<small>{model}</small></span><IconChevronRightOutline14 />
          </button>
        </> : <>
          {effort ? <button type="button" className="picker-back" role="menuitem" onClick={back}>
            <IconChevronRightOutline14 />Model
          </button> : <div className="picker-caption">Model</div>}
          <div className="picker-list" role="group" aria-label="Saved models">
            {!models ? <div className="picker-caption">Loading models…</div>
              : !models.length ? <div className="picker-caption">Add models in Settings → AI providers.</div>
              : models.map((item, index) =>
                <button type="button" role="menuitemradio" key={index} aria-checked={item.selected}
                  onClick={() => {
                    choose('select-model', index)
                    close()
                  }}>
                  <span>{item.model}<small>{item.provider}</small></span>{item.selected && <Checkmark />}
                </button>)}
          </div>
          {session.chatGpt && <button type="button" role="menuitem" className="model-row" onClick={() => {
            close()
            choose('manage-usage')
          }}>
            <span>Manage usage{session.planActive && <small>Using ChatGPT plan</small>}</span>
            <IconChevronRightOutline14 />
          </button>}
        </>}
      </div>
    </>}
  </div>
}
