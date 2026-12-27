import { captureDocument, pageStats } from './capture.js';
import { fontMessage, retireFont } from './font.js';
let port = null, active = null, hidden = false, retry = null, heartbeat = null, announcements = 0;
let retryDelay = 250;
let startupModuleFailure = false;
const visible = () => !hidden && document.visibilityState !== 'hidden';
const acknowledgements = new Map();
let paste = null;
function pasteImage(owner, { id, url, offset, data, last }) {
  // Never read the system clipboard here. Only accept bounded PNG data from
  // the app for the still-focused editable element on this document.
  const field = document.activeElement;
  if (!offset) paste = { id, field, bytes: '' };
  if (!paste || paste.id !== id) return;
  const editable = field?.isContentEditable ||
    field instanceof HTMLTextAreaElement && !field.disabled && !field.readOnly;
  if (!visible() || !document.hasFocus() || location.href !== url || field !== paste.field || !editable ||
      typeof data !== 'string' || !data.length || data.length > 262144 || offset !== paste.bytes.length ||
      offset + data.length > 1398104) {
    paste = null;
    owner.postMessage({ type: 'paste-result', id, canceled: true });
    return;
  }
  paste.bytes += data;
  if (!last) return;
  let handled = false;
  try {
    const bytes = Uint8Array.from(atob(paste.bytes), c => c.charCodeAt(0));
    if (bytes.length > 1048576 || bytes.length < 8 || bytes.slice(0, 8).join() !== '137,80,78,71,13,10,26,10') return;
    // Firefox creates its own empty DataTransfer even when given one in the initializer.
    const event = new ClipboardEvent('paste', {
      bubbles: true, cancelable: true, composed: true, clipboardData: new DataTransfer(),
    });
    event.clipboardData.items.add(new File([bytes], 'Scriflow.png', { type: 'image/png' }));
    if (event.clipboardData.files.length === 1) handled = !field.dispatchEvent(event);
  } catch { /* Let a native rich editor try instead. */ }
  finally {
    paste = null;
    if (port === owner) owner.postMessage({ type: 'paste-result', id, handled });
  }
}
const announce = () => {
  clearTimeout(heartbeat); heartbeat = null;
  if (!visible() || !port) return;
  try { port?.postMessage({ type: 'document', url: location.href, startupModuleFailure,
    readable: document.readyState !== 'loading' && !!document.body }); } catch { }
  // A few early announcements bridge native-event ordering without polling a
  // permanently loading page for the rest of the reading session.
  if (document.readyState !== 'complete' && announcements++ < 20) heartbeat = setTimeout(announce, 500);
};
function retire() {
  paste = null;
  const id = active; active = null;
  if (id) browser.runtime.sendMessage({ type: 'cancel', id }).catch(() => {});
  for (const resolve of acknowledgements.values()) resolve(); acknowledgements.clear();
}
function reconnectLater() {
  clearTimeout(retry); retry = null;
  if (!visible()) return;
  retry = setTimeout(connect, retryDelay);
  retryDelay = Math.min(30000, retryDelay * 2);
}
function connect() {
  clearTimeout(retry); retry = null;
  if (!visible() || port) return;
  announcements = 0;
  try {
    const owner = port = browser.runtime.connectNative('scriflow');
    owner.onMessage.addListener(message => receive(owner, message));
    owner.onDisconnect.addListener(() => {
      if (port !== owner) return;
      port = null; retireFont(); retire();
      clearTimeout(heartbeat); heartbeat = null;
      reconnectLater();
    });
    announce();
  } catch { port = null; reconnectLater(); }
}
document.addEventListener('DOMContentLoaded', announce);
// Vite dispatches this even when a router catches the network error and draws its own error page.
addEventListener('vite:preloadError', () => {
  if (performance.now() > 15000 || !/^https?:$/.test(location.protocol)) return;
  startupModuleFailure = true;
  announce();
}, { once: true });
addEventListener('load', announce);
addEventListener('hashchange', announce);
addEventListener('popstate', announce);
addEventListener('pagehide', () => { hidden = true; clearTimeout(retry); clearTimeout(heartbeat); retireFont(); retire(); const old = port; port = null; old?.disconnect(); });
addEventListener('pageshow', () => { hidden = false; connect(); announce(); });
document.addEventListener('visibilitychange', () => {
  if (visible()) { connect(); announce(); }
  else { clearTimeout(retry); retry = null; clearTimeout(heartbeat); heartbeat = null; }
});
connect();

async function receive(owner, message) {
  if (owner !== port) return;
  if (message.type === 'paste-image') return pasteImage(owner, message);
  if (message.type === 'font' || message.type === 'font-data') return fontMessage(owner, message);
  if (message.type === 'ack') { if (message.id === active) { acknowledgements.get(message.sequence)?.(); acknowledgements.delete(message.sequence); } return; }
  if (message.type === 'cancel') { if (message.id === active) retire(); return; }
  if (message.type === 'hello') { retryDelay = 250; announce(); return; }
  if (message.type === 'authorize-popup') {
    try { await browser.runtime.sendMessage({type:'authorize-popup',url:message.url});owner.postMessage({type:'popup-authorized',id:message.id,ok:true}); }
    catch { owner.postMessage({type:'popup-authorized',id:message.id,ok:false}); }
    return;
  }
  if (message.type === 'stats') { owner.postMessage({ type: 'stats', id: message.id, ...pageStats(document) }); return; }
  if (message.type !== 'capture' || active) return;
  const id = active = message.id;
  try {
    if (!document.documentElement || !document.body) throw Error('The document has no readable content yet');
    await browser.runtime.sendMessage({ type: 'begin', id });
    // Observe the rendered document without invoking JavaScript supplied by a site.
    // MathJax may still be replacing formula nodes when the load event arrives.
    let last = '', stable = 0;
    for (let i = 0; i < 40 && active === id; i++) {
      for (const image of document.querySelectorAll('img[loading="lazy" i]')) image.loading = 'eager';
      const images = Array.from(document.images);
      const pendingImages = images.filter(image => !image.complete).length;
      const state = [document.querySelectorAll('.math').length, document.querySelectorAll('mjx-container, .katex').length,
        document.querySelectorAll('mjx-assistive-mml').length, document.fonts?.status,
        document.title, images.length, pendingImages, document.readyState].join(':');
      stable = state === last ? stable + 1 : 0; last = state;
      if (stable >= 4 && document.fonts?.status !== 'loading' && !pendingImages
          && (document.readyState === 'complete' || i >= 18)) break;
      await new Promise(resolve => setTimeout(resolve, 250));
    }
    const result = await captureDocument(document, async (url, imagePolicy) => {
      if (active !== id) throw Error('Retired capture');
      return browser.runtime.sendMessage({ type: 'fetch', id, url, imagePolicy });
    });
    if (active !== id) return;
    let sequence = 0;
    for (let offset = 0; offset < result.html.length;) {
      if (active !== id) return;
      let end = Math.min(result.html.length, offset + 65536);
      const last = result.html.charCodeAt(end - 1); if (end < result.html.length && last >= 0xd800 && last <= 0xdbff) end--;
      const text = result.html.slice(offset, end), current = sequence++;
      const ack = new Promise((resolve, reject) => {
        const timeout = setTimeout(() => { acknowledgements.delete(current); reject(Error('Capture writer timed out')); }, 15000);
        acknowledgements.set(current, () => { clearTimeout(timeout); resolve(); });
      });
      owner.postMessage({ type: 'chunk', id, sequence: current, text }); await ack; offset = end;
    }
    owner.postMessage({ type: 'complete', id, chunks: sequence, url: result.url, missing: result.missing,
      title: result.title, excerpt: result.excerpt });
  } catch (error) { if (active === id && owner === port) owner.postMessage({ type: 'error', id,
    code: /size limit|exceeds|too large/i.test(String(error.message)) ? 'size' : 'capture' }); }
  finally { if (active === id) { active = null; browser.runtime.sendMessage({ type: 'end', id }).catch(() => {}); } }
}
