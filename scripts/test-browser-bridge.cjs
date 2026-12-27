#!/usr/bin/env node
// Run the shipped document-start bridge against a page whose load event never finishes.
const fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert/strict'),vm=require('vm');
const root=path.resolve(__dirname,'..');
const puppeteer=require(path.join(root,'.tools/markdown-renderer/node_modules/puppeteer-core'));
(async()=>{
 let browser,server,checks=0;const pending=new Set();
 const check=(condition,message)=>{assert.ok(condition,message);checks++;};
 try{
  server=http.createServer((request,response)=>{
   if(request.url==='/pending.svg'){pending.add(response);return;}
   if(request.url==='/unavailable-chunk.js'){response.writeHead(404);response.end();return;}
   response.setHeader('content-type','text/html; charset=utf-8');
   response.end('<!doctype html><title>Readable before load</title><h1>Visible quantum notes</h1><p>'+('Physics 🧪 '.repeat(14000))+'</p><img src="/pending.svg">');
  });await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  browser=await puppeteer.launch({executablePath:process.env.CHROME_BIN||'/usr/bin/google-chrome',headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});
  const page=await browser.newPage();
  await page.evaluateOnNewDocument(()=>{
   window.ports=[];window.messages=[];window.commands=[];window.holdAcks=false;
   window.browser={runtime:{connectNative(){const port={onMessage:{addListener(fn){port.receive=fn;}},onDisconnect:{addListener(fn){port.closed=fn;}},disconnect(){port.closed?.();},postMessage(value){messages.push(value);if(value.type==='chunk'&&!holdAcks)queueMicrotask(()=>port.receive({type:'ack',id:value.id,sequence:value.sequence}));}};ports.push(port);return port;},async sendMessage(value){commands.push(value);if(value.type==='fetch')throw Error('Fixture resource unavailable');return true;}}};
   window.command=value=>ports.at(-1).receive(value);
  });
  await page.evaluateOnNewDocument(fs.readFileSync(path.join(root,'app/build/generated/browser-assets/browser-extension/content.js'),'utf8'));
  await page.goto('http://127.0.0.1:'+server.address().port+'/article',{waitUntil:'domcontentloaded'});
  check(await page.evaluate(()=>document.readyState!=='complete'),'fixture is visibly readable while its load event is blocked');
  check(await page.evaluate(()=>messages.some(m=>m.type==='document'&&m.readable)),'capture bridge reports DOM readiness before load completes');
  check(await page.evaluate(()=>messages.every(m=>!m.startupModuleFailure)),'ordinary page loading does not request startup recovery');
  await page.evaluate(async()=> {
   try{await import('/unavailable-chunk.js');}
   catch(error){const event=new Event('vite:preloadError',{cancelable:true});event.payload=error;window.dispatchEvent(event);}
  });
  check(await page.evaluate(()=>messages.some(m=>m.type==='document'&&m.startupModuleFailure&&m.url===location.href)),
    'a dynamically imported module that fails at startup is reported on the trusted document port');
  await page.evaluate(()=>command({type:'authorize-popup',id:'popup-fixture',url:'https://example.org/signin'}));
  await page.waitForFunction(()=>messages.some(m=>m.type==='popup-authorized'&&m.id==='popup-fixture'));
  check(await page.evaluate(()=>commands.some(m=>m.type==='authorize-popup'&&m.url==='https://example.org/signin')
    &&messages.some(m=>m.type==='popup-authorized'&&m.id==='popup-fixture'&&m.ok)),
    'the native popup request is acknowledged only after the extension accepts its initial URL');
  const id='11111111-1111-4111-8111-111111111111';
  const pasted=await page.evaluate(async()=>{
   const editor=document.createElement('div'), password=document.createElement('input');
   editor.contentEditable='true'; password.type='password';
   document.body.append(editor,password);
   let count=0,file;
   const receive=e=>{e.preventDefault();count++;file=e.clipboardData.files[0];};
   document.addEventListener('paste',receive);
   const png='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVR4nGNgAAIAAAUAAXpeqz8AAAAASUVORK5CYII=';
   const send=(id,offset,data,last)=>command({type:'paste-image',url:location.href,id,offset,data,last});
   editor.focus();
   await send('image',0,png.slice(0,32),false);await send('image',32,png.slice(32),true);
   await send('changed',0,png.slice(0,32),false);
   password.focus();await send('changed',32,png.slice(32),true);
   await send('private',0,png,true);
   editor.focus();await send('invalid',0,'ZmFrZQ==',true);
   document.removeEventListener('paste',receive);editor.remove();password.remove();
   return [count,file?.type,file && btoa(String.fromCharCode(...new Uint8Array(await file.arrayBuffer())))===png,
     messages.find(m=>m.type==='paste-result'&&m.id==='image')?.handled];
  });
  check(pasted[0]===1&&pasted[1]==='image/png'&&pasted[2]&&pasted[3],
    'an explicit image paste reaches the focused composer once, never a changed field or password');
  const fontId='font-'+id;
  const ttf=fs.readFileSync(path.join(root,'app/src/main/res/font/scriflow_chalk_dates.ttf'));
  const setFont=async id=>page.evaluate(id=>command({type:'font',id}),id);
  const fontChunk=async (offset,bytes)=>page.evaluate(args=>command({type:'font-data',...args}),
    {id:fontId,offset,size:ttf.length,data:bytes.toString('base64')});
  const family=selector=>page.$eval(selector,node=>getComputedStyle(node).fontFamily);
  await page.evaluate(()=>{
   document.head.insertAdjacentHTML('beforeend','<style>.katex { font-family: KaTeX_Main; } .icon { font-family: IconFont; }</style>');
   document.body.insertAdjacentHTML('beforeend','<pre><code>example</code></pre><span class="katex"><span>q</span></span><i class="icon"><span>+</span></i>');
  });
  const original=await family('p');
  await setFont('sans-serif');
  check(await family('p')==='sans-serif'&&await family('code')==='monospace','built-in font preserves code');
  await setFont(fontId);
  check(await page.evaluate(()=>messages.at(-1).type==='font-read'&&messages.at(-1).offset===0),'selected font requests its first chunk');
  await fontChunk(0,ttf.subarray(0,300));
  check(await page.evaluate(()=>messages.at(-1).offset===300),'only the next font chunk is requested');
  await setFont('serif');
  await fontChunk(300,ttf.subarray(300));
  check(await family('p')==='serif','stale font data cannot undo a changed preference');
  await setFont(fontId);
  await fontChunk(0,ttf.subarray(0,300));
  await fontChunk(300,ttf.subarray(300));
  check((await family('p')).includes('ScriflowReading')&&await page.evaluate(()=>Array.from(document.fonts).some(f=>f.status==='loaded')),
    'an actual local TrueType font renders without a URL');
  check(await family('code')==='monospace'&&await family('.katex span')==='KaTeX_Main'
    &&await family('.icon span')==='IconFont','site math, code and icon rules are preserved');
  await page.evaluate(id=>command({type:'capture',id}),id);
  await page.waitForFunction(id=>messages.some(m=>m.type==='complete'&&m.id===id),{},id);
  const capture=await page.evaluate(id=>messages.filter(m=>m.id===id),id);
  const chunks=capture.filter(m=>m.type==='chunk');
  check(chunks.length>1&&chunks.every((m,i)=>m.sequence===i),'writer acknowledgements preserve multiple UTF-8 chunks');
  check(chunks.map(m=>m.text).join('').includes('Visible quantum notes'),'already rendered content is captured without waiting for network idle');
  const html=chunks.map(m=>m.text).join('');
  check(!html.includes('ScriflowReading')&&!html.includes(fontId)&&!html.includes(ttf.subarray(0,90).toString('base64')),
    'browser typography and private font data are not embedded in saved pages');
  await setFont('site');
  check(await family('p')===original&&await page.evaluate(()=>document.fonts.size===0),'Website restores the original style and releases the face');
  check(await page.evaluate(()=>document.readyState!=='complete'),'capture completes with the original network resource still pending');
  await page.evaluate(()=>ports.at(-1).disconnect());
  await page.waitForFunction(()=>ports.length===2);
  check(await page.evaluate(()=>messages.filter(m=>m.type==='document').length>=3),'a disconnected bridge reconnects and re-identifies its document');
  const starts=await page.evaluate(()=>commands.filter(m=>m.type==='begin').length);
  await page.evaluate(()=>ports[0].receive({type:'capture',id:'stale'}));
  check(await page.evaluate(()=>commands.filter(m=>m.type==='begin').length)===starts,'messages on a retired port cannot start captures');
  await page.evaluate(()=>dispatchEvent(new PageTransitionEvent('pagehide',{persisted:true})));
  await new Promise(resolve=>setTimeout(resolve,350));
  check(await page.evaluate(()=>ports.length===2),'a hidden cached page does not reconnect in the background');
  await page.evaluate(()=>dispatchEvent(new PageTransitionEvent('pageshow',{persisted:true})));
  check(await page.evaluate(()=>ports.length===3),'restoring a cached document reopens its capture connection');
  const canceled='22222222-2222-4222-8222-222222222222';
  await page.evaluate(id=>{holdAcks=true;command({type:'capture',id});},canceled);
  await page.waitForFunction(id=>messages.some(m=>m.type==='chunk'&&m.id===id),{},canceled);
  await page.evaluate(id=>command({type:'ack',id:'retired-capture',sequence:0}),canceled);
  await new Promise(resolve=>setTimeout(resolve,50));
  check(await page.evaluate(id=>messages.filter(m=>m.type==='chunk'&&m.id===id).length,canceled)===1,'stale writer acknowledgements cannot acknowledge a newer capture');
  await page.evaluate(id=>command({type:'cancel',id}),canceled);
  check(await page.evaluate(id=>!messages.some(m=>m.type==='complete'&&m.id===id),canceled),'canceling cannot publish a partial archive');
  const retry='33333333-3333-4333-8333-333333333333';
  await page.evaluate(id=>{holdAcks=false;command({type:'capture',id});},retry);
  await page.waitForFunction(id=>messages.some(m=>m.type==='complete'&&m.id===id),{},retry);
  check(true,'capture recovers after cancellation on a restored page');
  // A virtual clock makes prolonged failures and hidden-tab idleness observable
  // without waiting minutes or relying on real timer scheduling jitter.
  let now=0,nextTimer=0,attempts=0;const timers=new Map(),events=new Map();
  const listen=(name,fn)=>{if(!events.has(name))events.set(name,[]);events.get(name).push(fn);};
  const emit=name=>{for(const fn of events.get(name)||[])fn();};
  const document={visibilityState:'visible',readyState:'complete',body:{},addEventListener:listen};
  const world={document,location:{href:'https://example.org/'},addEventListener:listen,
   setTimeout(fn,delay){const id=++nextTimer;timers.set(id,{at:now+delay,fn});return id;},clearTimeout(id){timers.delete(id);},
   browser:{runtime:{connectNative(){attempts++;throw Error('Native host temporarily unavailable');},sendMessage:async()=>true}}};
  const advance=duration=>{const end=now+duration;for(let i=0;i<1000;i++){const next=[...timers.entries()].sort((a,b)=>a[1].at-b[1].at)[0];if(!next||next[1].at>end)break;now=next[1].at;timers.delete(next[0]);next[1].fn();}now=end;};
  vm.runInNewContext(fs.readFileSync(path.join(root,'app/build/generated/browser-assets/browser-extension/content.js'),'utf8'),world);
  check(attempts===1&&timers.size===1,'failed native connection schedules one bounded retry');
  advance(249);check(attempts===1,'first retry does not spin synchronously');advance(1);check(attempts===2,'first reconnect remains responsive at 250 ms');
  advance(60000);check(attempts<=10,'continued failures back off instead of retrying four times every second');
  document.visibilityState='hidden';emit('visibilitychange');const hiddenAttempts=attempts;advance(120000);
  check(attempts===hiddenAttempts&&timers.size===0,'hidden tabs stop reconnect and announcement timers');
  document.visibilityState='visible';emit('visibilitychange');check(attempts===hiddenAttempts+1,'showing a tab reconnects immediately');
  emit('pagehide');const cachedAttempts=attempts;advance(120000);check(attempts===cachedAttempts,'cached pagehide keeps retries suspended');emit('pageshow');check(attempts===cachedAttempts+1,'cached page restoration recovers immediately after long failure');
  console.log('Browser capture bridge: '+checks+' checks passed (early readiness, pending resources, reconnect, cached restoration, cancellation and writer ownership).');
 }finally{if(browser)await browser.close();for(const response of pending)response.destroy();if(server)await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
