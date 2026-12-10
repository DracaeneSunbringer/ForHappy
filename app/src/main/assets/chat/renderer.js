import {h,S,configure,preferences,send,safeUrl,decoHidden,setStream} from './runtime.js';
import {bubbleView,titleEl,badgeEl,uName,compactIdentity,decoAt} from './vendor/cosmetics.js';
import {communityClass,loadCommunitySkins} from './vendor/community-skins.js';
import {createChatBubbleVisibility} from './vendor/bubble-visibility.js';
import {attachTitleMotion,initializeTitleEffects} from './vendor/title-visuals.js';
import {avatarImage} from './vendor/avatar-view.js';

const viewport=document.getElementById('viewport'),list=document.getElementById('messages');
const older=document.getElementById('older'),newer=document.getElementById('newer'),bottom=document.getElementById('bottom');
let current=null,stream='',configKey='',endId=null,sticky=true,paint=0,command=0;
const nodes=new Map();
const motion=createChatBubbleVisibility({list,scrollRoot:viewport,isLive:()=>!!current?.foreground});
initializeTitleEffects(document);
window.addEventListener('error',e=>send('error',{message:e.message}));
const key=m=>m.id>0?'s:'+m.id:'l:'+m.localId;
const action=(type,m,extra={})=>send(type,{key:key(m),id:m.id,...extra});
function face(user,size=28){
 const name=user?.name||user?.nick||user?.username||'欢友',url=safeUrl(user?.avatar);
 const avatar=url?avatarImage(h,url,name,size):h('span',{class:'avatar',style:{width:size+'px',height:size+'px'}},name[0]);
 const cls=!decoHidden(user,'title')&&communityClass(decoAt(user,'chat')?.community?.frame,'frame');
 return cls?h('span',{class:'cskin-frame-wrap'+cls,style:{'--frame-size':size+'px'}},avatar):avatar;
}
function rich(text){
 const root=h('span');
 const re=/\[([A-Za-z0-9_-]{1,32}):([A-Za-z0-9_-]{1,48})\]|https?:\/\/[^\s<>]+|No\.(\d+)|#[\p{L}\p{N}_]+/gu;
 let start=0;
 for(const match of String(text||'').matchAll(re)){
  root.append(document.createTextNode(text.slice(start,match.index)));
  const token=match[0];
  if(match[1]){
   const img=h('img',{class:'fh-sticker',alt:token,loading:'lazy',src:`/stickers/${encodeURIComponent(match[1])}/${encodeURIComponent(match[2])}.webp`});
   img.onerror=()=>{if(img.dataset.fallback){img.replaceWith(document.createTextNode(token));return;}img.dataset.fallback='1';img.src=img.src.replace(/\.webp$/,'.png');};root.append(img);
  }else{
   const url=token.startsWith('http')?safeUrl(token):match[3]?`https://52dmeme.com/m/${match[3]}`:null;
   root.append(h('a',{href:url||'#',onclick:e=>{e.preventDefault();send(match[3]?'post':url?'link':'tag',match[3]?{id:Number(match[3])}:url?{url}:{tag:token.slice(1)});}},token));
  }
  start=match.index+token.length;
 }
 root.append(document.createTextNode(String(text||'').slice(start)));return root;
}
function message(m,previous){
 const user=m.user||{id:m.user_id,username:m.username,name:m.nick,avatar:m.avatar};
 const own=m.mine||user.id===S.me?.id;
 const cont=previous&&previous.user?.id===user.id&&previous.user?.username===user.username&&!m.system_kind&&!previous.system_kind&&m.created_at-previous.created_at<300;
 const row=h('div',{class:'cm-row','data-key':key(m)});
 if(m.system_kind){row.append(h('div',{class:'fh-system',onclick:()=>action('menu',m)},rich(m.body)));return row;}
 const who=!own&&preferences.cleanHideOthersNick?user.username||'欢友':user.name||user.nick||user.username||'欢友';
 const name=uName('button',user,{class:'cm-name',type:'button',onclick:()=>action('avatar',m)},who,'chat')[0];
 const main=h('div',{class:'cm-main'});
 const time=new Date(m.created_at*1000).toLocaleTimeString('zh-CN',{hour:'2-digit',minute:'2-digit',hour12:false});
 if(!cont)main.append(h('div',{class:'cm-head'},compactIdentity(user,'chat',name),h('time',null,time),m.floor&&h('span',{class:'cm-floor'},m.floor+'楼')));
 if(m.reply_to){const ref=m.reply_to;main.append(h('div',{class:'cm-ref-row'},h('button',{class:'cm-ref',type:'button',onclick:()=>send('jump',{id:ref.id})},h('strong',null,ref.name||ref.username||'引用'),rich(ref.body||ref.text||''))));}
 if(m.deleted)main.append(h('span',{class:'cm-gone'},'消息已撤回'));
 else{
  if(m.body){const text=h('div',bubbleView(user,'cm-text','chat',false,m.id),rich(m.body),m.edited&&h('span',{class:'cm-edited'},'（已编辑）'));main.append(text);}
  if(m.redpack){main.append(h('button',{class:'fh-redpack',type:'button',onclick:()=>action('redpack',m)},'🧧 ',m.redpack.title||m.redpack.text||'点击打开红包'));}
  if(m.media_expired)main.append(h('div',{class:'cm-gone'},'附件已超过七天，无法查看'));
  else for(const media of m.media?.length?m.media:m.image?[{u:m.image,w:m.width,h:m.height}]:[]){
   const url=safeUrl(media.u),video=safeUrl(media.v);
   if(media.k==='f'){if(url)main.append(h('a',{href:url,onclick:e=>{e.preventDefault();send('link',{url});}},media.n||'下载文件'));continue;}
   if(!url&&!video)continue;
   const blurred=media.b||preferences.blurAll;
   const image=url?h('img',{src:url,class:'fh-media'+(blurred?' fh-blurred':''),loading:'lazy',alt:video?'视频封面':'图片'}):h('span',null,'▶ 视频');
   main.append(h('button',{class:'fh-media-button',type:'button','aria-label':blurred?'点击显示模糊图片':video?'播放视频':'查看图片',onclick:()=>{
    if(image.classList.contains('fh-blurred')){image.classList.remove('fh-blurred');return;}
    send(video?'video':'image',video?{url:video,poster:url||''}:{url});
   }},image));
  }
  if(m.boosts?.length)main.append(h('div',{class:'cm-boosts'},m.boosts.map(b=>h('button',{...(preferences.cleanHideReplyFrames?{class:'cm-boost boost-sent'}:bubbleView(b,'cm-boost boost-sent'+(b.mine?' mine':''),'chat',true)),type:'button',onclick:()=>action('boost',m)},face(b,16),rich(b.text||'')))));
  if(m.reactions?.length)main.append(h('div',{class:'cm-rx'},m.reactions.map(r=>h('button',{type:'button',class:'cm-rx-item',onclick:()=>action('reaction',m,{emoji:r.emoji||r.e||''})},r.emoji||r.e||'',String(r.count||r.n||1)))));
  main.append(h('div',{class:'fh-tools'},h('button',{type:'button',onclick:()=>action('reply',m)},'回复'),h('button',{type:'button',onclick:()=>action('boost',m)},'回应'),h('button',{type:'button',onclick:()=>action('menu',m),'aria-label':'消息操作'},'•••'),m.reply_count>0&&h('button',{type:'button',onclick:()=>action('replies',m)},m.reply_count+' 条回复')));
 }
 if(m.deliveryState!=='sent')main.append(h('button',{class:'fh-status',type:'button',onclick:()=>m.deliveryState==='failed'&&action('retry',m)},m.deliveryState==='failed'?'发送失败，点击重试':'发送中…'));
 const avatar=h('div',{class:'cm-side'},cont?h('time',null,time):h('button',{type:'button',onclick:()=>action('avatar',m),style:{background:'none',border:0,padding:0}},face(user)));
 row.append(h('div',{class:'cm-msg'+(own?' mine':'')+(cont?' cont':''),'data-msg':m.id},avatar,main));
 row.addEventListener('contextmenu',e=>{e.preventDefault();action('menu',m)});
 return row;
}
function atBottom(){return viewport.scrollHeight-viewport.scrollTop-viewport.clientHeight<36;}
function notify(){
 cancelAnimationFrame(paint);paint=requestAnimationFrame(()=>requestAnimationFrame(()=>{
  const near=atBottom()&&endId===null&&current?.foreground;bottom.hidden=near||current?.history;
  const last=current?.messages?.filter(m=>m.id>0).at(-1)?.id||0;
  send('viewport',{bottom:near,lastId:near?last:0});
 }));
}
viewport.addEventListener('scroll',()=>{sticky=atBottom();notify();},{passive:true});
new ResizeObserver(()=>{if(sticky&&endId===null&&current?.scrollPolicy!=='manual')viewport.scrollTop=viewport.scrollHeight;notify();}).observe(list);
function render(payload){
 setStream(payload.groupId,payload.history);
 const nextStream=payload.groupId+':'+!!payload.history;
 const changedStream=stream!==nextStream;
 if(changedStream){stream=nextStream;endId=null;sticky=!payload.history;nodes.clear();list.replaceChildren();}
 const nextConfig=JSON.stringify([payload.me,payload.preferences,payload.dark,payload.catalogs]);
 const rebuild=nextConfig!==configKey;configKey=nextConfig;configure(payload);
 document.documentElement.dataset.theme=payload.dark?'dark':'light';
 document.documentElement.style.colorScheme=payload.dark?'dark':'light';
 document.documentElement.dataset.pageHidden=String(!payload.foreground);
 document.documentElement.dataset.bubbleMotion=payload.preferences?.cleanPauseOrnaments?'pause':'auto';
 document.documentElement.style.setProperty('--fh-top',payload.topPadding+'px');
 document.documentElement.style.setProperty('--fh-bottom',payload.bottomPadding+'px');
 const anchor=[...list.children].find(el=>el.getBoundingClientRect().bottom>viewport.getBoundingClientRect().top);
 const anchorKey=anchor?.dataset.key,offset=anchor?.getBoundingClientRect().top;
 const oldLast=current?.messages?.at(-1),newLast=payload.messages.at(-1);
 const newOwn=newLast?.localId&&newLast.localId!==oldLast?.localId&&newLast.mine;
 const follow=!payload.history&&(changedStream||newOwn||payload.scrollPolicy==='auto'||(sticky&&payload.scrollPolicy!=='manual'));
 current=payload;
 const all=payload.messages;let end=endId===null?all.length:all.findIndex(m=>key(m)===endId)+1;
 if(end<=0)end=all.length;
 const newCommand=payload.command?.sequence&&payload.command.sequence!==command;
 if(newCommand){
  command=payload.command.sequence;
  if(payload.command.id>0){const idx=all.findIndex(m=>m.id===payload.command.id);if(idx>=0){end=Math.min(all.length,idx+100);endId=end===all.length?null:key(all[end-1]);}}
  else{end=all.length;endId=null;sticky=true;}
 }
 const start=Math.max(0,end-200),keep=new Set();
 let previous=null;
 for(let i=start;i<end;i++){
  const m=all[i],k=key(m),fingerprint=JSON.stringify([m,previous?.user,previous?.created_at]);keep.add(k);
  let cached=nodes.get(k);
  if(rebuild||!cached||cached.fingerprint!==fingerprint){const el=message(m,previous);if(cached)cached.el.replaceWith(el);cached={el,fingerprint};nodes.set(k,cached);}
  const at=list.children[i-start];if(at!==cached.el)list.insertBefore(cached.el,at||null);
  previous=m;
 }
 for(const [k,item]of nodes)if(!keep.has(k)){item.el.remove();nodes.delete(k);}
 older.hidden=start===0&&!payload.hasOlder;older.disabled=payload.loading;
 older.textContent=payload.loading?'正在加载…':start>0?'查看更早消息':'加载更早消息';
 newer.hidden=end>=all.length&&!payload.hasNewer;
 older.onclick=()=>{if(start>0){endId=key(all[Math.max(0,end-101)]);sticky=false;render(current);}else send('older');};
 newer.onclick=()=>{if(end<all.length){const n=Math.min(all.length,end+100);endId=n===all.length?null:key(all[n-1]);render(current);}else send('newer');};
 const target=payload.command?.id>0?nodes.get('s:'+payload.command.id)?.el:null;
 if(target&&newCommand){target.scrollIntoView({block:'center'});target.classList.add('fh-highlight');setTimeout(()=>target.classList.remove('fh-highlight'),2000);}
 else if((follow||newCommand&&payload.command.id===0)&&endId===null){viewport.scrollTop=viewport.scrollHeight;sticky=true;}
 else if(anchorKey&&nodes.has(anchorKey))viewport.scrollTop+=nodes.get(anchorKey).el.getBoundingClientRect().top-offset;
 for(const el of list.querySelectorAll('.cm-text,.cm-boost'))attachTitleMotion(el);
 motion.refresh();notify();
}
bottom.onclick=()=>{endId=null;sticky=true;render(current);viewport.scrollTop=viewport.scrollHeight;notify();};
window.ForHappyChat={render,scrollTo:(id=0)=>render({...current,command:{sequence:command+1,id}})};
document.addEventListener('visibilitychange',()=>motion.refresh());
setInterval(()=>{if(current?.foreground)void loadCommunitySkins().catch(()=>{});},60000);
send('ready');
