// Makes TV-compatible (ES5) copies of our web pages. Originals are never changed.
const fs=require('fs'),path=require('path'),crypto=require('crypto'),babel=require('@babel/core');
const SITE='asanarzz.github.io/',OUT='tv-webos/pages/';
const lib=p=>fs.readFileSync(require.resolve(p),'utf8');
const inline=c=>'<script>'+c.replace(/<\/script/gi,'<\\/script')+'</script>';
const polyfills=['core-js-bundle/minified.js','regenerator-runtime/runtime.js','whatwg-fetch/dist/fetch.umd.js','fast-text-encoding/text.min.js','css-vars-ponyfill/dist/css-vars-ponyfill.min.js'].map(p=>inline(lib(p))).join('');
// old engine: no closest/append, and no pointer events (the Magic Remote sends mouse events)
// show script errors on screen: the TV has no developer console
const ERRBAR=`window.onerror=function(m,f,l){var d=document.createElement('div');d.style.cssText='position:fixed;left:0;right:0;bottom:0;z-index:2147483647;background:#b00;color:#fff;font-size:24px;padding:8px;direction:ltr';d.textContent='TV error: '+m+' (line '+l+')';(document.body||document.documentElement).appendChild(d)};`;
// old engine drops style.setProperty('--x') silently: pass those values to the CSS variable polyfill
const VARS=`(function(){if(window.CSS&&CSS.supports&&CSS.supports('(--a:0)'))return;
var V={},timer,old=CSSStyleDeclaration.prototype.setProperty;
function relayout(){var e=document.createEvent('Event');e.initEvent('resize',true,false);window.dispatchEvent(e)}
function apply(){timer=0;cssVars({variables:V})}
CSSStyleDeclaration.prototype.setProperty=function(n,v,p){if(String(n).indexOf('--')!==0)return old.call(this,n,v,p||'');
if(V[n]===String(v))return;V[n]=String(v);if(!timer)timer=setTimeout(apply,0)};
window.addEventListener('load',function(){setTimeout(relayout,100);setTimeout(relayout,800)})})();`;
const SHIM=`(function(){var E=Element.prototype;
E.matches=E.matches||E.webkitMatchesSelector;
E.closest=E.closest||function(s){var e=this;while(e&&e.nodeType===1){if(e.matches(s))return e;e=e.parentNode}return null};
function node(x){return typeof x==='string'?document.createTextNode(x):x}
E.append=E.append||function(){for(var i=0;i<arguments.length;i++)this.appendChild(node(arguments[i]))};
E.prepend=E.prepend||function(){for(var i=arguments.length-1;i>=0;i--)this.insertBefore(node(arguments[i]),this.firstChild)};
if(window.PointerEvent)return;
E.setPointerCapture=E.releasePointerCapture=function(){};
var down=false;
['down','move','up'].forEach(function(n){document.addEventListener('mouse'+n,function(m){
if(n==='down')down=true;if(n==='up')down=false;
var p=document.createEvent('MouseEvents');p.initMouseEvent('pointer'+n,true,true,window,0,m.screenX,m.screenY,m.clientX,m.clientY,m.ctrlKey,m.altKey,m.shiftKey,m.metaKey,m.button,null);
var x={pointerId:1,pointerType:'mouse',isPrimary:true,buttons:down?1:0};for(var k in x)Object.defineProperty(p,k,{value:x[k]});
if(!m.target.dispatchEvent(p))m.preventDefault();},true)})})();`;
// old engine: no min()/max()/clamp(), inset or CSS grid. Rewrite them before the page is shown.
function cssCompat(){
  var styles=Array.prototype.slice.call(document.querySelectorAll('style')),vars={},probe=document.createElement('div');
  styles.forEach(function(s){s.textContent.replace(/(--[\w-]+)\s*:\s*((?:url\([^)]*\)|[^;}])+)/g,function(a,n,v){if(!(n in vars))vars[n]=v.trim()})});
  document.body.appendChild(probe);
  function unvar(t){for(var i=0;i<5;i++)t=t.replace(/var\(\s*(--[\w-]+)\s*(?:,\s*([^()]*(?:\([^()]*\))?))?\)/g,function(a,n,d){return n in vars?vars[n]:d||a});return t}
  function px(x){probe.style.cssText='position:absolute;visibility:hidden';probe.style.width='calc('+x+')';return probe.style.width?probe.offsetWidth:NaN}
  function math(t){
    var re=/(^|[^\w-])(min|max|clamp)\(((?:[^()]|\((?:[^()]|\([^()]*\))*\))*)\)/,m,n=0;
    while((m=re.exec(t))&&n++<20){
      var v=m[3].split(/,(?![^()]*\))/).map(function(x){return px(math(x).replace(/env\([^()]*\)/g,'0px'))});
      var r=m[2]==='clamp'?Math.max(v[0],Math.min(v[1],v[2])):Math[m[2]].apply(Math,v);
      if(!isFinite(r))break;t=t.slice(0,m.index)+m[1]+r+'px'+t.slice(m.index+m[0].length);
    }
    return t;
  }
  styles.forEach(function(s){
    s.textContent=s.textContent.replace(/\/\*[\s\S]*?\*\//g,'').replace(/([^{}]+)\{([^{}]*)\}/g,function(all,sel,body){
      var extra='';
      if(/(^|[^\w-])(min|max|clamp)\(/.test(body))body=math(unvar(body));
      body=body.replace(/(^|;)\s*inset\s*:\s*([^;]+)/g,function(a,p,v){var x=v.trim().split(/\s+/);return p+'top:'+x[0]+';right:'+(x[1]||x[0])+';bottom:'+(x[2]||x[0])+';left:'+(x[3]||x[1]||x[0])});
      if(/display\s*:\s*(inline-)?grid/.test(body)){
        var u=unvar(body),col=/grid-template-columns\s*:\s*([^;]+)/.exec(u),num=0;
        if(col){var rp=/repeat\(\s*(\d+)/.exec(col[1]);num=rp?+rp[1]:col[1].trim().split(/\s+/).length}
        body=body.replace(/display\s*:\s*(inline-)?grid/,'display:-webkit-flex;display:flex;-webkit-flex-wrap:wrap;flex-wrap:wrap');
        if(num>1)extra=sel.split(',').map(function(q){return q.trim()+'>*'}).join(',')+'{box-sizing:border-box;width:'+(100/num-0.01)+'%}';
      }
      return sel+'{'+body+'}'+extra;
    });
  });
  document.body.removeChild(probe);
}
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
      const head='<meta charset="utf-8"><base href="'+res.url+'">'+polyfills+inline(VARS)+inline(ERRBAR)+inline(SHIM)+inline(cssCompat.toString()+';document.addEventListener("DOMContentLoaded",function(){try{cssCompat()}catch(e){}cssVars()})');
      html=/<head[^>]*>/i.test(html)?html.replace(/<head[^>]*>/i,h=>h+head):head+html;
      const file=crypto.createHash('md5').update(u).digest('hex').slice(0,12)+'.html';
      fs.writeFileSync(path.join(OUT,file),html);map[key(u)]=file;console.log('OK',u);
    }catch(e){console.log('SKIP',u,e.message)}
  }
  fs.writeFileSync(OUT+'index.json',JSON.stringify(map));
  console.log(Object.keys(map).length,'pages');
})();
