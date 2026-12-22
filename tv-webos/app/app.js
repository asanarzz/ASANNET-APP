(function(){
var BASE='https://raw.githubusercontent.com/asanarzz/ASANNET-APP/main/';
var NAMES={video:'فیلم و سریال',tv:'تلویزیون',radio:'رادیو',music:'موسیقی',image:'عکس',link:'لینک',file:'فایل',software:'برنامه‌ها',banner:'بنر',fun:'سرگرمی',docs:'مدارک',newspaper:'روزنامه',price:'دلار و طلا',test:'آزمون',poll:'نظرسنجی',power_outage:'قطعی برق',services:'خدمات',weather:'آب‌وهوا'};
var items=[],stack=[],list=[],cur=0,shown=0,player=null;
var h=document.getElementById('h'),g=document.getElementById('g'),v=document.getElementById('v');
function abs(u){return !u?'':/^https?:/i.test(u)?u:BASE+encodeURI(u)}
function ext(u){return (u.split(/[?#]/)[0].split('.').pop()||'').toLowerCase()}
function isImg(u){return /^(jpg|jpeg|png|gif|webp)$/.test(ext(u))}
function el(tag,text,parent){var e=document.createElement(tag);if(text)e.textContent=text;if(parent)parent.appendChild(e);return e}
function parse(data){
  var out=[];
  data.forEach(function(o){
    if(o.disabled||o.type==='home_banner')return;
    var links=(o.links||[]).filter(function(l){return l.url});
    var sec=String(o.section||'').split('/').map(function(s){return s.trim()}).filter(Boolean).join('/');
    function add(title,url,ls){out.push({type:NAMES[o.type]?o.type:'link',title:title||'بدون عنوان',desc:o.description||'',url:url||'',links:ls,images:o.images||[],sec:sec,locked:o.locked,pin:o.pinned})}
    if(/^(video|tv|radio|banner)$/.test(o.type)||o.locked||!links.length)add(o.title,o.url,links);
    else{if(o.url)add(o.title,o.url,[]);links.forEach(function(l){add(l.label||o.title,l.url,[])})}
  });
  return out.filter(function(i){return i.pin}).concat(out.filter(function(i){return !i.pin}));
}
function entries(view){
  if(view.kind==='home'){
    var seen=[];items.forEach(function(i){if(seen.indexOf(i.type)<0)seen.push(i.type)});
    return seen.map(function(t){return {title:NAMES[t],go:{kind:'folder',type:t,path:'',title:NAMES[t]}}});
  }
  if(view.kind==='item')return view.entries;
  var folders=[],files=[];
  items.forEach(function(i){
    if(i.type!==view.type)return;
    var sec=i.type==='video'?'':i.sec,p=view.path?view.path+'/':'';
    if(sec===view.path){files.push({title:i.title,sub:i.locked?'قفل‌شده':i.desc,img:i.images[0]||(isImg(i.url)?i.url:''),item:i});return}
    if(sec.indexOf(p)!==0)return;
    var name=sec.slice(p.length).split('/')[0];
    if(folders.indexOf(name)<0)folders.push(name);
  });
  return folders.map(function(n){return {title:'📁 '+n,go:{kind:'folder',type:view.type,path:view.path?view.path+'/'+n:n,title:n}}}).concat(files);
}
function more(){
  list.slice(shown,shown+24).forEach(function(e){
    var n=shown++,d=el('div','',g);d.className='t';
    if(e.img){var im=el('img','',d);im.onerror=function(){im.style.display='none'};im.src=abs(e.img)}
    el('div',e.title,d);if(e.sub)el('small',e.sub.slice(0,60),d);
    d.onmouseover=function(){focus(n,true)};d.onclick=function(){focus(n,true);open(list[n])};
  });
}
function focus(n,mouse){
  if(n<0||n>=list.length)return;
  while(n>=shown-4&&shown<list.length)more();
  if(g.children[cur])g.children[cur].className='t';
  cur=n;var e=g.children[n];e.className='t f';
  if(!mouse){var top=e.offsetTop,end=top+e.offsetHeight+10;if(top<g.scrollTop)g.scrollTop=top-10;else if(end>g.scrollTop+g.clientHeight)g.scrollTop=end-g.clientHeight}
}
function render(){
  var view=stack[stack.length-1];
  h.textContent=view.title;g.innerHTML='';g.scrollTop=0;shown=0;list=entries(view);
  var n=view.cur||0;cur=0;more();focus(n);
  if(!list.length)el('p','محتوایی نیست',g);
}
function push(view){stack[stack.length-1].cur=cur;stack.push(view);render()}
function open(e){
  if(!e)return;
  if(e.retry)return load();
  if(e.go)return push(e.go);
  if(e.url!==undefined)return play(e.url,e.title,e.type);
  var i=e.item;
  if(i.locked)return message('این مورد قفل است و در این نسخه باز نمی‌شود');
  var subs=(i.url?[{title:'پخش',url:i.url,type:i.type}]:[]).concat(i.links.map(function(l){return {title:(l.season?'فصل '+l.season+' - ':'')+(l.label||'لینک'),url:l.url,type:i.type}}));
  if(!subs.length)i.images.forEach(function(u,k){subs.push({title:'تصویر '+(k+1),url:u,img:u,type:'image'})});
  if(subs.length===1)return play(subs[0].url,i.title,subs[0].type);
  if(!subs.length)return message(i.desc||'محتوایی برای نمایش ندارد');
  push({kind:'item',title:i.title,entries:subs});
}
function message(text){v.innerHTML='';v.style.display='block';var m=el('div',text,v);m.id='m';m.style.bottom='500px';player=null}
function play(url,title,type){
  var x=ext(url),audio=type==='radio'||type==='music'||/^(mp3|m4a|aac|ogg|wav)$/.test(x);
  if(isImg(url)){message(title);var im=el('img','',v);im.src=abs(url);v.firstChild.style.bottom='40px';return}
  if(!audio&&type!=='tv'&&type!=='video'&&!/^(mp4|m3u8|mkv|mov|webm|ts)$/.test(x))return message('این نوع محتوا در نسخهٔ تلویزیون فعلاً پشتیبانی نمی‌شود');
  message(title);var m=v.firstChild;m.style.bottom='40px';
  player=el('video','',v);
  player.onerror=function(){m.textContent='پخش این فایل روی تلویزیون ممکن نشد';m.style.display='block'};
  player.onplaying=function(){if(!audio)m.style.display='none'};
  player.src=abs(url);player.play();
}
function close(){if(player){player.pause();player.removeAttribute('src');player.load();player=null}v.innerHTML='';v.style.display='none'}
document.onkeydown=function(ev){
  var k=ev.keyCode;
  if(k===461||k===8||k===27){ev.preventDefault();if(v.style.display==='block')close();else if(stack.length>1){stack.pop();render()}else if(window.webOS||window.close)window.close();return}
  if(v.style.display==='block'){
    if(player&&(k===13||k===415||k===19)){if(k===415||(k===13&&player.paused))player.play();else player.pause()}
    else if(player&&(k===37||k===39))player.currentTime+=k===39?15:-15;
    else if(k===413)close();
    ev.preventDefault();return;
  }
  var cols=Math.floor(g.clientWidth/450)||1;
  if(k===13)open(list[cur]);else if(k===37)focus(cur+1);else if(k===39)focus(cur-1);else if(k===38)focus(cur-cols);else if(k===40)focus(Math.min(cur+cols,list.length-1));else return;
  ev.preventDefault();
};
function fail(){stack=[{kind:'item',title:'خطا در دریافت محتوا',entries:[{title:'تلاش دوباره',retry:true}]}];render()}
function load(){
  h.textContent='در حال دریافت…';g.innerHTML='';
  var x=new XMLHttpRequest();x.open('GET',BASE+'content.json?t='+Date.now());x.timeout=30000;
  x.onload=function(){try{if(x.status!==200)throw 0;items=parse(JSON.parse(x.responseText))}catch(e){return fail()}stack=[{kind:'home',title:'آسان نت'}];render()};
  x.onerror=x.ontimeout=fail;x.send();
}
load();
})();
