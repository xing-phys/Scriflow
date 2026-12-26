// Runs in the extension's isolated content world. No local path, data URL,
// style element or font bytes are added to the document's serialized HTML.
const MAX_BYTES = 32 * 1024 * 1024;
const prose = ':is(body,article,main,section,aside,header,footer,nav,div,p,span,a,h1,h2,h3,h4,h5,h6,blockquote,li,dt,dd,th,td,figure,figcaption,label,strong,b,em,small,summary)';
const original = ':is(pre,code,kbd,samp,svg,math,mjx-container,.MathJax,.katex,.math,.mathjax,[role="img"],[aria-hidden="true"],[class*="icon" i],[class*="material-symbol" i],.fa,.fas,.far,.fab)';
let style = null, face = null, pending = null, installed = 'site';

function apply(id, font = null) {
  if (installed === id) return;
  if (id === 'site') {
    if (style) style.replaceSync('');
  } else {
    if (!style) {
      const sheet = new CSSStyleSheet();
      document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
      style = sheet;
    }
    const family = font ? '"ScriflowReading", sans-serif' : id;
    style.replaceSync(`${prose}:not(${original}, ${original} *) { font-family: ${family} !important; }`);
  }
  if (face) document.fonts.delete(face);
  if (font) document.fonts.add(font);
  face = font;
  installed = id;
}

export function retireFont() { pending = null; }

export async function fontMessage(owner, message) {
  const { id, offset, size, data } = message;
  let job;
  try {
    if (message.type === 'font') {
      retireFont();
      if (id === installed) return;
      if (id === 'site' || id === 'serif' || id === 'sans-serif') { apply(id); return; }
      if (!/^font-[0-9a-f-]{36}$/.test(id)) return;
      pending = { id, owner, offset: 0 };
      owner.postMessage({ type: 'font-read', id, offset: 0 });
      return;
    }
    job = pending;
    if (!job || job.owner !== owner || job.id !== id || job.offset !== offset) return;
    if (!Number.isInteger(size) || size < 1 || size > MAX_BYTES || typeof data !== 'string' || data.length > 262144)
      throw Error('Invalid font size');
    job.bytes ??= new Uint8Array(size);
    const bytes = atob(data);
    if (!bytes.length || size !== job.bytes.length || offset + bytes.length > size) throw Error('Invalid font chunk');
    for (let i = 0; i < bytes.length; i++) job.bytes[offset + i] = bytes.charCodeAt(i);
    job.offset += bytes.length;
    if (job.offset < size) {
      owner.postMessage({ type: 'font-read', id, offset: job.offset });
      return;
    }
    const loaded = await new FontFace('ScriflowReading', job.bytes.buffer).load();
    if (pending !== job) return;
    apply(id, loaded);
    retireFont();
  } catch {
    if (job && pending !== job) return;
    retireFont();
    apply('site');
    owner.postMessage({ type: 'font-error', id });
  }
}
