import './data.js';
import { offlineFonts } from './font.js';
import { allowedRequest } from './policy.js';
const modes = new Map(), captures = new Map(), popupGrants = [], secureFetches = new Set();
const ownOrigin = browser.runtime.getURL('');
const imageHeaders = new Map(), imageRequests = new Map();
const imageMarker = 'x-scriflow-archive-image';

function imageReferrer(source, target, policy) {
  const sameOrigin = source.origin === target.origin;
  if (policy === 'no-referrer' || policy === 'same-origin' && !sameOrigin
      || source.protocol === 'https:' && target.protocol !== 'https:') return '';
  if (!sameOrigin || policy === 'origin' || policy === 'strict-origin') return source.origin + '/';
  return source.href;
}

browser.webRequest.onBeforeSendHeaders?.addListener(details => {
  if (details.tabId !== -1 || !details.requestHeaders) return;
  const marker = details.requestHeaders.find(header => header.name.toLowerCase() === imageMarker);
  const pending = marker && imageHeaders.get(marker.value);
  if (pending && pending.url === details.url) imageRequests.set(details.requestId, pending);
  const job = imageRequests.get(details.requestId);
  if (!job || captures.get(job.tab) !== job.capture) return;
  const headers = details.requestHeaders.filter(header => ![imageMarker, 'referer'].includes(header.name.toLowerCase()));
  const referer = imageReferrer(job.capture.source, new URL(details.url), job.policy);
  if (referer) headers.push({ name: 'Referer', value: referer });
  return { requestHeaders: headers };
}, { urls: ['http://*/*', 'https://*/*'], types: ['xmlhttprequest'] }, ['blocking', 'requestHeaders']);

function imageMime(type, bytes) {
  if (/^image\/[a-z0-9.+-]+$/i.test(type)) return type;
  const head = new TextDecoder().decode(bytes.subarray(0, 256));
  if (bytes[0] === 0xff && bytes[1] === 0xd8) return 'image/jpeg';
  if (bytes[0] === 0x89 && head.slice(1, 4) === 'PNG') return 'image/png';
  if (head.startsWith('GIF8')) return 'image/gif';
  if (head.startsWith('RIFF') && head.slice(8, 12) === 'WEBP') return 'image/webp';
  if (head.slice(4, 12) === 'ftypavif') return 'image/avif';
  if (/^\s*(?:<\?xml[^>]*>\s*)?<svg[\s>]/i.test(head)) return 'image/svg+xml';
  throw Error('The resource is not an image');
}

browser.webRequest.onBeforeRequest.addListener(details => {
  // Extension-owned fetches are individually validated below. User tabs must be
  // configured before navigation; an offline tab never falls back to the network.
  // A redirect keeps its request ID. Do not let an HTTPS extension fetch silently
  // downgrade to HTTP, but keep ordinary HTTPS-to-HTTPS redirects working.
  if (details.tabId < 0 && details.requestId != null) {
    if (secureFetches.has(details.requestId) && /^http:/i.test(details.url)) {
      secureFetches.delete(details.requestId); return { cancel: true };
    }
    if (/^https:/i.test(details.url)) secureFetches.add(details.requestId);
  }
  let mode = details.tabId < 0 ? { offline: false } : modes.get(details.tabId);
  if(!mode && details.type==='main_frame' && details.tabId>=0) {
    // GeckoView does not expose openerTabId reliably. A trusted native request
    // authorizes one exact initial URL, never an unknown tab or subresource.
    const now=Date.now();for(let i=popupGrants.length-1;i>=0;i--)if(popupGrants[i].expires<now||!modes.has(popupGrants[i].owner))popupGrants.splice(i,1);
    const index=popupGrants.findIndex(grant=>grant.url===details.url);
    if(index>=0){popupGrants.splice(index,1);mode={offline:false};modes.set(details.tabId,mode);}
  }
  return { cancel: !allowedRequest(details.url, mode, ownOrigin) };
}, { urls: ['<all_urls>'] }, ['blocking']);
const retireFetch = details => {
  secureFetches.delete(details.requestId);
  imageRequests.delete(details.requestId);
};
browser.webRequest.onCompleted.addListener(retireFetch, { urls: ['<all_urls>'] });
browser.webRequest.onErrorOccurred.addListener(retireFetch, { urls: ['<all_urls>'] });
browser.tabs.onRemoved.addListener(id => { modes.delete(id); captures.delete(id);for(let i=popupGrants.length-1;i>=0;i--)if(popupGrants[i].owner===id)popupGrants.splice(i,1); });
browser.runtime.onMessage.addListener(async (message, sender) => {
  const tab = sender.tab?.id;
  if (tab == null || sender.frameId && sender.frameId !== 0) throw Error('Invalid capture owner');
  if (message.type === 'configure' && sender.url.startsWith(ownOrigin)) {
    const archive = String(message.archive || '').split('#')[0];
    if (message.offline && !archive.startsWith('file:///')) throw Error('Invalid offline archive');
    const mode = { offline: !!message.offline, archive };
    modes.set(tab, mode);
    if (mode.offline && message.reader && browser.tabs.insertCSS && browser.tabs.removeCSS) {
      try { offlineFonts(tab, message.reader, () => modes.get(tab) === mode); }
      catch { /* The document bridge can still apply typography. */ }
    }
    return { ready: true };
  }
  if (!modes.has(tab) || modes.get(tab).offline) throw Error('Capture is only available online');
  if(message.type==='authorize-popup') {
    const url=new URL(message.url);if(!['http:','https:'].includes(url.protocol)||url.username||url.password)throw Error('Invalid popup URL');url.hash='';
    const now=Date.now();for(let i=popupGrants.length-1;i>=0;i--)if(popupGrants[i].expires<now||!modes.has(popupGrants[i].owner))popupGrants.splice(i,1);
    if(popupGrants.length>=32)throw Error('Too many pending windows');
    popupGrants.push({owner:tab,url:url.href,expires:now+10000});return true;
  }
  if (message.type === 'begin') {
    if (!/^[a-f0-9-]{36}$/.test(message.id)) throw Error('Invalid capture');
    const source = new URL(sender.url);
    if (!['http:', 'https:'].includes(source.protocol)) throw Error('Invalid capture source');
    const old = captures.get(tab);
    if (old) { for (const controller of old.controllers) controller.abort(); for (const resume of old.queue.splice(0)) resume(); }
    source.hash = ''; source.username = ''; source.password = '';
    captures.set(tab, { id: message.id, source, secure: source.protocol === 'https:', bytes: 0, active: 0, queue: [], cache: new Map(), controllers: new Set() });
    return true;
  }
  const capture = captures.get(tab);
  if (!capture || capture.id !== message.id) throw Error('Retired capture');
  if (message.type === 'end' || message.type === 'cancel') {
    captures.delete(tab); for (const controller of capture.controllers) controller.abort();
    for (const resume of capture.queue.splice(0)) resume(); return true;
  }
  if (message.type !== 'fetch') throw Error('Unknown capture command');
  const url = new URL(message.url); url.hash = '';
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || capture.secure && url.protocol !== 'https:')
    throw Error('Invalid capture resource');
  const image = typeof message.imagePolicy === 'string';
  const policy = image ? message.imagePolicy.slice(0, 48) : '';
  const key = url.href + '\n' + (image ? policy : 'resource');
  if (capture.cache.has(key)) return capture.cache.get(key);
  const request = (async () => {
    if (capture.active >= 6) await new Promise(resolve => capture.queue.push(resolve));
    if (captures.get(tab) !== capture) throw Error('Retired capture');
    capture.active++;
    const controller = new AbortController(); capture.controllers.add(controller);
    const timeout = setTimeout(() => controller.abort(), 12000);
    const marker = image ? crypto.randomUUID() : null;
    if (marker) imageHeaders.set(marker, { capture, tab, url: url.href, policy });
    try {
      // Extension fetches are not subject to the page's mixed-content policy;
      // the request guard above prevents redirects from HTTPS to HTTP.
      const options = { credentials: 'include', cache: 'force-cache', signal: controller.signal };
      if (marker) options.headers = { [imageMarker]: marker };
      let response = await fetch(url.href, options);
      if (image && (response.status === 403 || response.ok && /text\/html/i.test(response.headers.get('content-type') || ''))) {
        await response.body?.cancel();
        response = await fetch(url.href, { ...options, cache: 'reload' });
      }
      if (!response.ok) throw Error('Resource returned HTTP ' + response.status);
      const reader = response.body.getReader(), chunks = []; let bytes = 0;
      for (;;) {
        const { value, done } = await reader.read(); if (done) break;
        bytes += value.byteLength; capture.bytes += value.byteLength;
        if (bytes > 8 * 1024 * 1024 || capture.bytes > 64 * 1024 * 1024) { await reader.cancel(); throw Error('Page exceeds capture size limit'); }
        chunks.push(value);
      }
      const data = new Uint8Array(bytes); let offset = 0;
      for (const chunk of chunks) { data.set(chunk, offset); offset += chunk.length; }
      let binary = '';
      for (let i = 0; i < bytes; i += 32768) binary += String.fromCharCode(...data.subarray(i, i + 32768));
      const type = response.headers.get('content-type')?.split(';')[0].trim() || 'application/octet-stream';
      return { data: btoa(binary), mime: image ? imageMime(type, data) : type, url: response.url };
    } finally {
      if (marker) imageHeaders.delete(marker);
      clearTimeout(timeout); capture.controllers.delete(controller); capture.active--;
      capture.queue.shift()?.();
    }
  })();
  capture.cache.set(key, request); return request;
});
