// Makes TV-compatible (ES5) copies of our web pages. Originals are never changed.
const fs=require('fs'),path=require('path'),crypto=require('crypto'),babel=require('@babel/core');
const SITE='asanarzz.github.io/',OUT='tv-webos/pages/';
const lib=p=>fs.readFileSync(require.resolve(p),'utf8');
const inline=c=>'<script>'+c.replace(/<\/script/gi,'<\\/script')+'</script>';
const polyfills=['core-js-bundle/minified.js','regenerator-runtime/runtime.js','whatwg-fetch/dist/fetch.umd.js','fast-text-encoding/text.min.js','css-vars-ponyfill/dist/css-vars-ponyfill.min.js'].map(p=>inline(lib(p))).join('');
const es5=c=>babel.transformSync(c,{babelrc:false,configFile:false,sourceType:'script',compact:false,presets:[[require.resolve('@babel/preset-env'),{targets:{chrome:'38'}}]]}).code;
const key=u=>u.replace(/[?#].*$/,'').replace(/^https?:\/\//,'').replace(/^raw\.githubusercontent\.com\/asanarzz\/ASANNET-APP\/main\//,SITE+'ASANNET-APP/').replace(/index\.html$/,'');
function urls(){
  const set=new Set();
  JSON.parse(fs.readFileSync('content.json','utf8')).forEach(x=>[x.url,...(x.links||[]).map(l=>l.url)].forEach(u=>{
    if(!u)return;
    if(!/^https?:/.test(u))u='https://'+SITE+'ASANNET-APP/'+u;
    if(u.includes('//'+SITE)||(/github/.test(u)&&/\.html?([?#]|$)/i.test(u)))set.add(u.replace(/[?#].*$/,''));
  }));
  return [...set];
}
(async()=>{
  fs.rmSync(OUT,{recursive:true,force:true});fs.mkdirSync(OUT,{recursive:true});
  const map={};
  for(const u of urls()){
    try{
      const res=await fetch(u);if(!res.ok)throw new Error(res.status);
      let html=await res.text();if(!/<(html|body|script)/i.test(html))continue;
      const parts=[],re=/<script\b([^>]*)>([\s\S]*?)<\/script>/gi;let last=0,m;
      while((m=re.exec(html))){
        const [all,attr,code]=m;let out=all;
        const type=(/type\s*=\s*["']([^"']+)/i.exec(attr)||[])[1];
        const src=(/src\s*=\s*["']([^"']+)/i.exec(attr)||[])[1];
        if(!type||/javascript|module/i.test(type)){
          if(src){
            const abs=new URL(src,res.url).href;
            if(abs.includes(SITE))out=inline(es5(await(await fetch(abs)).text()));
          }else out=inline(es5(code));
        }
        parts.push(html.slice(last,m.index),out);last=re.lastIndex;
      }
      parts.push(html.slice(last));html=parts.join('');
      const head='<meta charset="utf-8"><base href="'+res.url+'">'+polyfills+inline('document.addEventListener("DOMContentLoaded",function(){cssVars()})');
      html=/<head[^>]*>/i.test(html)?html.replace(/<head[^>]*>/i,h=>h+head):head+html;
      const file=crypto.createHash('md5').update(u).digest('hex').slice(0,12)+'.html';
      fs.writeFileSync(path.join(OUT,file),html);map[key(u)]=file;console.log('OK',u);
    }catch(e){console.log('SKIP',u,e.message)}
  }
  fs.writeFileSync(OUT+'index.json',JSON.stringify(map));
  console.log(Object.keys(map).length,'pages');
})();
