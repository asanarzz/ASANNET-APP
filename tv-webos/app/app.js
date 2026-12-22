(function(){
var BASE='https://raw.githubusercontent.com/asanarzz/ASANNET-APP/main/';
var NAMES={video:'فیلم',tv:'تلویزیون',radio:'رادیو',music:'موزیک',image:'عکس',link:'لینک',file:'فایل',software:'نرم افزار',banner:'تبلیغات',fun:'سرگرمی',docs:'مدارک',newspaper:'روزنامه',price:'دلار و طلا',test:'آزمون',poll:'نظرسنجی',power_outage:'خاموشی برق',services:'همه خدمات',weather:'آب‌وهوا'};
var items=[],stack=[],list=[],cur=0,shown=0,player=null;
var h=document.getElementById('h'),g=document.getElementById('g'),v=document.getElementById('v');
var ORDER=['music','image','video','tv','radio','fun','banner','file','link','software','power_outage','newspaper','price','poll','test','docs','services','weather'];
var ICONS=BASE+'app/src/main/res/drawable-nodpi/cat_';
var T=[],web='',banners=[],bn=0,hide,bar,playBtn,timeEl,btns=[],bi=1;
var css=document.createElement('style');
css.textContent='#b{display:none;position:absolute;left:40px;top:220px;width:740px;height:560px}#b img{width:100%;height:100%;object-fit:contain}#date{position:absolute;left:60px;top:12px;width:330px;height:136px;background:#E53935;color:#fff;border-radius:24px;text-align:center;font-size:30px;line-height:42px;padding-top:4px;box-sizing:border-box}#h{height:160px;line-height:160px}#h small{font-size:30px;margin-right:30px;opacity:.85}#g{top:170px}#g.home{left:830px}#g.home .t{width:180px;height:212px;margin:4px 8px;padding:0;background:none;border-color:transparent;box-shadow:none;font-size:27px}#g.home .t img{width:140px;height:140px;margin:4px auto 6px;padding:22px;box-sizing:border-box;background:#512DA8;border-radius:30px}#g.home .f{border-color:#E53935}#c{position:absolute;bottom:30px;left:0;right:0;direction:ltr;text-align:center;font-size:34px}#c span{display:inline-block;background:rgba(0,0,0,.7);border:5px solid transparent;border-radius:18px;padding:12px 30px;margin:0 10px}#c .s{border-color:#818CF8;background:#4F46E5}body{background:#F4F5FB;color:#1E1B2E}#h{background:-webkit-linear-gradient(right,#4F46E5,#06B6D4);color:#fff}.t{background:#fff;border-color:#fff;box-shadow:0 3px 10px rgba(30,27,46,.15);border-radius:28px}.t small{color:#6B7280}.f{background:#EEF0FF;border-color:#4F46E5}.home .t{width:340px;height:260px}.home .t img{height:150px}#v{color:#fff}#info{clear:both;overflow:hidden;height:460px;margin:10px;padding:20px;background:#fff;border-radius:28px;font-size:30px;line-height:1.7;white-space:pre-line}#info img{float:right;height:460px;max-width:520px;margin-left:30px}';
document.head.appendChild(css);
var bannerBox=el('div','',document.body);bannerBox.id='b';document.body.insertBefore(bannerBox,v);
var dateBox=el('div','',document.body);dateBox.id='date';document.body.insertBefore(dateBox,v);
function jalali(d){
  var gy=d.getFullYear(),gm=d.getMonth()+1,gd=d.getDate(),m=[0,31,59,90,120,151,181,212,243,273,304,334],y=gm>2?gy+1:gy;
  var days=355666+365*gy+Math.floor((y+3)/4)-Math.floor((y+99)/100)+Math.floor((y+399)/400)+gd+m[gm-1];
  var jy=-1595+33*Math.floor(days/12053);days%=12053;jy+=4*Math.floor(days/1461);days%=1461;
  if(days>365){jy+=Math.floor((days-1)/365);days=(days-1)%365}
  var jm=days<186?1+Math.floor(days/31):7+Math.floor((days-186)/30),jd=1+(days<186?days%31:(days-186)%30);
  return jy+'/'+two(jm)+'/'+two(jd);
}
function two(n){return (n<10?'0':'')+n}
function chrome(home){
  var d=new Date();
  dateBox.innerHTML='';['یکشنبه','دوشنبه','سه‌شنبه','چهارشنبه','پنجشنبه','جمعه','شنبه'].slice(d.getDay(),d.getDay()+1).concat([jalali(d),d.getFullYear()+'/'+two(d.getMonth()+1)+'/'+two(d.getDate())]).forEach(function(t){el('div',t,dateBox)});
  bannerBox.style.display=home&&banners.length?'block':'none';
  if(home){el('small','با آسان نت کافی نت تو جیبته',h);slide()}
}
function slide(){if(!banners.length)return;bannerBox.innerHTML='';el('img','',bannerBox).src=abs(banners[bn%banners.length])}
setInterval(function(){if(bannerBox.style.display==='block'){bn++;slide()}},6000);
function toBrowser(u){
  try{var b=new PalmServiceBridge();b.onservicecallback=function(m){if(JSON.parse(m).returnValue===false)location.href=u};
    b.call('luna://com.webos.applicationManager/launch',JSON.stringify({id:'com.webos.app.browser',params:{target:u}}))}catch(e){location.href=u}
}
function abs(u){return !u?'':/^https?:/i.test(u)?u:BASE+encodeURI(u)}
function ext(u){return (u.split(/[?#]/)[0].split('.').pop()||'').toLowerCase()}
function isImg(u){return /^(jpg|jpeg|png|gif|webp)$/.test(ext(u))}
function el(tag,text,parent){var e=document.createElement(tag);if(text)e.textContent=text;if(parent)parent.appendChild(e);return e}
function parse(data){
  var out=[];banners=[];
  data.forEach(function(o){
    if(o.disabled)return;
    if(o.type==='home_banner'){var im=(o.images||[])[0]||o.url;if(im)banners.push(im);return}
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
    var all=[];for(var r=0;r<ORDER.length;r+=5)all=all.concat(ORDER.slice(r,r+5).reverse());
    return all.filter(function(t){return t!=='docs'}).map(function(t){return {title:NAMES[t],img:ICONS+({weather:'services',power_outage:'power'}[t]||t)+'.png',go:{kind:'folder',type:t,path:'',title:NAMES[t]}}});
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
    var n=shown++,d=el('div','',g);d.className='t';T.push(d);
    if(e.img){var im=el('img','',d);im.onerror=function(){im.style.display='none'};im.src=/^https:/.test(e.img)?e.img:abs(e.img)}
    el('div',e.title,d);if(e.sub)el('small',e.sub.slice(0,60),d);
    d.onmouseover=function(){focus(n,true)};d.onclick=function(){focus(n,true);open(list[n])};
  });
}
function cols(){var n=0;while(n<T.length&&T[n].offsetTop===T[0].offsetTop)n++;return n||1}
function focus(n,mouse){
  if(n<0||n>=list.length)return;
  while(n>=shown-6&&shown<list.length)more();
  if(T[cur])T[cur].className='t';
  cur=n;var e=T[n];e.className='t f';
  if(mouse)return;
  var top=e.offsetTop,end=top+e.offsetHeight+10;
  if(n<cols()&&end<=g.clientHeight)g.scrollTop=0;else if(top<g.scrollTop)g.scrollTop=top-10;else if(end>g.scrollTop+g.clientHeight)g.scrollTop=end-g.clientHeight;
}
function render(){
  var view=stack[stack.length-1];
  h.textContent=view.title;g.innerHTML='';g.scrollTop=0;shown=0;T=[];g.className=view.kind;list=entries(view);
  if(view.info){var box=el('div','',g);box.id='info';var p=view.info;if(p.images[0])el('img','',box).src=abs(p.images[0]);el('div',p.desc||'توضیحی ثبت نشده',box)}
  chrome(view.kind==='home');
  var n=view.cur!==undefined?view.cur:0;cur=0;more();focus(n);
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
  if(i.type==='video'&&subs.length)return push({kind:'item',title:i.title,entries:subs,info:i});
  if(subs.length===1)return play(subs[0].url,i.title,subs[0].type);
  if(!subs.length)return message(i.desc||'محتوایی برای نمایش ندارد');
  push({kind:'item',title:i.title,entries:subs});
}
function message(text){v.innerHTML='';v.style.display='block';var m=el('div',text,v);m.id='m';m.style.bottom='500px';player=null;web=''}
function play(url,title,type){
  var x=ext(url),u=abs(url),sound=type==='radio'||type==='music'||/^(mp3|m4a|aac|ogg|wav)$/.test(x);
  if(isImg(url)){message(title);el('img','',v).src=u;v.firstChild.style.bottom='40px';return}
  if(/^(apk|pdf|zip|rar|exe)$/.test(x))return message('این نوع فایل روی تلویزیون باز نمی‌شود');
  var media=sound||/^(mp4|m3u8|mkv|mov|webm|ts)$/.test(x),page=/^(html?|php|aspx?)$/.test(x)&&type!=='radio'||/(youtube\.com|youtu\.be|aparat\.com\/(v|live)|t\.me|instagram\.com)/.test(url);
  if(page||(!media&&!/^(video|tv)$/.test(type))){
    if(!/^https?:/i.test(url))return message('این مورد فقط در اپ موبایل باز می‌شود');
    return toBrowser(u);
  }
  message(title);var m=v.firstChild;m.style.bottom='180px';
  var p=player=el(sound?'audio':'video','',v),n=0,wait;
  var base=u.replace(/^https?:\/\/stream-\d+\.zeno\.fm\/([^?\/]+).*$/,'https://stream.zeno.fm/$1');
  var urls=sound&&/^https:/.test(base)?[base,base.replace(/^https/,'http')]:[base],tries=[];
  urls.forEach(function(a){(sound?['','audio/mpeg','audio/aac','application/vnd.apple.mpegurl']:['']).forEach(function(t){tries.push([a,t])})});
  function start(){
    if(player!==p)return;
    var a=tries[n][0],type=tries[n][1],mine=n;
    clearTimeout(wait);if(sound){m.textContent=title+' - در حال اتصال '+(n+1)+' از '+tries.length;wait=setTimeout(function(){if(n===mine&&p.currentTime===0)fail1()},9000)}
    p.innerHTML='';p.removeAttribute('src');
    if(type){var src=el('source','',p);src.type=type;src.onerror=function(){if(n===mine)fail1()};src.src=a;p.load()}else p.src=a;
    var q=p.play();if(q&&q.catch)q.catch(function(){});
  }
  function fail1(){
    if(player!==p)return;clearTimeout(wait);
    if(++n<tries.length)return start();
    web=base;m.textContent='پخش مستقیم نشد (خطای '+(p.error?p.error.code:p.networkState)+'). برای باز کردن در مرورگر تلویزیون تأیید را بزنید';m.style.display='block';
  }
  p.onerror=function(){if(n<tries.length&&!tries[n][1])fail1()};
  p.onplaying=function(){clearTimeout(wait);m.textContent=title;web='';if(!sound)m.style.display='none'};
  bar=el('div','',v);bar.id='c';btns=[];
  [['« ۳۰ ثانیه',function(){seek(-30)}],['پخش / مکث',toggle],['توقف',close],['۳۰ ثانیه »',function(){seek(30)}]].forEach(function(b,k){
    var s=el('span',b[0],bar);s.run=b[1];btns.push(s);s.onmouseover=function(){select(k)};s.onclick=b[1];
  });
  playBtn=btns[1];timeEl=el('span','',bar);
  p.ontimeupdate=function(){var d=p.duration;timeEl.textContent=clock(p.currentTime)+(d&&isFinite(d)?' / '+clock(d):'')};
  p.onpause=function(){playBtn.textContent='▶ پخش';controls()};p.onplay=function(){playBtn.textContent='❚❚ مکث';controls()};
  select(1);start();controls();
}
function clock(t){t=Math.floor(t);var h=Math.floor(t/3600);return (h?h+':':'')+two(Math.floor(t/60)%60)+':'+two(t%60)}
function select(k){btns[bi]&&(btns[bi].className='');bi=k;btns[k].className='s';controls()}
function controls(){
  if(!player||!bar)return;bar.style.display='block';clearTimeout(hide);
  hide=setTimeout(function(){if(player&&player.tagName==='VIDEO'&&!player.paused)bar.style.display='none'},5000);
}
function toggle(){if(player.paused)player.play();else player.pause();controls()}
function seek(n){if(isFinite(player.duration))player.currentTime=Math.max(0,Math.min(player.duration,player.currentTime+n));controls()}
document.onmousemove=function(){controls()};
function close(){if(player){player.pause();player.removeAttribute('src');player.load();player=null}v.innerHTML='';v.style.display='none'}
document.onkeydown=function(ev){
  var k=ev.keyCode;
  if(k===461||k===8||k===27){ev.preventDefault();if(v.style.display==='block')close();else if(stack.length>1){stack.pop();render()}else if(window.webOS||window.close)window.close();return}
  if(v.style.display==='block'){
    if(web&&k===13){var w=web;close();toBrowser(w)}
    else if(player){
      var shownBar=bar.style.display!=='none';
      if(k===415)player.play();else if(k===19)player.pause();
      else if(k===417)seek(30);else if(k===412)seek(-30);
      else if(k===13){if(shownBar)btns[bi].run();else toggle()}
      else if(k===37||k===39){if(shownBar)select(Math.max(0,Math.min(3,bi+(k===39?1:-1))));else seek(k===39?30:-30)}
      else if(k===38||k===40)controls();
      if(k===413)close();
    }
    
    ev.preventDefault();return;
  }
  var c=cols();
  if(k===13)open(list[cur]);else if(k===37)focus(cur+1);else if(k===39)focus(cur-1);else if(k===38)focus(cur-c);else if(k===40)focus(Math.min(cur+c,list.length-1));else return;
  ev.preventDefault();
};
document.onmousewheel=function(ev){
  if(v.style.display==='block')return;
  g.scrollTop-=ev.wheelDelta>0?220:-220;
  if(shown<list.length&&g.scrollTop+g.clientHeight>g.scrollHeight-400)more();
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
(function(){
  var d=document.createElement('div');
  d.style.cssText='position:fixed;left:30px;bottom:8px;font-size:24px;color:#6B7280';
  document.body.insertBefore(d,document.getElementById('v'));
  var x=new XMLHttpRequest();
  x.open('GET','https://raw.githubusercontent.com/asanarzz/ASANNET-APP/main/tv-webos/app/version.json?t='+Date.now());
  x.onload=function(){try{if(x.status===200)d.textContent='نسخه '+JSON.parse(x.responseText).version}catch(e){}};
  x.send();
})();
