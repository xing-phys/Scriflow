#!/usr/bin/env node
// Exercise the exact offline assets packaged by Gradle, using a real browser engine.
const fs = require('fs'), path = require('path'), http = require('http'), assert = require('assert');
const root = path.resolve(__dirname, '..');
const puppeteer = require(path.join(root, '.tools/markdown-renderer/node_modules/puppeteer-core'));
const assets = path.join(root, 'app/build/generated/markdown-assets/markdown');
const output = path.join(root, 'artifacts/markdown-blocks');
const sample = String.raw`# Quantum dynamics

The **state** obeys $i\hbar\partial_t\ket{\psi}=H(t)\ket{\psi}$ and has *unit norm*.

$$\begin{aligned}H(t)&=\sum_{j=1}^N J_j\sigma_j^z\sigma_{j+1}^z+g(t)\sum_j\sigma_j^x\\U(t)&=\mathcal T\exp\left[-\frac{i}{\hbar}\int_0^t H(s)\,ds\right]\end{aligned}$$

| Observable | Definition |
| :-- | --: |
| Energy | $\langle H\rangle$ |
| Purity | $\operatorname{Tr}\rho^2$ |

- [x] Preserve **source** and rendered formulas.
- [ ] Test vector export.
- Parent list
  - Nested item

1. First step
2. Second step

> [!NOTE]
> A callout with $\alpha+\beta$.

::: tip
Keep the original Markdown.[^source]
:::

Term
: A definition with H~2~O and x^2^.

[^source]: Offline and editable.

---

<details><summary>Details</summary>Safe HTML.</details>

` + '```julia\nU = exp(-im * H * t)\n```\n\n```mermaid\ngraph LR\n  A[Initial state] --> B[Unitary evolution]\n  B --> C[Measurement]\n```';

(async () => {
  fs.mkdirSync(output, { recursive: true });
  const missing = [], egress = [], errors = [], blockedAttackHandlers=[];
  const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVR4nGNgAAIAAAUAAXpeqz8AAAAASUVORK5CYII=', 'base64');
  let currentCase='startup';
  const server = http.createServer((req, res) => {
    if (req.url === '/chat-attachment/1.png') {
      res.setHeader('Content-Type', 'image/png'); res.end(png); return;
    }
    if (req.url === '/fonts/CustomLatin' || req.url === '/fonts/CustomHan') {
      const alias = req.url.endsWith('Han') ? 'CJK-Regular.otf' : 'Roboto-Italic.ttf';
      res.end(fs.readFileSync(path.join(assets, 'fonts', alias))); return;
    }
    const file = path.resolve(assets, '.' + decodeURIComponent(req.url.split('?')[0]));
    if (!file.startsWith(assets + path.sep)) { res.writeHead(403); res.end(); return; }
    try {
      res.setHeader('Content-Type', ({ '.js':'text/javascript', '.css':'text/css', '.html':'text/html', '.ttf':'font/ttf', '.otf':'font/otf' })[path.extname(file)] || 'application/octet-stream');
      const source = ['/alphaxiv.html', '/alphaxiv.js'].includes(req.url)
        ? path.join(root, 'app/src/main/assets/markdown', path.basename(file)) : file;
      res.end(fs.readFileSync(source));
    } catch { if (!file.endsWith('favicon.ico')) missing.push(req.url); res.writeHead(404); res.end(); }
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const origin = `http://127.0.0.1:${server.address().port}`;
  const browser = await puppeteer.launch({ executablePath: process.env.CHROME_BIN || '/usr/bin/google-chrome', headless:true,
    args:['--no-sandbox', '--disable-dev-shm-usage'] });
  try {
    const page = await browser.newPage();
    await page.setViewport({ width:800, height:1200, deviceScaleFactor:2 });
    await page.setRequestInterception(true);
    page.on('request', request => { if (!request.url().startsWith(origin) && !request.url().startsWith('data:')) { egress.push(request.url()); request.abort(); } else request.continue(); });
    page.on('pageerror', error => errors.push(error.message));
    page.on('console', message => {
      if(message.type()!=='error'||message.text().includes('404'))return;
      // Newer Chrome versions can report the intentionally malicious fixture's
      // handler during inert parsing. CSP blocking it is the expected outcome;
      // actual execution, external requests and unrelated errors still fail.
      if(currentCase.includes('sanitized') && /Executing inline event handler violates.*Content Security Policy/.test(message.text()))
        blockedAttackHandlers.push(message.text());
      else errors.push(message.text());
    });
    await page.goto(origin + '/index.html', { waitUntil:'networkidle0' });
    await page.waitForFunction('window.ScriflowMarkdown', { timeout:30000 });
    await page.evaluate(() => {
      window.appearances = [];
      const create = pdfMake.createPdf.bind(pdfMake);
      pdfMake.createPdf = function(definition, ...args) {
        if (definition.content[0].svg) window.appearances.push({ svg:new XMLSerializer().serializeToString(definition.content[0].svg), html:document.getElementById('block').innerHTML });
        try{return create(definition, ...args);}catch(error){console.error(error.stack);throw error;}
      };
    });
    async function render(name, source, allowMathError=false) {
      currentCase=name;
      console.log('Rendering:',name);
      await page.evaluate(source => { window.ScriflowMarkdown.render(source, 640); }, source);
      try { await page.waitForFunction("['ready','error'].includes(window.ScriflowMarkdown.info().phase)", { timeout:60000 }); }
      catch(error) { console.error({ name,missing,egress,errors,state:await page.evaluate(()=>ScriflowMarkdown.info()),html:await page.$eval('#block',n=>n.innerHTML.slice(0,1500)) });throw error; }
      const info = await page.evaluate(() => window.ScriflowMarkdown.info());
      if(info.phase==='error') {
        const captures=await page.evaluate(()=>window.appearances);
        for(let i=0;i<captures.length;i++)fs.writeFileSync(path.join(output,`${name}-failed-${i}.svg`),captures[i].svg);
      }
      assert.equal(info.phase, 'ready', `${name}: ${info.message}`);
      const data = await page.evaluate(() => ({ rendered:ScriflowMarkdown.chunk(false,0,1e8), source:ScriflowMarkdown.chunk(true,0,1e8), captures:window.appearances.splice(0) }));
      assert.equal(data.captures.length,2);
      for (const type of ['rendered','source']) fs.writeFileSync(path.join(output, `${name}-${type}.pdf`), Buffer.from(data[type], 'base64'));
      fs.writeFileSync(path.join(output, `${name}.svg`), data.captures[0].svg);
      if(!allowMathError)assert(!data.captures[0].html.includes('data-mjx-error'), `${name}: ${info.warning}`);
      return { info, ...data };
    }
    const main = await render('markdown',sample);
    assert.equal(main.info.warning,'',main.info.warning);
    assert(main.captures[0].html.includes('mjx-container'));
    assert(main.captures[0].html.includes('md-marker'));
    assert(main.captures[0].html.includes('md-checkbox'));
    assert(main.captures[0].html.includes('flowchart'));
    assert(main.captures[0].html.includes('footnote'));
    const math = await render('math',String.raw`# Mathematics

Inline $\frac{\partial \rho}{\partial t}=-i[H,\rho]$, \(\mathbb C^2\otimes\mathbb C^2\), $\ce{H2O}$, and $\dv{f}{t}$.

\[\begin{pmatrix}a&b\\c&d\end{pmatrix}\quad\bra{\phi}\hat H\ket{\psi}\quad\sum_{n=0}^{\infty}\frac{x^n}{n!}\]

\begin{equation}E=mc^2\label{eq:energy}\end{equation}

Reference $\eqref{eq:energy}$.

` + '```math\n\\int_{-\\infty}^\\infty e^{-x^2}\\,dx=\\sqrt{\\pi}\n```');
    assert.equal(math.info.warning,'',math.info.warning);
    const clarity = await render('text-clarity',String.raw`*hello* this is a markdown block

*some* inline math $x_1/y_\alpha$

$$e^{i\pi}+1=0$$`);
    assert.equal(clarity.info.warning,'');
    assert(/<em\b[^>]*>hello<\/em>/.test(clarity.captures[0].html));
    assert(/<em\b[^>]*>some<\/em>/.test(clarity.captures[0].html));
    assert.equal((clarity.captures[0].html.match(/<mjx-container\b/g)||[]).length,2);
    const extracted = require('child_process').execFileSync('pdftotext', ['-raw', path.join(output,'text-clarity-rendered.pdf'), '-'], {encoding:'utf8'});
    assert(extracted.includes('hello this is a markdown block') && extracted.includes('some inline math'), 'Reported text must remain real font glyphs beside vector math');
    const cjk = await render('cjk', '# 量子动力学\n\n中文 **粗体**，行内公式 $\\hbar$。English 日本語 한국어。');
    assert.equal(cjk.info.warning,'');
    assert(cjk.captures[0].svg.includes('ScriflowCJK'));
    const unsafe = await render('sanitized','<script>window.compromised=true</script><img src="https://invalid.example/image.png" onerror="window.compromised=true">\n\n[unsafe](javascript:alert(1))');
    await page.evaluate(()=>new Promise(resolve=>setTimeout(resolve,100)));
    assert.equal(await page.evaluate(() => !!window.compromised),false);
    assert(!unsafe.captures[0].html.includes('onerror'));
    assert(unsafe.captures[0].html.includes('embedded image required'));
    await page.evaluate(() => {
      document.documentElement.style.setProperty('--latin-font','CustomLatin');
      document.documentElement.style.setProperty('--han-font','CustomHan');
    });
    const custom = await render('custom-fonts', 'Energy 能量 and $E$.\n\n' + "`code`");
    const appearance = custom.captures[0].svg;
    assert(appearance.includes('CustomLatin') && appearance.includes('CustomHan') && appearance.includes('ScriflowCode'));
    const embedded = require('child_process').execFileSync('pdffonts',[path.join(output,'custom-fonts-rendered.pdf')],{encoding:'utf8'});
    assert(/Roboto-Italic/.test(embedded) && /CJK/.test(embedded), 'Both chosen typefaces are embedded in the PDF: ' + embedded);
    await page.evaluate(() => {
      document.documentElement.style.removeProperty('--latin-font');
      document.documentElement.style.removeProperty('--han-font');
    });
    const bad = await render('invalid-math', '$\\notARealCommand{x}$',true);
    assert(bad.info.warning.includes('Math:'));

    // Width changes use browser reflow without a PDF round-trip; the committed
    // vector keeps the same wrapping and enough height to show its content.
    currentCase='live-markdown-reflow';
    await page.goto(origin + '/alphaxiv.html', { waitUntil:'networkidle0' });
    for (const [tex, display] of [[String.raw`\frac{A}{4G_N}+S_{\mathrm{bulk}}`, false],
        [String.raw`\sum_{j=1}^N \sigma_j^z`, true]]) {
      const [baseline, image] = await page.evaluate(async (tex, display) => {
        await window.equation(tex, display, 36, 700);
        return window.result;
      }, tex, display);
      const bytes = Buffer.from(image, 'base64');
      assert(bytes.toString('ascii', 1, 4) === 'PNG' && bytes.length > 500);
      assert(baseline > 0 && baseline <= bytes.readUInt32BE(20));
      assert(bytes.readUInt32BE(16) <= 700);
    }
    await page.goto(origin + '/preview.html', { waitUntil:'networkidle0' });
    await page.waitForFunction('window.ScriflowMarkdown', { timeout:30000 });
    const paragraph='# Reflow\n\n量子 state $\\psi$: '+('This editable paragraph wraps naturally as the block width changes. '.repeat(12));
    assert.equal(await page.evaluate(()=>typeof window.pdfMake),'object','The preview prewarms the vector compiler for resize completion');
    await page.evaluate(source=>{ScriflowMarkdown.preview(source,false,640);},paragraph);
    await page.waitForFunction("['ready','error'].includes(ScriflowMarkdown.info().phase)",{timeout:60000});
    assert.equal((await page.evaluate(()=>ScriflowMarkdown.info())).phase,'ready');
    await page.evaluate(()=>{window.previewMath=document.querySelector('#block mjx-container');});
    assert(await page.evaluate(()=>!!window.previewMath),'The lightweight preview renders mathematics and CJK');
    const wide=await page.$eval('#block',node=>({width:node.getBoundingClientRect().width,height:node.getBoundingClientRect().height,font:getComputedStyle(node).fontSize}));
    await page.evaluate(()=>{ScriflowMarkdown.previewWidth(240);});
    const narrow=await page.$eval('#block',node=>({width:node.getBoundingClientRect().width,height:node.getBoundingClientRect().height,font:getComputedStyle(node).fontSize}));
    assert.equal(wide.width,640);assert.equal(narrow.width,240);assert(narrow.height>wide.height);assert.equal(narrow.font,wide.font);
    assert(await page.evaluate(()=>window.previewMath===document.querySelector('#block mjx-container')),'Width changes reuse the existing rendered content');
    await page.setViewport({width:320,height:800,deviceScaleFactor:2,isMobile:true,hasTouch:true});
    await page.evaluate(source=>{ScriflowMarkdown.preview(source,false,640,24);},paragraph);
    await page.waitForFunction("['ready','error'].includes(ScriflowMarkdown.info().phase)",{timeout:60000});
    assert.equal(await page.$eval('#block p',n=>getComputedStyle(n).fontSize),'24px','Configured Markdown size is honored on a narrow mobile viewport');
    await page.evaluate(()=>ScriflowMarkdown.previewWidth(160));
    assert.equal(await page.$eval('#block p',n=>getComputedStyle(n).fontSize),'24px','Resizing cannot trigger mobile text autosizing');
    // CSS font size alone stays unchanged when Android magnifies the visual viewport.
    for (const width of [160, 320, 640, 1280, 1600, 160, 640, 320]) {
      await page.evaluate(w => ScriflowMarkdown.previewWidth(w), width);
      await page.setViewport({width, height:800, deviceScaleFactor:2, isMobile:true, hasTouch:true});
      const scale = await page.evaluate(() => new Promise(resolve =>
        requestAnimationFrame(() => resolve(visualViewport.scale))));
      assert.equal(scale, 1, 'Resizing a Markdown block must not zoom its WebView at width ' + width);
    }
    await page.evaluate(source=>{ScriflowMarkdown.preview(source,true,240,24,16);},paragraph);
    await page.waitForFunction("['ready','error'].includes(ScriflowMarkdown.info().phase)",{timeout:60000});
    assert.equal(await page.$eval('.md-source',n=>getComputedStyle(n).fontSize),'16px','Raw and rendered font sizes are independent');
    await page.evaluate(()=>{window.retainedSource=document.querySelector('.md-source');ScriflowMarkdown.commitPreview(240,1200);});
    await page.waitForFunction("['ready','error'].includes(ScriflowMarkdown.info().phase)",{timeout:60000});
    let committed=await page.evaluate(()=>ScriflowMarkdown.info());
    assert.equal(committed.phase,'ready',committed.message);assert.equal(committed.rw,240);assert(committed.rh>=1200&&committed.sh>=1200);
    assert(await page.evaluate(()=>window.retainedSource===document.querySelector('.md-source')),'Compiling a raw preview keeps its visible DOM intact');
    let pdfs=await page.evaluate(()=>({rendered:ScriflowMarkdown.chunk(false,0,1e8),source:ScriflowMarkdown.chunk(true,0,1e8)}));
    for(const type of ['rendered','source'])fs.writeFileSync(path.join(output,`resize-raw-${type}.pdf`),Buffer.from(pdfs[type],'base64'));
    const rawCommitText=require('child_process').execFileSync('pdftotext',['-raw',path.join(output,'resize-raw-rendered.pdf'),'-'],{encoding:'utf8'});
    assert(rawCommitText.includes('Reflow')&&rawCommitText.includes('editable paragraph'),'Offscreen rendered resize output retains text');
    await page.evaluate(source=>{ScriflowMarkdown.preview(source,false,640,24,16);},paragraph);
    await page.waitForFunction("['ready','error'].includes(ScriflowMarkdown.info().phase)",{timeout:60000});
    await page.evaluate(()=>{window.retainedRendered=document.querySelector('#block mjx-container');ScriflowMarkdown.commitPreview(320,300);});
    await page.waitForFunction("['ready','error'].includes(ScriflowMarkdown.info().phase)",{timeout:60000});
    committed=await page.evaluate(()=>ScriflowMarkdown.info());
    assert.equal(committed.phase,'ready',committed.message);assert.equal(committed.rw,320);
    assert(await page.evaluate(()=>window.retainedRendered===document.querySelector('#block mjx-container')),'Resize commit reuses typeset visible mathematics');
    pdfs=await page.evaluate(()=>({rendered:ScriflowMarkdown.chunk(false,0,1e8),source:ScriflowMarkdown.chunk(true,0,1e8)}));
    for(const type of ['rendered','source'])fs.writeFileSync(path.join(output,`resize-preview-${type}.pdf`),Buffer.from(pdfs[type],'base64'));
    const renderedCommitText=require('child_process').execFileSync('pdftotext',['-raw',path.join(output,'resize-preview-source.pdf'),'-'],{encoding:'utf8'});
    assert(renderedCommitText.replace(/\s+/g,' ').includes('editable paragraph'),'Offscreen raw resize output retains the source');
    await page.goto(origin + '/index.html', { waitUntil:'networkidle0' });
    await page.waitForFunction('window.ScriflowMarkdown', { timeout:30000 });
    await page.evaluate(()=>{const create=pdfMake.createPdf.bind(pdfMake);pdfMake.createPdf=(definition,...args)=>{if(!window.compiledFont)window.compiledFont=getComputedStyle(document.querySelector('#block p')).fontSize;return create(definition,...args);};});
    await page.evaluate(source=>{ScriflowMarkdown.render(source,240,1200,24);},paragraph);
    await page.waitForFunction("['ready','error'].includes(ScriflowMarkdown.info().phase)",{timeout:60000});
    const reflow=await page.evaluate(()=>ScriflowMarkdown.info());
    assert.equal(reflow.phase,'ready',reflow.message);assert.equal(reflow.rw,240);assert(reflow.rh>=1200&&reflow.sh>=1200);
    assert.equal(await page.evaluate(()=>window.compiledFont),'24px','Compiled vectors use the same configured size as the preview');

    // Run the packaged session with the same semantic message port as Android.
    await page.goto(origin + '/chat.html', { waitUntil:'networkidle0' });
    await page.evaluate(() => {
      const pair = new MessageChannel();
      window.chatActions = [];
      window.chatHost = pair.port1;
      pair.port1.onmessage = ({ data }) => window.chatActions.push(JSON.parse(data));
      window.postMessage('scriflow-chat', location.origin, [pair.port2]);
    });
    const selector = name => '[aria-label="' + name + '"]';
    const sent = (action, fields = {}) => page.waitForFunction((action, fields) =>
      window.chatActions.some(a => a.action === action && Object.entries(fields).every(([k, value]) => a[k] === value)),
      { timeout: 6000 }, action, fields);
    await sent('ready');
    let revision = 0;
    const history = [];
    const state = {
      model:'DeepSeek Flash', provider:'DeepSeek',
      effort:{levels:['Auto','Low','High','Max'],selected:0},modelRevision:1,
      draft:{ revision:0, text:'', cursor:0 }, files:[], evidence:'', status:'', stream:'', streamEvidence:'', webSearch:false,
      sendMode:'send', ready:true, drafting:true, onlineTools:true, toolBusy:false, voice:'idle',
      seconds:0, levels:[], speaking:-1, branches:[], textSize:14, attachmentHeight:240,
    };
    async function show(name, updates = {}) {
      currentCase = name;
      Object.assign(state, updates);
      await page.evaluate(({ history, state, revision }) => {
        for (const turn of history) chatHost.postMessage(JSON.stringify({ turn }));
        chatHost.postMessage(JSON.stringify({ state:{ ...state, ids:history.map(t => t.id), pathRevision:revision } }));
      }, { history, state, revision:++revision });
    }
    const turn = (id, role, content, extras = {}) => ({id, role, content, origin:'', evidence:'', files:[], ...extras});
    const checkNoOutline = async target => {
      assert.equal(await page.$eval(target, el => getComputedStyle(el).outlineStyle),'none',target);
    };
    const checkSelectedIcon = async target => {
      assert(await page.$eval(target, el => {
        const style = getComputedStyle(el);
        return el.getAttribute('aria-pressed') === 'true' && style.outlineStyle === 'none' &&
          style.backgroundColor === 'rgba(0, 0, 0, 0)' && style.color === 'rgb(0, 0, 0)' &&
          style.border === '1px solid rgb(0, 0, 0)' && style.borderRadius === '50%' &&
          el.offsetWidth === el.offsetHeight;
      }), target + ' uses a black circle on the white composer');
    };
    await show('chat-composer');
    await page.waitForSelector(selector('Dictate')+' svg');
    await page.tap('.composer textarea');
    await checkNoOutline('.composer:focus-within');
    await checkNoOutline('.composer textarea:focus');
    assert(await page.$(selector('Choose model, DeepSeek Flash, DeepSeek, reasoning effort Auto')));
    await page.click('.model-picker');
    await page.waitForSelector('.model-popup');
    assert(await page.evaluate(()=>{
      const group=document.querySelector('[role=group][aria-label="Model options"]');
      const button=group?.querySelector('[aria-haspopup=menu][aria-expanded=true]');
      const menu=button && document.getElementById(button.getAttribute('aria-controls'));
      return !!menu && menu===group.querySelector('[role=menu]');
    }), 'Android accessibility can find the popup in the same group as its trigger');
    assert.equal(await page.$eval('.picker-caption',b=>b.textContent),'Intelligence');
    assert.deepEqual(await page.$$eval('.picker-list button',buttons=>buttons.map(b=>b.textContent)),state.effort.levels);
    assert.equal(await page.$eval('.picker-list [aria-checked="true"]',b=>b.innerText),'Auto');
    assert(await page.$('.picker-list [aria-checked="true"] svg'));
    assert(!await page.evaluate(()=>chatActions.some(a=>a.action==='effort')),'Opening the menu keeps the current effort');
    await page.keyboard.press('ArrowDown');
    assert.equal(await page.evaluate(()=>document.activeElement.textContent),'Low');
    await checkNoOutline('.model-popup button:focus');
    assert.notEqual(await page.$eval('.model-popup button:focus', b => getComputedStyle(b).boxShadow),'none',
      'Arrow-key navigation retains a visible marker');
    await page.keyboard.press('Escape');
    await page.waitForSelector('.model-popup',{hidden:true});
    await page.click('.model-picker');
    await page.click('.picker-list button:nth-child(3)');
    await sent('effort', {text:'', revision:0, index:2, modelRevision:1});
    await show('chat-effort-high',{effort:{...state.effort,selected:2},modelRevision:2});
    await page.waitForSelector(selector('Choose model, DeepSeek Flash, DeepSeek, reasoning effort High'));
    assert.equal(await page.$('.model-popup'),null);
    assert(await page.$(selector('Add attachments')+' svg'));
    assert.equal(await page.$(selector('Attach current note')),null);
    await show('chat-with-note',{hasCurrentNote:true});
    await page.waitForSelector(selector('Attach current note')+' svg');
    await page.click(selector('Attach current note'));
    await sent('attach-current-note', {text:'',revision:0});
    assert.equal(await page.$('.attachment-options'),null);
    assert(await page.$(selector('Web search')+' svg'));
    assert(await page.$eval(selector('Send message (Ctrl+Enter)'), b => b.disabled));
    await page.click(selector('Add attachments'));
    await page.waitForSelector('.attachment-options');
    await checkNoOutline('.attachment-menu button:focus');
    assert((await page.$eval('.attachment-options', el => el.textContent)).includes('Attach a notebook'));
    await page.click('.attachment-options button:nth-of-type(2)');
    await sent('read-file');
    await page.click(selector('Web search'));
    await sent('toggle-search');
    await show('chat-web-search-on', {webSearch:true});
    await page.waitForSelector('.search-toggle[aria-pressed="true"]');
    await checkSelectedIcon('.search-toggle:focus');
    await page.click(selector('Add attachments'));
    assert.deepEqual(await page.$$eval('.attachment-options button',buttons=>buttons.map(b=>b.textContent)),
      ['Attach a notebook','Recognize with DeepSeek']);
    await page.click('.dismiss-menu');
    await show('chat-web-search-active', {status:'Searching the web…', streamEvidence:'Search queries\nCurrent events'});
    await page.waitForFunction(() => document.querySelector('.assistant summary')?.textContent === 'Web search activity');
    assert.equal(await page.$eval('.composer', el => getComputedStyle(el).boxShadow),'none');
    assert.equal(await page.$eval('.composer', el => getComputedStyle(el).backgroundColor),'rgb(255, 255, 255)');
    const idleMic=await page.$eval('.voice-button svg', el => el.outerHTML);
    await show('chat-web-search-ready', {status:'', streamEvidence:''});
    await page.click(selector('Dictate'));
    await sent('dictate');
    await show('chat-recording', {voice:'recording', seconds:3, levels:[0.5], toolBusy:true, drafting:false, ready:false});
    await page.waitForSelector('.model-picker:disabled');
    await page.waitForSelector('.spectrum time');
    assert(await page.$eval(selector('Attach current note'), b => b.disabled));
    assert.equal(await page.$eval('.spectrum time', el => el.textContent),'0:03');
    await checkSelectedIcon('.voice-recording');
    assert.equal(await page.$eval('.voice-button svg', el => el.outerHTML),idleMic);
    await page.click(selector('Finish dictation'));
    await page.waitForFunction(() => window.chatActions.filter(a => a.action === 'dictate').length === 2);
    await show('chat-dictated', {
      voice:'idle', toolBusy:false, drafting:true, ready:true,
      draft:{revision:1,text:'Dictated text',cursor:8},
      files:[{id:1,name:'Handwriting selection',image:true}], evidence:'https://example.org/paper',
    });
    await page.waitForFunction(() => document.querySelector('.composer textarea').value === 'Dictated text');
    assert.equal(await page.$eval('.composer textarea', el => el.selectionStart), 8, 'Dictation restores the requested caret');
    await page.waitForFunction(() => document.querySelector('.draft-file img')?.naturalWidth === 1);
    assert.equal(await page.$('.draft-file .file-name'),null,'Lasso previews only need the thumbnail and remove button');
    assert(await page.$(selector('Remove Handwriting selection')));
    await page.click(selector('Remove Handwriting selection'));
    await sent('remove-file', {index:1});
    await show('chat-notebook-draft', {files:[{id:2,name:'Notebook: Quantum',image:false}]});
    await page.waitForSelector('.draft-file .pdf-mark');
    assert.equal(await page.$eval('.draft-file .file-name', el=>el.textContent),'Notebook: Quantum');
    await show('chat-without-files',{files:[]});
    await page.waitForSelector('.draft-files',{hidden:true});
    await page.click('.draft-evidence summary');
    assert.equal(await page.$eval('.draft-evidence a', a => a.href), 'https://example.org/paper');
    await page.click('.draft-evidence button');
    await sent('remove-sources', {revision:1});
    await page.focus('.composer textarea');
    await page.keyboard.press('End');
    await page.keyboard.type(' plus a note');
    await sent('draft', {text:'Dictated text plus a note'});
    // Reproduce a WebView reporting a long press as only a caret click.
    await page.$eval('.composer textarea', async el => {
      el.dispatchEvent(new PointerEvent('pointerdown', {bubbles:true, isPrimary:true, pointerType:'touch'}));
      await new Promise(resolve => setTimeout(resolve, 520));
      el.setSelectionRange(11,11);
      el.click();
    });
    await sent('keyboard', {selected:true, composer:true});
    assert.deepEqual(await page.$eval('.composer textarea', el => [el.selectionStart, el.selectionEnd]), [9,13]);
    await page.$eval('.composer textarea', el => el.setSelectionRange(9, 14));
    await show('chat-stable-draft', {status:'An unrelated status update'});
    await page.waitForSelector('.session-status');
    assert.deepEqual(await page.$eval('.composer textarea', el => [el.selectionStart, el.selectionEnd]), [9,14]);
    await page.keyboard.press('Backspace');
    await sent('selectionCleared');
    await sent('draft', {text:'Dictated plus a note'});
    await page.keyboard.type('text ');
    assert.equal(await page.$eval('.composer textarea', el => el.value), 'Dictated text plus a note');
    await page.keyboard.down('Control');
    await page.keyboard.press('Enter');
    await page.keyboard.up('Control');
    await sent('send', {text:'Dictated text plus a note', revision:1});
    await page.click('.model-picker');
    await page.click('.picker-list button:first-child');
    await sent('effort', {text:'Dictated text plus a note', revision:1,index:0,modelRevision:2});
    await page.click('.model-picker');
    await page.click('.model-row');
    await sent('model', {text:'Dictated text plus a note',revision:1,modelRevision:2});
    await show('chat-models',{models:[
      {model:'DeepSeek Flash',provider:'DeepSeek',selected:true},
      {model:'model-a',provider:'Custom',selected:false},
    ]});
    await page.waitForSelector('.picker-list button:nth-child(2)');
    await page.click('.picker-list button:nth-child(2)');
    await sent('select-model',{index:1,text:'Dictated text plus a note',revision:1,modelRevision:2});
    await page.waitForSelector('.model-popup',{hidden:true});

    history.push(turn(1,'user','Explain a state. <b>Plain user text</b>', {
      files:[{id:1,name:'Handwriting selection',image:true},{id:2,name:'Notebook: Quantum',image:false}],
      evidence:'Web search · DeepSeek\nhttps://example.org/paper',
    }), turn(2,'assistant',sample,{origin:'Custom · model-a',evidence:'Cited sources\nhttps://example.org/paper'}));
    await show('chat-rich', {
      status:'', draft:{revision:2,text:'',cursor:0}, files:[], evidence:'', model:'model-a', provider:'Custom',
      effort:{levels:['Auto','None','Minimal','Low','Medium','High','Extra High','Max','Ultra'],selected:6},modelRevision:3,models:undefined,
    });
    await page.waitForSelector('.assistant-content mjx-container', {timeout:60000});
    await page.waitForSelector('.assistant-content .md-diagram svg', {timeout:60000});
    assert(await page.$('.assistant-content table'));
    assert.equal(await page.$eval('.assistant .evidence a',a=>a.href),'https://example.org/paper','Sourced replies keep citation links');
    assert.equal(await page.$eval('.assistant', n => getComputedStyle(n).fontSize), '14px');
    assert.equal(await page.$$('.user-bubble b').then(nodes => nodes.length), 0, 'Plain user text stays literal');
    assert.equal(await page.$eval('.message-files img', n => n.alt), 'Handwriting selection');
    assert((await page.$eval('.message-files', n => n.textContent)).includes('Notebook: Quantum'));
    assert.equal(await page.evaluate(() => typeof window.pdfMake), 'undefined', 'Chat does not load the vector PDF compiler');
    const chatFonts = await page.evaluate(async () => {
      const style = document.documentElement.style;
      style.setProperty('--latin-font', 'CustomLatin');
      style.setProperty('--han-font', 'CustomHan');
      const reply = document.createElement('div');
      reply.className = 'assistant-content';
      document.body.append(reply);
      const retire = ScriflowMarkdown.chatTurn(reply, 'Chat 能量');
      for (let i = 0; i < 120 && !reply.querySelector('[data-han]'); i++)
        await new Promise(resolve => requestAnimationFrame(resolve));
      await document.fonts.ready;
      const result = [getComputedStyle(reply).fontFamily, getComputedStyle(reply.querySelector('[data-han]')).fontFamily,
        getComputedStyle(document.querySelector('.user-bubble')).fontFamily];
      retire(); reply.remove();
      style.removeProperty('--latin-font'); style.removeProperty('--han-font');
      return result;
    });
    assert(chatFonts[0].includes('CustomLatin') && chatFonts[1] === 'CustomHan' && chatFonts[2].includes('CustomLatin'));
    await page.click(selector('Add to note'));
    await sent('add-to-note', {index:1, pathRevision:revision});
    await page.click(selector('Read aloud'));
    await sent('speak', {index:1});
    await page.click(selector('Edit question'));
    await page.waitForSelector('textarea[aria-label="Edit question"]');
    await checkNoOutline('.edit-question textarea:focus');
    await page.click('.edit-question button[type=submit]');
    await sent('edit', {index:0, text:history[0].content});
    await page.click(selector('Regenerate reply'));
    await sent('regenerate', {index:1});
    await checkNoOutline(selector('Regenerate reply')+':focus');
    await page.evaluate(() => { window.firstReply = document.querySelector('.assistant-content'); });
    history.push(turn(3,'user','Summarize in Chinese'), turn(5,'assistant',
      '# 演化与测量\n\n中文 **粗体** 和 $\\ket{\\psi}$。\n\n\`\`\`mermaid\ngraph LR\n  A[State] --> B[Measure]\n\`\`\`',
      {origin:'DeepSeek · model-b'}));
    await show('chat-follow-up', {textSize:21, branches:[{ ids:[1,4] }],context:{used:2048,limit:0,summarized:1}});
    await page.waitForSelector('.context-meter');
    assert.match(await page.$eval('.context-meter',el=>el.textContent),/tokens · compacted/);
    await page.click('.context-meter');
    await sent('context',{pathRevision:revision,modelRevision:3});
    await page.waitForFunction(() => document.querySelectorAll('.assistant-content .md-diagram svg').length === 2);
    assert(await page.evaluate(() => window.firstReply === document.querySelector('.assistant-content')), 'Follow-up retains rendered turns');
    assert.equal(await page.$eval('.assistant', n => getComputedStyle(n).fontSize), '21px');
    await page.click(selector('Next version'));
    await sent('switch-branch', {index:0});
    await page.setViewport({width:252,height:290,deviceScaleFactor:2,isMobile:true,hasTouch:true});
    assert(await page.$(selector('Choose model, model-a, Custom, reasoning effort Extra High')), 'Effort follows custom model capabilities');
    assert(await page.evaluate(() => {
      const composer = document.querySelector('.composer').getBoundingClientRect();
      if (composer.left > 13 || Math.abs(composer.left - (innerWidth - composer.right)) > 1) return false;
      if (document.querySelector('.composer-actions').offsetHeight > 44) return false;
      return Array.from(document.querySelectorAll('.composer-actions button')).every(button => {
        const box = button.getBoundingClientRect();
        return box.left >= composer.left && box.right <= composer.right && box.bottom <= innerHeight;
      }) && document.documentElement.scrollWidth <= innerWidth;
    }), 'The narrow composer uses balanced insets and keeps every icon in the pane');
    await page.screenshot({path:path.join(output,'ai-chat-preview.png')});
    await page.tap('.model-picker');
    await page.waitForSelector('.model-popup');
    assert(await page.evaluate(()=>{
      const box=document.querySelector('.model-popup').getBoundingClientRect();
      const list=document.querySelector('.picker-list');
      const clip=list.getBoundingClientRect();
      const active=list.querySelector('[aria-checked=true]').getBoundingClientRect();
      return box.left>=0 && box.top>=0 && box.right<=innerWidth && box.bottom<=innerHeight &&
        list.scrollHeight>list.clientHeight && active.top>=clip.top-1 && active.bottom<=clip.bottom+1;
    }), 'Long menus scroll to the selected level inside a short, narrow pane');
    await page.screenshot({path:path.join(output,'narrow-effort-popup.png')});
    await page.touchscreen.tap(2,15);
    await page.waitForSelector('.model-popup',{hidden:true});
    await page.tap('.model-picker');
    history.length=0;
    await show('chat-basic', {context:undefined,onlineTools:false, branches:[], provider:'Custom', textSize:14, effort:undefined,modelRevision:4});
    await page.waitForSelector('.welcome');
    assert.equal(await page.$(selector('Dictate')), null, 'Basic chat has no DeepSeek actions');
    assert.equal(await page.$('.model-level, .model-popup'), null, 'Changing models clears the old effort menu');
    assert(await page.$(selector('Add attachments')), 'Basic chat keeps notebook attachments');
    await page.tap('.model-picker');
    await sent('model',{modelRevision:4});
    assert(await page.$('.model-popup[aria-label="Model"]'),'Models without effort open the model list directly');
    await page.touchscreen.tap(2,15);
    await sent('close-models',{modelRevision:4});
    await show('chatgpt', {chatGpt:true,nativeFiles:true,planActive:true,provider:'ChatGPT',model:'GPT-6.3 Astra',webSearch:false,
      effort:{levels:['Auto','Low','Medium','High','Extra High','Max','Ultra'],selected:5},modelRevision:5});
    await page.waitForSelector(selector('ChatGPT web search'));
    assert(await page.$(selector('Choose model, GPT-6.3 Astra, ChatGPT, reasoning effort Max')));
    assert.equal(await page.$eval('.model-name',b=>b.textContent),'6.3 Astra');
    assert.equal(await page.$eval('.model-level',b=>b.textContent),'Max');
    await page.evaluate(()=>{window.chatActions=[];});
    await page.click(selector('Set up DeepSeek dictation'));
    await sent('dictate', {revision:2});
    await page.click(selector('Add attachments'));
    await page.waitForSelector('.attachment-options');
    const nativeActions = async () => {
      assert.deepEqual(await page.$$eval('.attachment-options button',buttons=>buttons.map(b=>b.textContent)),
        ['Attach a notebook','Attach a file']);
      await page.click('.attachment-options button:nth-of-type(2)');
      await sent('attach-file');
    };
    await nativeActions();
    assert.equal(await page.$('.chatgpt-plan, .voice-provider'),null,'Billing has no permanent composer row');
    assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth &&
      document.querySelector('.composer').offsetHeight<=92));
    await page.evaluate(()=>{window.chatActions=[];});
    await page.click(selector('ChatGPT web search'));
    await sent('toggle-search');
    await page.setViewport({width:455,height:570,deviceScaleFactor:2,isMobile:true,hasTouch:true});
    history.push(turn(8,'user','Why does a density wave decay more slowly at long wavelengths?'),
      turn(9,'assistant','For diffusion, the density obeys $\\partial_t n = D\\nabla^2 n$. A sinusoidal mode with wave number $q$ evolves as\n\n$$n_q(t) = n_q(0)\\,e^{-Dq^2 t}.$$\n\nIts relaxation time is $\\tau_q=1/(Dq^2)$. **Doubling the wavelength** halves $q$, so the mode takes four times as long to decay.',
      {origin:'ChatGPT · GPT-6.3 Astra',usage:{input:800,output:90,cached:600,written:-1}}));
    await show('chatgpt-reply',{textSize:16,context:{used:1840,limit:92000,summarized:0}});
    await page.waitForSelector('.context-meter');
    assert.match(await page.$eval('.context-meter',el=>el.textContent),/Context ≈ 2%/);
    await page.waitForSelector('.assistant-content mjx-container[display="true"]');
    assert.equal(await page.$eval('.token-usage summary', el => el.textContent),'Tokens · 75% cached');
    await page.click('.token-usage summary');
    assert.equal(await page.$eval('.token-usage div', el => el.innerText),'Input 800 · Output 90 · Cache read 600');
    await page.click('.token-usage summary');
    await page.click(selector('Set up DeepSeek read aloud'));
    await sent('speak',{index:1,pathRevision:revision});
    await show('chatgpt-speech',{onlineTools:true});
    await page.waitForSelector(selector('Dictate with DeepSeek'));
    await page.evaluate(()=>{window.chatActions=[];});
    await page.click(selector('Add attachments'));
    await nativeActions();
    await page.click(selector('Dictate with DeepSeek'));
    await sent('dictate',{revision:2});
    await page.click(selector('Read aloud with DeepSeek'));
    await sent('speak',{index:1,pathRevision:revision});
    await page.evaluate(()=>{document.activeElement.blur();return document.fonts.ready});
    await page.screenshot({path:path.join(output,'chatgpt-preview.png')});
    const composerHeight=await page.$eval('.composer',form=>form.offsetHeight);
    await page.tap('.model-picker');
    await page.waitForSelector('.model-popup');
    assert.equal(await page.$eval('.composer',form=>form.offsetHeight),composerHeight,'Opening the menu keeps the composer height');
    assert.equal(await page.$eval('.picker-list [aria-checked=true]',b=>b.textContent),'Max');
    assert.equal(await page.$eval('.model-row small',b=>b.textContent),state.model);
    assert(await page.evaluate(()=>{
      const rows=Array.from(document.querySelectorAll('.picker-list button'),button=>button.getBoundingClientRect());
      const menu=document.querySelector('.model-popup').getBoundingClientRect();
      const label=document.querySelector('.model-picker').getBoundingClientRect();
      const mic=document.querySelector('.composer-right').getBoundingClientRect();
      return rows.length===7 && rows.every((row,i)=>!i||row.top>=rows[i-1].bottom) &&
        menu.width<innerWidth/2 && menu.right<=innerWidth && menu.bottom<=label.top &&
        mic.left-label.right===10;
    }), 'The compact vertical menu opens above the combined label next to the microphone');
    await page.screenshot({path:path.join(output,'chatgpt-effort-popup.png')});
    await page.tap('.model-row');
    await sent('model',{revision:2,modelRevision:5});
    await show('chatgpt-models',{models:[
      {model:state.model,provider:'ChatGPT',selected:true},
      {model:'deepseek-flash',provider:'DeepSeek',selected:false},
    ]});
    await page.waitForSelector('.picker-list [aria-checked=true] svg');
    assert.equal(await page.$eval('.model-row small',b=>b.textContent),'Using ChatGPT plan');
    await page.screenshot({path:path.join(output,'chatgpt-model-popup.png')});
    await page.keyboard.press('Escape');
    await sent('close-models',{modelRevision:5});
    await page.waitForSelector('.model-popup[aria-label="Intelligence"]');
    await page.tap('.model-row');
    await page.tap('.model-row');
    await sent('manage-usage',{modelRevision:5});
    await page.tap('.model-picker');
    await page.tap('.picker-list button:nth-child(3)');
    await sent('effort',{index:2,modelRevision:5,revision:2});
    await show('chatgpt-speaking',{speaking:1,models:undefined,effort:{...state.effort,selected:2},modelRevision:6});
    await page.waitForSelector(selector('Stop audio'));
    await page.click(selector('Stop audio'));
    await sent('speak',{index:1,pathRevision:revision});
    await show('chatgpt-finished',{speaking:-1,onlineTools:false});
    await show('chatgpt-limit',{status:'ChatGPT plan or app limit reached. Tap the chat title → Manage usage.'});
    await page.waitForSelector('.session-status');
    assert.equal(await page.$eval('.model-level',b=>b.textContent),'Medium');
    await show('chatgpt-offline',{planActive:false});
    await page.waitForFunction(()=>!document.querySelector('.search-toggle'));
    history.length=0;
    await show('chatgpt-switch',{chatGpt:false,provider:'Custom',status:'',effort:undefined,modelRevision:7});
    await page.waitForFunction(()=>!document.querySelector('.model-level'));
    assert.equal(await page.$('.model-level, .voice-button'),null);
    history.push(turn(6,'user','Test'),turn(7,'assistant',
      '<script>window.compromised=true</script><img src="https://invalid.example/chat.png" onerror="window.compromised=true">\n\n[unsafe](javascript:alert(1))\n\n**Safe reply**'));
    await show('chat-sanitized');
    await page.waitForSelector('.assistant-content strong');
    assert.equal(await page.evaluate(() => !!window.compromised),false);
    assert.equal(await page.$$eval('[onerror],a[href^="javascript:"]', nodes => nodes.length),0);
    assert((await page.$eval('.assistant-content', item => item.textContent)).includes('embedded image required'));
    assert.deepEqual(missing,[],`Missing local assets: ${missing}`);
    assert.deepEqual(egress,[],`Unexpected external request: ${egress}`);
    assert.deepEqual(errors,[],`Browser errors: ${errors}`);
    fs.writeFileSync(path.join(output,'renderer-qa.json'),JSON.stringify({ cases:16, main:main.info, math:math.info, clarity:clarity.info, cjk:cjk.info, missing,egress,errors,blockedAttackHandlers },null,2));
    console.log('Offline Markdown and unified chat: live reflow, icon composer, dictation UI, branch actions, notebook attachments, math, CJK, diagrams, and zero network egress passed.');
  } finally { await browser.close(); await new Promise(resolve => server.close(resolve)); }
})().catch(error => { console.error(error); process.exitCode=1; });
