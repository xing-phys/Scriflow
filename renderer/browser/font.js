// Runs in the extension's isolated content world. No local path, data URL,
// style element or font bytes are added to the document's serialized HTML.
const MAX_BYTES = 32 * 1024 * 1024;
const prose = ':is(body,article,main,section,aside,header,footer,nav,div,p,span,a,h1,h2,h3,h4,h5,h6,blockquote,li,dt,dd,th,td,figure,figcaption,label,strong,b,em,small,summary)';
const original = ':is(pre,code,kbd,samp,svg,math,mjx-container,.MathJax,.katex,.math,.mathjax,[role="img"],[aria-hidden="true"],[class*="icon" i],[class*="material-symbol" i],.fa,.fas,.far,.fab)';
// A CJK font often also contains Latin glyphs. Constrain each face at the
// character level so mixed sentences need neither DOM wrappers nor a lang tag.
const han = 'U+2E80-33FF,U+3400-9FFF,U+F900-FAFF,U+FE10-FE1F,U+FE30-FE4F,U+FF01-FF60,U+FFE0-FFEE,U+20000-323AF';
const latin = 'U+0000-2E7F,U+A000-F8FF,U+FB00-FE0F,U+FE20-FE2F,U+FE50-FF00,U+FF61-FFDF,U+FFEF-1FFFF,U+323B0-10FFFF';
const custom = id => /^font-[0-9a-f-]{36}$/.test(id);
const valid = id => ['site','serif','sans-serif'].includes(id) || custom(id);
let serial = 0, style = null, english = 'site', chinese = 'site';
const pending = new Map(), faces = new Map();

function apply() {
  if (!style && english === 'site' && chinese === 'site') return;
  if (!style) {
    style = new CSSStyleSheet();
    document.adoptedStyleSheets = [...document.adoptedStyleSheets, style];
  }
  const fonts = [];
  for (const [id, face] of faces) {
    if (id !== english && id !== chinese) {
      document.fonts.delete(face); faces.delete(id); continue;
    }
    const range = english === chinese ? 'U+0-10FFFF' : id === english ? latin : han;
    if (face.unicodeRange !== range) face.unicodeRange = range;
    document.fonts.add(face);
    fonts.push('"' + face.family + '"');
  }
  style.replaceSync(readingCss(english, chinese, fonts));
}

function readingCss(english, chinese, fonts) {
  const rule = (id, lang) => {
    const family = fonts.slice();
    if (id !== 'site' && !custom(id)) family.push(id);
    if (!family.length) return '';
    return prose + lang + ':not(' + original + ', ' + original + ' *) {font-family:' + family.join(',') + ' !important;}';
  };
  const zh = ':is(:lang(zh),:lang(cmn),:lang(yue))';
  return english === chinese ? rule(english, '') :
    rule(english, ':not(' + zh + ')') + rule(chinese, zh);
}

export function retireFont() { pending.clear(); }

export async function fontMessage(owner, message) {
  const { id, offset, size, data } = message;
  if (message.type === 'font') {
    if (!valid(id) || !valid(message.chinese ?? id)) return;
    english = id;
    chinese = message.chinese ?? id;
    retireFont();
    apply();
    for (const key of new Set([english, chinese])) {
      if (!custom(key) || faces.has(key)) continue;
      pending.set(key, { owner, offset: 0 });
      owner.postMessage({ type: 'font-read', id: key, offset: 0 });
    }
    return;
  }
  const job = pending.get(id);
  if (!job || job.owner !== owner || job.offset !== offset) return;
  try {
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
    const face = await new FontFace('ScriflowReading' + (++serial), job.bytes.buffer).load();
    if (pending.get(id) !== job) return;
    faces.set(id, face);
    apply();
    pending.delete(id);
  } catch {
    if (pending.get(id) !== job) return;
    pending.delete(id);
    faces.delete(id);
    apply();
    owner.postMessage({ type: 'font-error', id });
  }
}

// Saved HTML has page scripting disabled. The extension owns this tab and
// installs a user stylesheet in memory, leaving the saved file untouched.
export function offlineFonts(tab, reader, current) {
  const port = browser.runtime.connectNative('scriflow_offline');
  let job, installed = '', applying = Promise.resolve();
  const options = code => ({ code, cssOrigin: 'user', allFrames: false });
  function publish(request) {
    applying = applying.then(async () => {
      if (request !== job || !current()) return;
      if (installed) await browser.tabs.removeCSS(tab, options(installed));
      installed = '';
      const fonts = [];
      let css = '';
      for (const [id, parts] of request.files) {
        const family = 'ScriflowReading' + fonts.length;
        const range = request.en === request.zh ? 'U+0-10FFFF' : id === request.en ? latin : han;
        css += '@font-face{font-family:' + family + ';unicode-range:' + range
          + ';src:url(data:font/ttf;base64,' + parts.join('') + ')}';
        fonts.push(family);
      }
      request.files.clear();
      css += readingCss(request.en, request.zh, fonts);
      if (css && current() && request === job) {
        await browser.tabs.insertCSS(tab, options(css));
        installed = css;
      }
    }).catch(() => { if (current()) port.postMessage({ type: 'font-error' }); });
  }
  port.onDisconnect.addListener(() => { job = null; installed = ''; });
  port.onMessage.addListener(message => {
    if (!current()) return;
    const { type, id, chinese, offset, data, size } = message;
    if (type === 'font' && valid(id) && valid(chinese)) {
      job = { en: id, zh: chinese, files: new Map(), offset: 0 };
      for (const key of [id, chinese]) if (custom(key)) job.files.set(key, []);
      job.queue = [...job.files.keys()];
    } else if (type === 'font-data' && job && id === job.queue[0] && offset === job.offset) {
      if (!size || size > MAX_BYTES || !data || data.length > 262144 || !/^[A-Za-z0-9+/]+=*$/.test(data)) {
        job = null; port.postMessage({ type: 'font-error' }); return;
      }
      job.files.get(id).push(data);
      job.offset += atob(data).length;
      if (job.offset >= size) { job.queue.shift(); job.offset = 0; }
    } else return;
    if (job.queue.length) port.postMessage({ type: 'font-read', id: job.queue[0], offset: job.offset });
    else publish(job);
  });
  port.postMessage({ reader });
}
