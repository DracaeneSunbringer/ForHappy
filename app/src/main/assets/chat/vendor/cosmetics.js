// Extracted from jinhuan app.js; see NOTICE.md. Do not hand-edit.
import {h, S, decoHidden, bubblePartHidden} from '../runtime.js';
import {communityClass,communityName} from './community-skins.js';
import {TITLE_COLLECTION,titleStage,TITLE_MAX_LEVEL,chickengunSize} from './title-collection.js';
import {titleVisualClass,titleBadgeSource} from './title-visuals.js';
import {shiguangNameplate,shiguangSticker} from './shiguang-host.js';
import {titleSymbol} from './title-symbols.js';
import {badgeArt} from './badge-art.js';
import {PERSONAL_TITLES as LEGACY_PERSONAL_TITLES} from './personal-catalog.js';
import {PERSONAL_V2_TITLES} from './personal-v2-catalog.js';
import {OWNER52_ID,OWNER52_TITLE,OWNER52B_ID,OWNER52B_TITLE,owner52Identity,owner52Badge} from './owner52.js';
const PERSONAL_TITLES = { ...LEGACY_PERSONAL_TITLES, ...PERSONAL_V2_TITLES, [OWNER52_ID]:OWNER52_TITLE, [OWNER52B_ID]:OWNER52B_TITLE };
const isOwner52Suit=id=>id===OWNER52_ID||id===OWNER52B_ID;
const nameCls = (u, base = '') => (base + (decoHidden(u, 'fancy') ? '' : u?.is_admin ? ' admin-name fancy-name' : u?.fancy ? ' fancy-name' : '')).trim();
function decoAt(u, where) {
  const d = u?.deco
  if (!d) return null
  if (where !== 'card' && d.sc && d.sc !== 'all' && d.sc !== where) return null
  return d
}
const CSS_PROP_RE = /^(color|background|background-color|background-image|box-shadow|text-shadow|font-weight|font-style|letter-spacing|padding|opacity|filter|border(-(top|right|bottom|left))?(-(color|width|style))?|border(-(top|bottom)-(left|right))?-radius)$/;
const CSS_BAD_RE = /url|expression|script|import|behavior|binding|attr|var|env|image-set|element|calc|fixed|absolute|sticky|z-index|content|\d(vw|vh|vmin|vmax|cm|mm|in|pt|pc|q|ch|ex)\b/;
const CSS_FN_COLOR = ['rgb', 'rgba', 'hsl', 'hsla'];
const CSS_FN_GRAD = ['linear-gradient', 'radial-gradient', 'conic-gradient', 'repeating-linear-gradient', 'repeating-radial-gradient', 'repeating-conic-gradient'];
const CSS_FN_FILTER = ['hue-rotate', 'saturate', 'brightness'];
function cleanCss(v) {
  if (typeof v !== 'string') return ''
  const s = v.slice(0, 600).replace(/\/\*[\s\S]*?(\*\/|$)/g, '').replace(/[{}<>\\@]/g, '')
  const out = []
  for (const part of s.split(';')) {
    const i = part.indexOf(':')
    if (i < 0) continue
    const p = part.slice(0, i).trim().toLowerCase()
    const val = part.slice(i + 1).trim().replace(/\s+/g, ' ').toLowerCase()
    if (!CSS_PROP_RE.test(p) || !val || val.length > 240) continue
    if (!/^[a-z0-9#%., ()/+-]+$/.test(val) || CSS_BAD_RE.test(val)) continue
    const fns = [...val.matchAll(/([a-z-]+)\(/g)].map((m) => m[1])
    const okFn = p === 'filter' ? CSS_FN_FILTER : p === 'background' || p === 'background-image' ? [...CSS_FN_COLOR, ...CSS_FN_GRAD] : CSS_FN_COLOR
    if (!fns.every((f) => okFn.includes(f))) continue
    if (p === 'filter' && !/^((hue-rotate|saturate|brightness)\([0-9.]+(deg|%)?\) ?)+$/.test(val)) continue
    if (p === 'background-image' && !fns.some((f) => CSS_FN_GRAD.includes(f))) continue
    if (p === 'opacity' && !(/^[0-9.]+$/.test(val) && +val >= 0.6 && +val <= 1)) continue
    if ((p === 'padding' || p === 'letter-spacing' || /width$/.test(p)) && val.includes('%')) continue
    if ([...val.matchAll(/(\d*\.?\d+)(px|r?em)/g)].some((m) => +m[1] > (m[2] === 'px' ? 24 : 2))) continue
    out.push(`${p}: ${val}`)
    if (out.length >= 16) break
  }
  const r = out.join('; ')
  return r.length <= 600 ? r : ''
}
const UCSS = new Map();
let ucssSheet = null;
function ucssCls(css, base) {
  const c = cleanCss(css)
  if (!c) return ''
  const key = base + '|' + c
  if (!UCSS.has(key)) {
    let x = 5381
    for (let i = 0; i < key.length; i++) x = ((x << 5) + x + key.charCodeAt(i)) >>> 0
    const cls = 'ucss-' + x.toString(36)
    UCSS.set(key, cls)
    ucssSheet ||= document.head.appendChild(h('style', { id: 'ucss' }))
    ucssSheet.append(`.${base}.${cls}{${c.split('; ').map((d) => d + ' !important').join(';')}}\n`)
  }
  return ' ' + UCSS.get(key)
}
const userCss = (u, k, base, where) => { const d = decoAt(u, where); return d?.[k] && !decoHidden(u, 'css') ? ucssCls(d[k], base) : '' };
const OFFICIAL_ART = {
  serene: '<ellipse cx="16" cy="6" rx="9" ry="3"/><path d="M7 16q9 14 18 0M9 15l4 1m6 0 4-1M16 23v4m-4-1h8"/>',
  gentleman: '<path d="M7 10 4 3l9 4m12 3 3-7-9 4M16 27S3 20 3 13c0-7 10-8 13-2 3-6 13-5 13 2 0 7-13 14-13 14Z"/><path d="m8 16 4 2m8 0 4-2m-12 6q4 2 8 0"/>',
  coder: '<rect x="3" y="5" width="26" height="22" rx="3"/><path d="M3 11h26M7 8h1m3 0h1m-1 7-4 4 4 4m10-8 4 4-4 4m-3-9-4 10"/>',
  banana: '<path d="M23 4C30 19 17 31 5 25c9-1 16-8 17-18l-1-3Zm-1 5C17 18 10 19 5 18m0 0 3 7M7 8 5 6m4-1V2"/><path d="m18 18 1 1m3-3 1 1m-5 5q3 2 5-2"/>',
  peach: '<path d="M16 10C7 4 1 13 5 22s15 9 21 1c7-9-1-17-10-13Z"/><path d="M16 10c-3 4-3 8 0 11M16 8c1-6 8-6 8-6-1 6-8 6-8 6M8 17h2m12 0h2m-13 7q5 3 10-1"/>',
  oracle: '<rect x="7" y="7" width="18" height="18" rx="5"/><path d="M11 2v5m10-5v5M11 25v5m10-5v5M2 11h5m-5 10h5m18-10h5m-5 10h5M16 10l2 4 4 2-4 2-2 4-2-4-4-2 4-2Z"/>',
  whale: '<path d="M3 20c0-9 17-14 20-3l6-3-1 9-5-1C19 31 5 29 3 20ZM12 9V4m0 0L8 6m4-2 4 2"/><circle cx="8" cy="19" r="1"/><path d="M11 23q4 2 7-1"/>',
  diver: '<path d="M5 13h22v9a7 7 0 0 1-7 7h-8a7 7 0 0 1-7-7ZM20 13V5h7v5h-3v3M4 8l3-2m-5 6 3-1"/><rect x="8" y="16" width="16" height="7" rx="3"/><path d="M12 19h1m6 0h1"/>',
  reborn: '<path d="M5 11l5 4 6-10 6 10 5-4-2 15H7ZM8 22h16M12 18h1m6 0h1M3 5l2 2m22-2 2-2"/>',
};
const RAFFLE_TITLES=Object.fromEntries(TITLE_COLLECTION.map(t=>[t.id,t]));
const raffleOf=u=>{const d=u?.deco,t=RAFFLE_TITLES[d?.ft];if(!t)return null;const owner=u.cosmetic_access==='all',expired=!owner&&d.fxp&&d.fxp<=Date.now()/1000,earned=owner?TITLE_MAX_LEVEL:expired?d.fp:d.fn;if(expired&&!earned)return null;const n=Math.min(TITLE_MAX_LEVEL,Math.max(1,Number(earned)||1));return {...t,n,displayLevel:Math.min(n,Math.max(1,Number(d.fl)||n))}};
const raffleArt=id=>RAFFLE_TITLES[id]?h('span',{class:'rt-art','aria-hidden':'true'},h('img',{src:titleBadgeSource(id),width:32,height:32,alt:'',loading:'lazy'})):null;
const raffleTier=titleStage;
const raffleChip=(t,mini)=>t.id==='claude'?shiguangSticker(document,t.n):h('span',{class:'rt-badge '+titleVisualClass(t.id,titleStage(t.n)),title:t.name+' · Lv'+t.n,'aria-label':t.name+'徽章，等级'+t.n},raffleArt(t.id),!mini&&h('span',null,t.name),!mini&&h('small',{class:'rt-level'},'Lv'+t.n));
const officialById = id => (S.officialTitles || []).find(t => t.id === id && OFFICIAL_ART[id]);
const officialOf = (u, where) => officialById(decoAt(u, where)?.ot);
const officialArt = id => h('span', { class: 'ot-art', 'aria-hidden': 'true', html: `<svg viewBox="0 0 32 32" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${OFFICIAL_ART[id] || ''}</svg>` });
const officialFrame = (u, where) => bubbleParts(u, where, true).filter(p => !bubblePartHidden(p)).map(p => p.classes).join('');
const officialChip = (t, mini = false) => h('span', { class: 'ot-badge ot-' + t.id, title: `站长授予 · ${t.name}`, 'aria-label': '官方徽章：' + t.name }, officialArt(t.id), !mini && h('span', null, t.name));
const personalOf=(u,where)=>{const id=decoAt(u,where)?.pt;return PERSONAL_TITLES[id]?{id,...PERSONAL_TITLES[id]}:null};
const personalBadge=t=>isOwner52Suit(t.id)?owner52Badge(document,{id:t.id}):h('span',{class:'pt-badge pt-'+t.id,title:'专属徽章 · '+t.name,'aria-label':t.name+'专属徽章'},h('img',{src:t.art==='v2'?'/assets/personal-v2/'+t.id+'-badge.webp':'/assets/personal/'+t.id+'.svg',alt:'',width:24,height:24,loading:'lazy'}));
const growthRewards=()=>[...(S.guessRewards||[]),...(S.luckRewards||[]),...(S.rankRewards||[]),...(S.activityRewards||[])];
const guessOf=(u,where)=>growthRewards().find(r=>r.id===decoAt(u,where)?.gr);
const growthName=r=>r.label|| (r.series==='luck_king'?'手气王':r.series==='luck_last'?'手气亡':'猜词成长');
const growthUnit=r=>r.unit||(r.board?'经验':'次');
const growthFrame=r=>'guess-frame gr-'+r.level+(r.board?' luck-frame rank-frame rank-'+r.board+' rank-'+(r.period==='all'?'all':'day'):r.series?' luck-frame '+r.series:'');
const guessTitle=r=>h('span',{class:'u-title guess-title '+growthFrame(r),title:growthName(r)+' · Lv'+r.level+' · 累计 '+r.wins+(' '+growthUnit(r))},h('span',{class:'guess-title-name'},r.name),h('small',null,'Lv'+r.level));
const guessBadge=(r,full=false,n)=>h('span',{class:'guess-badge-wrap',title:growthName(r)+' · Lv'+r.level+(n?' · 累计 '+n+(' '+growthUnit(r)):''),'aria-label':growthName(r)+'徽章，等级 '+r.level},badgeArt(h,r.series||'guess',r.level),full&&h('span',null,r.name+' · Lv'+r.level));
function titleEl(u, where) {
  if (isAnonPerson(u) && !u.deco) return null // 匿名角色显示服务端随机给的称号（「鱼友」没有）
  const personalId=personalOf(u,where)?.id;if(isOwner52Suit(personalId))return owner52Identity(document,{id:personalId,title:!decoHidden(u,'title'),badge:!decoHidden(u,'badge')&&!['none','custom'].includes(u?.deco?.badge_mode)})
  const community=decoAt(u,where)?.community?.title,communityTitle=communityClass(community,'title')
  if(communityTitle&&!decoHidden(u,'title'))return h('span',{class:'u-title'+communityTitle,title:'社区称号'},h('span',{class:'cskin-title-name','data-community-name':community},communityName(community)))
  const guess=guessOf(u,where)
  if(guess)return guessTitle(guess)
  const personal=personalOf(u,where)
  if(personal)return h('span',{class:'u-title pt-title pt-'+personal.id+(personal.art==='v2'?' pt-v2':''),title:(personal.rarity==='SSR'?'SSR':'普通')+' · 专属 · '+personal.mood},personal.art==='v2'?[h('span',{class:'pt-title-size','aria-hidden':'true'},personal.name),h('span',{class:'pt-title-name'},personal.name)]:personal.name)
  const forced = raffleOf(u)
  if (forced?.id==='claude') return shiguangNameplate(document,forced.n)
  if (forced) return h('span', { class: 'u-title rt-title '+titleVisualClass(forced.id,titleStage(forced.n)), title: `${forced.rarity==='SSR'?'SSR':'普通'} · ${forced.mood}`,
    'data-growth':raffleTier(forced.n),style:forced.n>1?{'--rt-level-space':(String(forced.n).length*6+20)+'px'}:null }, titleSymbol(forced.id), h('span', { class: 'rt-title-size', 'aria-hidden': 'true' }, forced.name), h('span', { class: 'rt-title-name' }, forced.name), forced.n > 1 && h('small', { class: 'rt-level' }, `Lv${forced.n}`))
  const d = decoAt(u, where)
  const official = officialOf(u, where)
  if (official && !decoHidden(u, 'title')) return h('span', { class: 'u-title ot-title ot-' + official.id, title: '站长授予 · ' + official.mood }, official.name)
  if(d?.rt==='guangjie'&&!decoHidden(u,'title'))return h('span',{class:'u-title reward-guangjie',title:'邀请奖励 · 广结善缘'},'✿ 广结善缘')
  if (!d?.t || decoHidden(u, 'title')) return null
  return h('span', { class: `u-title sh-${d.sh || 'pill'} fl-${d.fill || 'solid'} fx-${d.fx || 'none'}${d.f ? ' ft-' + d.f : ''}${userCss(u, 'csst', 'u-title', where)}`, title: '称号',
    style: { '--t1': d.c || '#ffffff', '--t2': d.c2 || '#16a34a', '--t3': d.bc || d.c2 || '#16a34a' } }, h('span', { class: 'u-title-t' }, d.t)) // 包一层，放不下时文字能出省略号
}
const BADGES = {
  luck_king:{name:'手气王',tier:'fun',g:'♛',desc:'本站拼手气红包确认结束后金额最多；并列同奖，1 / 3 / 10 / 30 / 100 次升级'},
  luck_last:{name:'手气亡',tier:'epic',g:'☾',desc:'本站拼手气红包确认结束后金额最少；至少两人且金额有高低，1 / 3 / 10 / 30 / 100 次升级'},
  guess: {name:'猜词星章',tier:'legend',g:'✧',desc:'累计猜中 1 / 3 / 10 / 30 / 100 轮，解锁五级称号、徽章与鎏金气泡'},
  guide: {name:'引路人',tier:'rare',g:'🧭',desc:'邀请好友满 7 天并活跃互动；1 / 3 / 10 / 30 人升级'},
  newbie: { name: '初来乍到', tier: 'fun', g: '🌱', desc: '通过好友邀请加入尽欢' },
  elder: { name: '太上长老', tier: 'legend', g: '☯', desc: '2026-10-01 开站当天进站的元老' },
  moyu_god: { name: '摸鱼之神', tier: 'epic', g: '🐟', desc: '某天看图最多的人（至少 500 张）' },
  moyu_pro: { name: '摸鱼高手', tier: 'rare', g: '🎣', desc: '一天看了 200 张图以上' },
  post_god: { name: '发图之神', tier: 'epic', g: '🖼', desc: '某天发图最多的人（至少 10 张）' },
  post_pro: { name: '发图达人', tier: 'rare', g: '📸', desc: '一天发了 5 张图以上' },
  sese: { name: '色色冠军', tier: 'fun', g: '🍑', desc: '某天发 NSFW 最多的人（至少 3 张）' },
  chunse: { name: '纯色迷', tier: 'fun', g: '👀', desc: '某天看 NSFW 最多的人（至少 50 张）' },
  water: { name: '水群王', tier: 'rare', g: '💦', desc: '某天群聊发言最多的人（至少 50 条）' },
  react: { name: '回应达人', tier: 'rare', g: '💬', desc: '某天回应 / 表情最多的人（至少 30 次）' },
  night: { name: '夜猫子', tier: 'fun', g: '🌙', desc: '某天凌晨 1～4 点看图最多的人（至少 50 张）' },
};
const BADGE_ORDER = Object.keys(BADGES);
const BADGE_LV = [1, 3, 7, 15, 30];
const BADGE_LV_NAME = ['', '铜', '银', '金', '彩虹', '传说'];
const growthForBadge=id=>id==='guess'?(S.guessRewards||[]):[...(S.luckRewards||[]),...(S.rankRewards||[]),...(S.activityRewards||[])].filter(r=>r.series===id);
const farmBadgeFor=id=>(S.farmBadges||[]).find(b=>b.id===id);
const badgeThresholds=id=>farmBadgeFor(id)?.levels|| (growthForBadge(id).length?growthForBadge(id).map(r=>r.wins):id==='guide'?[1,3,10,30]:BADGE_LV);
const badgeCountText=(id,n)=>farmBadgeFor(id)?`${n} ${farmBadgeFor(id).unit}`:id==='guide'?'合格邀请 '+n+' 人':id.startsWith('rank_')?n+' 经验':'拿过 '+n+' 次';
const badgeLv = (id, n) => id === 'elder' ? 5 : n > 0 ? badgeThresholds(id).filter((x) => n >= x).length : 0;
const badgeLvText = (id, lv) => id === 'elder' ? '唯一' : lv ? `Lv${lv} ${BADGE_LV_NAME[lv]}` : '未获得';
function badgeEl(u, where, full) {
  if (isAnonPerson(u) && !u.deco) return null
  if(isOwner52Suit(personalOf(u,where)?.id)&&u?.deco?.badge_mode!=='custom')return null
  if(decoHidden(u,'badge')||u?.deco?.badge_mode==='none')return null
  const community=decoAt(u,where)?.community?.badge,communityBadge=communityClass(community,'badge')
  if(communityBadge)return h('span',{class:communityBadge.trim(),title:communityName(community),'data-community-badge-name':community,'aria-label':'社区徽章'})
  if(u?.deco?.badge_mode==='custom'){const d=u.deco;if(d.bs&&d.bs!=='all'&&d.bs!==where&&where!=='card')return null;return d.bd?badgeChip(d.bd,where!=='card'&&!full,d.bn||0,d.bl):null}
  const guess=guessOf(u,where)
  if(guess&&!decoHidden(u,'badge'))return guessBadge(guess)
  const personal=personalOf(u,where)
  if(personal&&!decoHidden(u,'badge'))return personalBadge(personal)
  const forced = raffleOf(u)
  if (forced) return raffleChip(forced, where !== 'card')
  const official = officialOf(u, where)
  if (official && !decoHidden(u, 'badge')) return officialChip(official, true)
  const d = u?.deco
  const b = d?.bd && BADGES[d.bd]
  if (!b || decoHidden(u, 'badge')) return null
  if (where !== 'card' && d.bs && d.bs !== 'all' && d.bs !== where) return null
  return badgeChip(d.bd, where !== 'card' && !full, d.bn || 0, d.bl)
}
const badgeChip = (id, mini, n, displayLevel) => {
  const b = BADGES[id]
  if (!b) return null
  const lv = displayLevel || badgeLv(id, n || 1)
  if(growthForBadge(id).length){const reward=growthForBadge(id)[Math.max(0,lv-1)];return reward&&guessBadge(reward,!mini,n)}
  return h('span', { class: `u-badge badge-modern bt-${b.tier} lv-${lv}${mini ? ' mini' : ''}`, title: `${b.name} · ${badgeLvText(id, lv)}${n > 0 ? ' · '+badgeCountText(id,n) : ''}\n${b.desc}`,
    'aria-label': `徽章 ${b.name}，${badgeLvText(id, lv)}` },
  badgeArt(h,id,lv),
  !mini && h('span', { class: 'ub-n' }, b.name),
  !mini && h('span', { class: 'ub-lv', 'aria-hidden': 'true' }, id === 'elder' ? '★' : 'Lv' + lv))
};
function uName(tag, u, attrs, text, where) {
  const d = decoAt(u, where)
  const fc = d?.fc?.length && (u.fancy || u.is_admin) && !decoHidden(u, 'fancy') ? d.fc : null
  const el = h(tag, { ...attrs, class: nameCls(u, attrs?.class || '') + (fc ? ' fancy-own' : '') }, text)
  if (fc) el.style.setProperty('--fc', `linear-gradient(90deg, ${[...fc, fc[0]].join(', ')})`)
  return [el, titleEl(u, where), badgeEl(u, where)]
}
function compactIdentity(u, where, name, ...meta) {
  const title = titleEl(u, where)
  return h('span', { class: 'identity' },
    h('span', { class: 'identity-main' }, name, title, badgeEl(u, where, true), meta))
}
function bubbleParts(u, where = 'chat', frame = false) {
  const own = !!S.me && u?.username === S.me.username
  const personalId=personalOf(u,where)?.id;if(isOwner52Suit(personalId))return [{key:'personal:'+personalId,own,classes:' di52-frame'}]
  const community=decoAt(u,where)?.community?.[frame?'reply':'bubble'],communityBubble=communityClass(community,frame?'reply':'bubble')
  if(communityBubble)return [{key:'community:'+community,own,classes:communityBubble}]
  if(!frame&&decoAt(u,where)?.bb==='aurora')return [{key:'preset:aurora',own,classes:' bb bb-aurora'}]
  const guess=guessOf(u,where)
  if(guess)return [{key:(guess.series||'guess')+':'+guess.level,own,classes:' '+growthFrame(guess)+(frame?' guess-boost':' guess-bubble')}]
  const personal=personalOf(u,where)
  if(personal)return [{key:'personal:'+personal.id,own,classes:' pt-'+(frame?'frame':'bubble')+' pt-'+personal.id+(personal.art==='v2'?' pt-v2':'')}]
  const forced = raffleOf(u)
  if (forced) return [{key:'raffle:'+forced.id,own,classes:' '+(frame?'ot-frame rt-frame':'ot-bubble rt-bubble')+' '+titleVisualClass(forced.id,titleStage(forced.displayLevel))}]
  const official = officialOf(u, where)
  if (official) return [{ key:'official:' + official.id, own, classes: frame ? ' ot-frame ot-' + official.id : ' ot-bubble ot-' + official.id }]
  if (frame) return []
  const d = decoAt(u, where), parts = []
  if (d?.bb) parts.push({ key:'preset:' + d.bb, own, classes:' bb bb-' + d.bb })
  if (d?.cssb) parts.push({ key:'custom', own, classes:ucssCls(d.cssb, 'cm-text') })
  return parts
}
const bubbleCls = u => bubbleParts(u).filter(p => !bubblePartHidden(p)).map(p => p.classes).join('');
function bubbleView(u, base, where = 'chat', frame = false, messageId = 'preview') {
  const parts = bubbleParts(u, where, frame)
  const title=raffleOf(u),gun=!frame&&title?.id==='chickengun'
  return { ...(!frame&&raffleOf(u)?.id==='claude'?{'data-sg-level':raffleOf(u).displayLevel}:{}), class:base + parts.filter(p => !bubblePartHidden(p)).map(p => p.classes).join(''), 'data-bubble-parts':JSON.stringify(parts),
    ...(gun?{'data-cg-motion':u.deco?.cg_motion===false?'off':'on','data-cg-fire':u.deco?.cg_fire===false?'off':'on',style:{'--cg-size':chickengunSize(title.displayLevel,u.deco?.cg_size,title.n===TITLE_MAX_LEVEL&&u.deco?.cg_random===true,String(u.id||u.username)+':'+messageId)+'px'}}:{}) }
}
const isAnonPerson = (u) => !!u?.anon && !u.anon.owner;
export {bubbleView,titleEl,badgeEl,uName,compactIdentity,decoAt};
