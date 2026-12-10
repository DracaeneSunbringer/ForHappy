export const S={me:null};
export let preferences={};
export function configure(payload){
 Object.assign(S,{officialTitles:[],guessRewards:[],luckRewards:[],rankRewards:[],activityRewards:[],farmBadges:[]});
 const c=payload.catalogs||{};
 for(const [key,remote] of Object.entries({officialTitles:'official_titles',guessRewards:'guess_rewards',luckRewards:'luck_rewards',rankRewards:'rank_rewards',activityRewards:'activity_rewards',farmBadges:'farm_badges'}))S[key]=c[remote]||[];
 S.me=payload.me;preferences=payload.preferences||{};
}
export function h(tag,attrs,...children){
 const el=document.createElement(tag);
 for(const [key,value] of Object.entries(attrs||{})){
  if(value===null||value===undefined||value===false)continue;
  if(key==='html'){el.innerHTML=value;continue;} // Only upstream static artwork uses this.
  if(key==='style'&&typeof value==='object'){for(const [k,v]of Object.entries(value))if(v!=null)el.style.setProperty(k.replace(/[A-Z]/g,x=>'-'+x.toLowerCase()),v);continue;}
  if(key.startsWith('on')&&typeof value==='function'){el.addEventListener(key.slice(2),value);continue;}
  el.setAttribute(key,value===true?'':String(value));
 }
 for(const child of children.flat(Infinity))if(child!==null&&child!==undefined&&child!==false)el.append(child instanceof Node?child:document.createTextNode(String(child)));
 return el;
}
export function decoHidden(user,kind){
 if(preferences.clean)return true;
 const own=S.me&&(user?.id===S.me.id||user?.username===S.me.username);
 if(own)return false;
 return !!({title:preferences.cleanHideOthersStyles,badge:preferences.cleanHideOthersBadges,fancy:preferences.cleanHideOthersNick,css:preferences.cleanHideOthersStyles})[kind];
}
export function bubblePartHidden(part){
 return !!preferences.clean||preferences.blockedCosmeticKeys?.includes(part.key)||
   (!part.own&&(preferences.cleanHideBubbles||part.key==='custom'&&preferences.cleanHideOthersStyles));
}
export let stream={};
export function setStream(groupId,history){stream={groupId,history:!!history};}
export function send(type,data={}){window.ForHappyChatEvents?.postMessage(JSON.stringify({type,...stream,...data}));}
export function safeUrl(raw){
 if(typeof raw!=='string'||!raw.trim())return null;
 try{const u=new URL(raw,location.href);return ['https:','http:'].includes(u.protocol)?u.href:null;}catch{return null;}
}
