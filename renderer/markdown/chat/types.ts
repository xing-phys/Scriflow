export type Draft = {
  revision: number
  text: string
  cursor: number
}

export type Attachment = {
  id: number
  name: string
  image: boolean
  document?: boolean
}

export type Turn = {
  id: number
  role: 'user' | 'assistant'
  content: string
  origin: string
  usage?: { input: number; output: number; cached: number; written: number }
  evidence: string
  files: Attachment[]
}

export type Branch = {
  ids: number[]
}

export type Effort = {
  levels: string[]
  selected: number
}

export type Session = {
  model: string
  modelRevision: number
  models?: { model: string; provider: string; selected: boolean }[]
  effort?: Effort
  provider: string
  context?: { used: number; limit: number; summarized: number }
  draft: Draft
  files: Attachment[]
  evidence: string
  ids: number[]
  branches: Branch[]
  pathRevision: number
  status: string
  stream: string
  streamEvidence: string
  webSearch: boolean
  chatGpt: boolean
  planActive: boolean
  sendMode: 'send' | 'stop' | 'retry' | 'save'
  ready: boolean
  drafting: boolean
  hasCurrentNote: boolean
  onlineTools: boolean
  nativeFiles: boolean
  toolBusy: boolean
  voice: 'idle' | 'recording' | 'transcribing'
  seconds: number
  levels: number[]
  speaking: number
  textSize: number
  attachmentHeight: number
}

export type Action = {
  action: string
  revision?: number
  text?: string
  start?: number
  end?: number
  index?: number
  modelRevision?: number
  pathRevision?: number
  focused?: boolean
  keyboardBounds?: number[]
  selected?: boolean
  composer?: boolean
  viewportWidth?: number
}

export type Dispatch = (action: Action) => void
