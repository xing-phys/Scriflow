// Both sides of the font bridge, including a file opened with scripting disabled.
const fs=require('fs'),path=require('path'),os=require('os'),assert=require('assert/strict');
const {execFileSync}=require('child_process');
const {pathToFileURL}=require('url');
const root=path.resolve(__dirname,'..');
const puppeteer=require(path.join(root,'.tools/markdown-renderer/node_modules/puppeteer-core'));
const source=fs.readFileSync(path.join(root,'renderer/browser/font.js'),'utf8').replaceAll('export ','');
const en='font-11111111-1111-4111-8111-111111111111',zh='font-22222222-2222-4222-8222-222222222222';
const files=new Map([[en,fs.readFileSync(path.join(root,'app/src/main/res/font/scriflow_chalk_dates.ttf'))],
  [zh,fs.readFileSync(path.join(root,'app/src/main/res/font/scriflow_lunar_zhao.ttf'))]]);
const chunk=({id,offset})=>({type:'font-data',id,offset,size:files.get(id).length,
  data:files.get(id).subarray(offset,offset+192*1024).toString('base64')});
(async()=>{
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'scriflow-fonts-'));
  const file=path.join(dir,'page.html'),html='<!doctype html><meta charset=utf-8><style>.katex{font-family:KaTeX_Main}</style>'+
    '<p>English 中文</p><p lang="zh">中文 English</p><code>code</code><span class=katex>q</span><script>window.ran=true</script>';
  const snapshot=html.replace('<meta charset=utf-8>',`<html><head><meta charset=utf-8><meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; font-src data:; script-src 'none'">`)
    .replace('</style>', '</style></head><body>')+'</body></html>';
  fs.writeFileSync(file,html);
  let browser;
  try{
    browser=await puppeteer.launch({executablePath:process.env.CHROME_BIN||'/usr/bin/google-chrome',headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});
    for(const offline of [false,true]){
      const page=await browser.newPage();
      await page.setJavaScriptEnabled(!offline);
      await page.setOfflineMode(true);
      await page.goto(pathToFileURL(file).href);
      const queue=[];
      let send;
      if(offline){
        fs.writeFileSync(file,snapshot);
        const display=path.join(dir,'display.html');
        const font=id=>id===en?path.join(root,'app/src/main/res/font/scriflow_chalk_dates.ttf'):
          id===zh?path.join(root,'app/src/main/res/font/scriflow_lunar_zhao.ttf'):'';
        send=async ({id,chinese})=>{
          execFileSync('java',['-cp',path.join(root,'build/host-tests'),'org.eink.inkprobe.notebook.NotebookMhtmlDisplayFixture',
            file,display,id,chinese,font(id),font(chinese)]);
          await page.goto(pathToFileURL(display).href);
        };
      }else{
        await page.evaluate(source+'\nwindow.requests=[];const port={postMessage:m=>requests.push(m)};window.send=m=>fontMessage(port,m);');
        send=async m=>queue.push(...await page.evaluate(async x=>{await send(x);return requests.splice(0);},m));
      }
      const choose=async(id,chinese)=>{
        await send({type:'font',id,chinese});
        while(queue.length){const q=queue.shift();assert.equal(q.type,'font-read');await send(chunk(q));}
        return page.evaluate(async()=>{
          await Promise.all([...document.fonts].map(f=>f.load()));
          return {families:[...document.querySelectorAll('p,code,.katex')].map(p=>getComputedStyle(p).fontFamily),
            ranges:[...document.fonts].map(f=>f.unicodeRange),ran:!!window.ran};
        });
      };
      let result=await choose(en,zh);
      assert.equal(result.ran,!offline);
      assert.equal(result.ranges.length,2);
      assert(result.ranges.some(r=>r.includes('2E7F'))&&result.ranges.some(r=>r.includes('2E80')));
      if (offline) {
        assert.deepEqual(result.families.slice(0,2),['ReadingEn, ReadingZh','ReadingEn, ReadingZh']);
        const shared=await choose(en,en);
        assert.equal(shared.ranges.length,1);
        assert.equal(shared.families[1],'ReadingEn');
      } else assert(result.families.slice(0,2).every(f=>f.match(/ScriflowReading/g)?.length===2));
      assert.deepEqual(result.families.slice(2),['monospace','KaTeX_Main']);
      result=await choose('sans-serif','serif');
      assert.deepEqual(result.families.slice(0,2),['sans-serif','serif']);
      result=await choose('site','site');assert.equal(result.ranges.length,0);
      assert.equal(fs.readFileSync(file,'utf8'),offline?snapshot:html);
      if(!offline){
        const cdp=await page.createCDPSession();
        const {data}=await cdp.send('Page.captureSnapshot',{format:'mhtml'});
        const original=path.join(dir,'original.mht'),styled=path.join(dir,'display.mht');
        fs.writeFileSync(original,data);
        execFileSync('java',['-cp',path.join(root,'build/host-tests'),'org.eink.inkprobe.notebook.NotebookMhtmlDisplayFixture',
          original,styled,path.join(root,'app/src/main/res/font/scriflow_chalk_dates.ttf'),
          path.join(root,'app/src/main/res/font/scriflow_lunar_zhao.ttf')]);
        await page.setJavaScriptEnabled(false);
        await page.goto(pathToFileURL(styled).href);
        const legacy=await page.evaluate(async()=>{
          await Promise.all([...document.fonts].map(f=>f.load()));
          return [document.fonts.size,document.querySelector('p').textContent,getComputedStyle(document.querySelector('p')).fontFamily];
        });
        assert.deepEqual(legacy,[2,'English 中文','ReadingEn, ReadingZh']);
        assert.equal(fs.readFileSync(original,'utf8'),data);
      }
      await page.close();
    }
    console.log('Browser typography passed mixed scripts, font changes, code/math, and script-disabled offline CSS.');
  }finally{if(browser)await browser.close();fs.rmSync(dir,{recursive:true,force:true});}
})().catch(e=>{console.error(e);process.exitCode=1;});
