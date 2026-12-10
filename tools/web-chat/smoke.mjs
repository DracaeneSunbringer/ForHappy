import fs from 'node:fs';
import path from 'node:path';
import http from 'node:http';
import {fileURLToPath} from 'node:url';
import {spawn} from 'node:child_process';
import assert from 'node:assert/strict';
const here=path.dirname(fileURLToPath(import.meta.url));
const assets=path.resolve(here,'../../app/src/main/assets/chat');
const output=path.resolve(process.argv[2]);fs.mkdirSync(output,{recursive:true});
const chromePath=process.argv[3]||'C:/Users/luoyu/AppData/Local/Google/Chrome/Application/chrome.exe';
const sha='a'.repeat(64);
const fixture=process.argv[4]?JSON.parse(fs.readFileSync(process.argv[4],'utf8')):{entries:[],responses:{}};
const rules={
 'contract-important':'.cskin-bubble-contract-important{background-color:red!important;background-color:blue}',
 'contract-theme':'.cskin-bubble-contract-theme{background-color:red}@media(prefers-color-scheme:dark){.cskin-bubble-contract-theme{background-color:blue}}',
 'contract-motion':'.cskin-bubble-contract-motion{background-color:red}@media(prefers-reduced-motion:no-preference){.cskin-bubble-contract-motion{animation:contract-move 30s linear infinite}}@keyframes contract-move{from{transform:translateX(0)}to{transform:translateX(10px)}}',
 'contract-height':'.cskin-bubble-contract-height{background:red;min-height:160px}',
 'contract-frame':'.cskin-frame-contract-frame::after{content:"";position:absolute;inset:-18%;border:3px solid red;border-radius:50%;background:linear-gradient(transparent,blue)}',
};
const entries=Object.keys(rules).map(id=>({id,name:id,components:{[id==='contract-frame'?'frame':'bubble']:{type:'text/css',sha256:sha}}}));
entries.push({id:'contract-image',name:'Image contract',components:{bubble:{type:'image/png',sha256:sha,width:128,height:128,slice:[6,6,6,6]}}});
const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jOuoAAAAASUVORK5CYII=','base64');
const requests=[];
const server=http.createServer((req,res)=>{
 const pathname=new URL(req.url,'http://localhost').pathname;requests.push(pathname);
 if(pathname==='/api/community-skins'){res.setHeader('Content-Type','application/json');res.end(JSON.stringify({entries:[...entries,...fixture.entries],archived:[]}));return;}
 if(fixture.responses[pathname]){const r=fixture.responses[pathname];res.setHeader('Content-Type',r.type);res.end(r.text??Buffer.from(r.base64,'base64'));return;}
 if(pathname.startsWith('/api/community-skins/css/')){res.setHeader('Content-Type','text/css');res.end(rules[pathname.split('/')[4]]||'');return;}
 if(pathname.startsWith('/api/community-skins/image/')){res.setHeader('Content-Type','image/png');res.end(png);return;}
 const relative=pathname.replace(/^\/__forhappy_chat__\//,'');
 const file=path.resolve(assets,relative);
 if(file.startsWith(assets+path.sep)&&fs.existsSync(file)&&fs.statSync(file).isFile()){
  res.setHeader('Content-Type',file.endsWith('.js')?'text/javascript':file.endsWith('.css')?'text/css':file.endsWith('.html')?'text/html':'text/plain');res.end(fs.readFileSync(file));return;
 }
 // Assets absent from the source snapshot do not contact the live site in this test.
 res.setHeader('Content-Type',pathname.endsWith('.css')?'text/css':'image/png');res.end(pathname.endsWith('.css')?'':png);
});
await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
const url=`http://127.0.0.1:${server.address().port}/__forhappy_chat__/index.html`;
const profile=fs.mkdtempSync(path.join(output,'chrome-profile-'));
const chrome=spawn(chromePath,['--headless=new','--remote-debugging-port=0',`--user-data-dir=${profile}`,'--no-first-run','--disable-background-networking','about:blank'],{windowsHide:true,stdio:['ignore','ignore','pipe']});
chrome.stderr.pipe(fs.createWriteStream(path.join(output,'chrome.log')));
const pause=ms=>new Promise(r=>setTimeout(r,ms));let socket;
const errors=[],checks=[];
try{
 const portFile=path.join(profile,'DevToolsActivePort');
 for(let i=0;!fs.existsSync(portFile);i++){if(i>100)throw Error('Chrome startup timeout');await pause(100);}
 const [port,route]=fs.readFileSync(portFile,'utf8').trim().split(/\r?\n/);
 socket=new WebSocket(`ws://127.0.0.1:${port}${route}`);await new Promise((r,j)=>{socket.onopen=r;socket.onerror=j});
 const pending=new Map();let next=1;
 socket.onmessage=e=>{const data=JSON.parse(e.data);if(data.method==='Runtime.exceptionThrown')errors.push(data.params.exceptionDetails);if(!data.id)return;const p=pending.get(data.id);if(!p)return;clearTimeout(p.timer);pending.delete(data.id);data.error?p.reject(Error(JSON.stringify(data.error))):p.resolve(data.result);};
 const send=(method,params={},sessionId)=>new Promise((resolve,reject)=>{const id=next++,timer=setTimeout(()=>reject(Error('CDP timeout '+method)),15000);pending.set(id,{resolve,reject,timer});socket.send(JSON.stringify({id,method,params,...sessionId?{sessionId}:{}}));});
 const {targetId}=await send('Target.createTarget',{url:'about:blank'});
 const {sessionId}=await send('Target.attachToTarget',{targetId,flatten:true});
 const cdp=(method,params={})=>send(method,params,sessionId);
 const evaluate=async expression=>{const r=await cdp('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});if(r.exceptionDetails)throw Error(JSON.stringify(r.exceptionDetails));return r.result.value;};
 await cdp('Runtime.enable');
 await cdp('Page.enable');
 await cdp('Page.addScriptToEvaluateOnNewDocument',{source:'window.events=[];window.ForHappyChatEvents={postMessage:s=>events.push(JSON.parse(s))};'});
 await cdp('Emulation.setDeviceMetricsOverride',{width:412,height:860,deviceScaleFactor:1,mobile:true});
 await cdp('Emulation.setEmulatedMedia',{features:[{name:'prefers-color-scheme',value:'light'},{name:'prefers-reduced-motion',value:'no-preference'}]});
 await cdp('Page.navigate',{url});
 for(let i=0;!await evaluate('!!window.ForHappyChat');i++){if(i>150)throw Error('Renderer did not boot: '+JSON.stringify(errors));await pause(100);}
 const messages=entries.map((e,i)=>({id:i+1,user_id:i+1,user:{id:i+1,username:'user'+i,name:'Test '+i,deco:{sc:'all',community:{[e.id==='contract-frame'?'frame':'bubble']:e.id}}},body:'通用测试 <img src=x onerror=alert(1)>\n下一行',created_at:1000+i*400,mine:false,deliveryState:'sent',reactions:[]}));
 const payload={groupId:1,messages,me:null,catalogs:{},preferences:{},dark:false,foreground:true,history:false,hasOlder:false,hasNewer:false,loading:false,scrollPolicy:'smart',topPadding:12,bottomPadding:12};
 await evaluate(`ForHappyChat.render(${JSON.stringify(payload)})`);
 // Bring each row on screen because upstream deliberately loads cosmetics lazily.
 for(const m of messages){await evaluate(`document.querySelector('[data-msg="${m.id}"]').scrollIntoView()`);await pause(150);}
 const actual=await evaluate(`(()=>{const css=id=>getComputedStyle(document.querySelector('.cskin-bubble-'+id));return {important:css('contract-important').backgroundColor,theme:css('contract-theme').backgroundColor,motion:css('contract-motion').animationName,height:css('contract-height').minHeight,image:css('contract-image').borderRightWidth,frame:getComputedStyle(document.querySelector('.cskin-frame-contract-frame'),'::after').borderRightWidth,injected:!!document.querySelector('.cm-text img[src="x"]')};})()`);
 assert.deepEqual(actual,{important:'rgb(255, 0, 0)',theme:'rgb(255, 0, 0)',motion:'contract-move',height:'160px',image:'6px',frame:'3px',injected:false});checks.push('six generic cosmetics and safe text rendering');
 await cdp('Emulation.setEmulatedMedia',{features:[{name:'prefers-color-scheme',value:'dark'},{name:'prefers-reduced-motion',value:'reduce'}]});
 assert.equal(await evaluate(`getComputedStyle(document.querySelector('.cskin-bubble-contract-theme')).backgroundColor`),'rgb(0, 0, 255)');
 assert.equal(await evaluate(`getComputedStyle(document.querySelector('.cskin-bubble-contract-motion')).animationName`),'none');checks.push('dark and reduced-motion media');
 await evaluate(`document.querySelector('.fh-tools button').click()`);
 assert.equal(await evaluate(`events.some(e=>e.type==='reply'&&e.id===1)`),true);checks.push('reply action maps back to message');
 const many=Array.from({length:450},(_,i)=>({...messages[0],id:i+1,body:'Message '+i,user:{id:1,username:'plain'},created_at:2000+i,localId:null}));
 await evaluate(`ForHappyChat.render(${JSON.stringify({...payload,groupId:2,messages:many})})`);
 assert.equal(await evaluate('document.querySelectorAll(".cm-row").length'),200);
 await evaluate('document.getElementById("older").click()');
 assert.equal(await evaluate('Number(document.querySelector(".cm-msg").dataset.msg)'),151);
 assert.equal(await evaluate('document.querySelectorAll(".cm-row").length'),200);checks.push('bounded history window and older paging');
 await evaluate(`ForHappyChat.render(${JSON.stringify({...payload,groupId:6,messages:many,scrollPolicy:'manual'})})`);
 await pause(100);
 const manualTop=await evaluate('document.getElementById("viewport").scrollTop');
 await evaluate(`ForHappyChat.render(${JSON.stringify({...payload,groupId:6,messages:[...many,{...many[0],id:451,body:'New peer message'}],scrollPolicy:'manual'})})`);
 await pause(100);
 const manualAfter=await evaluate('document.getElementById("viewport").scrollTop');
 assert.ok(manualAfter<=manualTop+1,'Manual scroll must not follow an incoming message');
 await evaluate(`ForHappyChat.render(${JSON.stringify({...payload,groupId:6,messages:many,foreground:false})})`);
 await pause(100);
 assert.equal(await evaluate(`events.filter(e=>e.type==='viewport').at(-1).lastId`),0);checks.push('manual scroll and background viewport cannot mark new messages read');
 await evaluate(`ForHappyChat.render(${JSON.stringify({...payload,groupId:3,messages:[{...messages[0],body:'Account B',id:999}]})})`);
 assert.equal(await evaluate('document.querySelectorAll(".cm-row").length'),1);checks.push('stream switch clears previous rows');
 await cdp('Emulation.setEmulatedMedia',{features:[{name:'prefers-color-scheme',value:'light'},{name:'prefers-reduced-motion',value:'no-preference'}]});
 const titleIds=await evaluate(`import('./vendor/title-collection.js').then(m=>m.TITLE_COLLECTION.map(x=>x.id))`);
 for(const [index,id]of titleIds.entries()){
  const user={id:100,username:'title',name:'Title',deco:{sc:'all',ft:id,fn:5200,fl:5200}};
  const msg={...messages[0],id:2000+index,user,body:'完整上游称号效果',boosts:[{...user,text:'回应框'}]};
  await evaluate(`ForHappyChat.render(${JSON.stringify({...payload,groupId:4,messages:[msg]})})`);
 }
 checks.push(`${titleIds.length} built-in title DOM and motion adapters`);
 for(const [index,entry]of fixture.entries.entries()){
  const community=Object.fromEntries(Object.keys(entry.components).map(kind=>[kind,entry.id]));
  const user={id:101,username:'community',name:'Community',deco:{sc:'all',community}};
  const msg={...messages[0],id:3000+index,user,body:'新投稿通用样式验证',boosts:[{...user,text:'回应框'}]};
  await evaluate(`ForHappyChat.render(${JSON.stringify({...payload,groupId:5,messages:[msg]})})`);
  await pause(120);
  const missing=await evaluate(`(()=>{const id=${JSON.stringify(entry.id)},kinds=${JSON.stringify(Object.keys(entry.components))};return kinds.filter(kind=>!document.querySelector('.cskin-'+kind+'-'+id));})()`);
  assert.deepEqual(missing,[],`Missing DOM for ${entry.id}`);
 }
 if(fixture.entries.length)checks.push(`${fixture.entries.length} complete community sets from catalog revision ${fixture.revision}`);
 await pause(250);
 assert.equal(await evaluate(`events.filter(e=>e.type==='error').length`),0,JSON.stringify(await evaluate(`events.filter(e=>e.type==='error')`)));
 assert.equal(errors.length,0,JSON.stringify(errors));
 const screenshot=await cdp('Page.captureScreenshot',{format:'png'});fs.writeFileSync(path.join(output,'renderer.png'),Buffer.from(screenshot.data,'base64'));
 fs.writeFileSync(path.join(output,'results.json'),JSON.stringify({passed:true,checks,actual,errors,requests},null,2));
 console.log(JSON.stringify({passed:true,checks,actual},null,2));
 await send('Browser.close');
}catch(e){fs.writeFileSync(path.join(output,'failure.json'),JSON.stringify({error:String(e),errors,requests},null,2));throw e;}
finally{socket?.close();if(chrome.exitCode===null)chrome.kill();server.closeAllConnections();server.close();}
