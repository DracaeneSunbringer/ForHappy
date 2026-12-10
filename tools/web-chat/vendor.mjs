// Run with a local checkout of kourou25/jinhuan at the pinned revision.
import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {createHash} from 'node:crypto';
import {parse} from 'acorn';
const root=path.resolve(process.argv[2]);
const out=path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../app/src/main/assets/chat/vendor');
fs.mkdirSync(out,{recursive:true});
const app=fs.readFileSync(path.join(root,'website/public/app.js'),'utf8');
const ast=parse(app,{ecmaVersion:'latest',sourceType:'module'});
const wanted=new Set(`PERSONAL_TITLES isOwner52Suit nameCls isAnonPerson decoAt CSS_PROP_RE CSS_BAD_RE CSS_FN_COLOR CSS_FN_GRAD CSS_FN_FILTER cleanCss UCSS ucssSheet ucssCls userCss OFFICIAL_ART RAFFLE_TITLES raffleOf raffleArt raffleTier raffleChip officialById officialOf officialArt officialFrame officialChip personalOf personalBadge growthRewards guessOf growthName growthUnit growthFrame guessTitle guessBadge titleEl BADGES BADGE_ORDER BADGE_LV BADGE_LV_NAME growthForBadge farmBadgeFor badgeThresholds badgeCountText badgeLv badgeLvText badgeEl badgeChip uName compactIdentity bubbleParts bubbleCls bubbleView`.split(' '));
const extracted=[];
for(const n of ast.body){
 if(n.type==='FunctionDeclaration'&&wanted.has(n.id.name)){extracted.push(app.slice(n.start,n.end));wanted.delete(n.id.name)}
 if(n.type==='VariableDeclaration')for(const d of n.declarations)if(wanted.has(d.id.name)){extracted.push(`${n.kind} ${app.slice(d.start,d.end)};`);wanted.delete(d.id.name)}
}
if(wanted.size)throw Error('Missing upstream declarations: '+[...wanted]);
const imports=`import {h, S, decoHidden, bubblePartHidden} from '../runtime.js';
import {communityClass,communityName} from './community-skins.js';
import {TITLE_COLLECTION,titleStage,TITLE_MAX_LEVEL,chickengunSize} from './title-collection.js';
import {titleVisualClass,titleBadgeSource} from './title-visuals.js';
import {shiguangNameplate,shiguangSticker} from './shiguang-host.js';
import {titleSymbol} from './title-symbols.js';
import {badgeArt} from './badge-art.js';
import {PERSONAL_TITLES as LEGACY_PERSONAL_TITLES} from './personal-catalog.js';
import {PERSONAL_V2_TITLES} from './personal-v2-catalog.js';
import {OWNER52_ID,OWNER52_TITLE,OWNER52B_ID,OWNER52B_TITLE,owner52Identity,owner52Badge} from './owner52.js';
`;
fs.writeFileSync(path.join(out,'cosmetics.js'),'// Extracted from jinhuan app.js; see NOTICE.md. Do not hand-edit.\n'+imports+extracted.join('\n')+'\nexport {bubbleView,titleEl,badgeEl,uName,compactIdentity,decoAt};\n');
const sources=[];
const seen=new Set();
function copy(file){
 file=file.split('?')[0].replace(/^\//,'');if(seen.has(file))return;seen.add(file);
 const source=path.join(root,'website/public',file);
 const raw=fs.readFileSync(source,'utf8');let text=raw;
 if(file.endsWith('.js')){
  const tree=parse(raw,{ecmaVersion:'latest',sourceType:'module'});
  const refs=tree.body.filter(n=>n.type==='ImportDeclaration'||n.type==='ExportNamedDeclaration'&&n.source).map(n=>n.source);
  for(const ref of [...refs].reverse()){
   const dep=ref.value.startsWith('/')?ref.value.slice(1).split('?')[0]:path.posix.normalize(path.posix.join(path.posix.dirname(file),ref.value.split('?')[0]));
   copy(dep);
   let relative=path.posix.relative(path.posix.dirname(file),dep);if(!relative.startsWith('.'))relative='./'+relative;
   text=text.slice(0,ref.start)+JSON.stringify(relative)+text.slice(ref.end);
  }
 }
 if(file.endsWith('.css')){
  text=text.replace(/@import\s+url\(['"]?(\/[^'"?)]+)(?:\?[^'")]+)?['"]?\);/g,(statement,dep)=>{
   if(!fs.existsSync(path.join(root,'website/public',dep.slice(1))))return statement;
   copy(dep);
   let relative=path.posix.relative(path.posix.dirname(file),dep.slice(1));
   if(!relative.startsWith('.'))relative='./'+relative;
   return `@import url('${relative}');`;
  });
 }
 const dest=path.join(out,file);fs.mkdirSync(path.dirname(dest),{recursive:true});fs.writeFileSync(dest,text);
 sources.push({file,sha256:createHash('sha256').update(raw).digest('hex')});
}
for(const file of ['community-skins.js','title-collection.js','title-visuals.js','title-symbols.js','badge-art.js','personal-catalog.js','personal-v2-catalog.js','owner52.js','shiguang-host.js','bubble-visibility.js','avatar-view.js'])copy(file);
const index=fs.readFileSync(path.join(root,'website/public/index.html'),'utf8');
const css=[...new Set([...index.matchAll(/href="(\/[^"?]+\.css)(?:\?[^"\s]*)?"/g)].map(m=>m[1]))];
for(const file of css)if(fs.existsSync(path.join(root,'website/public',file.slice(1))))copy(file);
// Missing optional skin CSS is requested by its upstream host adapter when needed.
fs.writeFileSync(path.join(out,'styles.css'),css.filter(f=>seen.has(f.slice(1))).map(f=>`@import url('.${f}');`).join('\n'));
fs.copyFileSync(path.join(root,'LICENSE'),path.join(out,'LICENSE'));
fs.writeFileSync(path.join(out,'sources.json'),JSON.stringify({repository:'https://github.com/kourou25/jinhuan',revision:'a36cd6f197a3c8507e84296b80a4aa8b19a4f564',appSha256:createHash('sha256').update(app).digest('hex'),sources},null,2));
console.log(`Vendored ${sources.length} files and extracted cosmetic DOM helpers.`);
