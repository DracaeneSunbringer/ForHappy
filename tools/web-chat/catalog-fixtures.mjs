// Local, read-only regression fixtures from public source snapshots; never calls site APIs.
import fs from 'node:fs';
import path from 'node:path';
import postcss from 'postcss';
const [site,skins,output]=process.argv.slice(2);
const source=fs.readFileSync(path.join(site,'website/src/legacy/live-app.js'),'utf8');
const block=source.slice(source.indexOf('  // src/community-skins/css.mjs'),source.indexOf('  // src/community-skins/sync.mjs'));
if(!block.includes('function compileCommunityCss'))throw Error('Missing upstream compiler');
const compile=new Function('postcss_default',block+'\nreturn compileCommunityCss;')(postcss);
const catalog=JSON.parse(fs.readFileSync(path.join(skins,'catalog.json'),'utf8'));
const responses={},errors=[];
for(const entry of catalog.entries)for(const [kind,part]of Object.entries(entry.components)){
 const base=path.join(skins,'submissions',entry.id);
 try{
  if(part.type==='text/css')responses[`/api/community-skins/css/${entry.id}/${kind}/${part.sha256}`]={type:'text/css',text:compile(fs.readFileSync(path.join(base,part.file),'utf8'),entry.id,kind)};
  else{
   responses[`/api/community-skins/image/${part.sha256}`]={type:part.type,base64:fs.readFileSync(path.join(base,part.file)).toString('base64')};
   if(part.style)responses[`/api/community-skins/css/${entry.id}/${kind}/${part.style.sha256}`]={type:'text/css',text:compile(fs.readFileSync(path.join(base,part.style.file),'utf8'),entry.id,kind)};
  }
 }catch(e){errors.push({id:entry.id,kind,error:String(e)})}
}
if(errors.length)throw Error(JSON.stringify(errors,null,2));
fs.mkdirSync(path.dirname(path.resolve(output)),{recursive:true});
fs.writeFileSync(output,JSON.stringify({entries:catalog.entries,responses,revision:catalog.revision}));
console.log(JSON.stringify({entries:catalog.entries.length,responses:Object.keys(responses).length,revision:catalog.revision}));
