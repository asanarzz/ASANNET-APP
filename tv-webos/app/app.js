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
    function add(title,url,ls){out.push({id:o.id,type:NAMES[o.type]?o.type:'link',title:title||'بدون عنوان',desc:o.description||'',url:url||'',links:ls,images:o.images||[],sec:sec,locked:o.locked,pin:o.pinned})}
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
  if(T[cur])T[cur].className='t'+(T[cur].x||'');
  cur=n;var e=T[n];e.className='t'+(e.x||'')+' f';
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
  if(i.type==='video'&&subs.length){var ss=i.links.map(function(l){return l.season||0});return push({kind:'detail',title:i.title,info:i,s:Math.max.apply(null,ss.concat(0))})}
  if(subs.length===1)return play(subs[0].url,i.title,subs[0].type);
  if(!subs.length)return message(i.desc||'محتوایی برای نمایش ندارد');
  push({kind:'item',title:i.title,entries:subs});
}
function message(text){v.innerHTML='';v.style.display='block';var m=el('div',text,v);m.id='m';m.style.bottom='500px';player=null;web=''}
function play(url,title,type){
  var x=ext(url),u=abs(url),sound=type==='radio'||type==='music'||/^(mp3|m4a|aac|ogg|wav)$/.test(x);
  if(isImg(url)){message(title);el('img','',v).src=u;v.firstChild.style.bottom='40px';return}
  if(x==='pdf')return openPdf(u,title);
  if(/^(apk|zip|rar|exe)$/.test(x))return message('این نوع فایل روی تلویزیون باز نمی‌شود');
  var media=sound||/^(mp4|m3u8|mkv|mov|webm|ts)$/.test(x),page=/^(html?|php|aspx?)$/.test(x)&&type!=='radio'||/(youtube\.com|youtu\.be|aparat\.com\/(v|live)|t\.me|instagram\.com)/.test(url);
  if(page||(!media&&!/^(video|tv)$/.test(type))){
    return openWeb(u,title,!/^https?:/i.test(url));
  }
  message(title);var m=v.firstChild;m.style.bottom='180px';
  var p=player=el(sound?'audio':'video','',v),n=0,wait;
  var base=u.replace(/^https?:\/\/stream-\d+\.zeno\.fm\/([^?\/]+).*$/,'https://stream.zeno.fm/$1');
  var urls=sound&&/^https:/.test(base)?[base,base.replace(/^https/,'http')]:[base],tries=[];
  urls.forEach(function(a){(/m3u8/i.test(a)?['application/x-mpegURL','','application/vnd.apple.mpegurl']:sound?['','audio/mpeg','audio/aac','application/x-mpegURL']:['','application/x-mpegURL','video/mp4']).forEach(function(t){tries.push([a,t])})});
  function start(){
    if(player!==p)return;
    var a=tries[n][0],type=tries[n][1],mine=n;
    clearTimeout(wait);{m.textContent=title+' - در حال اتصال '+(n+1)+' از '+tries.length;wait=setTimeout(function(){if(n===mine&&p.currentTime===0)fail1()},9000)}
    p.innerHTML='';p.removeAttribute('src');
    if(type){var src=el('source','',p);src.type=type;src.onerror=function(){if(n===mine)fail1()};src.src=a;p.load()}else p.src=a;
    var q=p.play();if(q&&q.catch)q.catch(function(){});
  }
  function fail1(){
    if(player!==p)return;clearTimeout(wait);
    if(++n<tries.length)return start();
    m.textContent='پخش نشد (خطای '+(p.error?p.error.code:p.networkState)+') '+base.slice(0,90);m.style.display='block';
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
      else if(k===37||k===39){if(shownBar)select(Math.max(0,Math.min(btns.length-1,bi+(k===39?1:-1))));else seek(k===39?30:-30)}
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

var SB='https://ceqkbqcohkflvzlhylij.supabase.co',KEY='eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImNlcWticWNvaGtmbHZ6bGh5bGlqIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODcxNjE5NTQsImV4cCI6MjEwMjczNzk1NH0.KS1I4ANp3UiGsd5yOeDVR426Km9_yEFimtzTn1iyaMs',dlg=null,queue=[],qi=0;
function read(k,d){try{return JSON.parse(localStorage.getItem('asn_'+k))||d}catch(e){return d}}
function save(k,val){try{localStorage.setItem('asn_'+k,JSON.stringify(val))}catch(e){}}
function key(i){return i.id+'|'+i.title+'|'+i.url}
function card(i){return {title:i.title,sub:i.locked?'🔒 قفل':i.desc,img:i.images[0]||(isImg(i.url)?i.url:''),item:i}}
function form(title,fields,done){
  var box=el('div','',document.body);box.id='q';el('div',title,box);
  var inputs=fields.map(function(f){var n=el('input','',box);n.placeholder=f[0];n.value=f[1]||'';return n});
  var ok=el('span','تأیید',box),no=el('span','انصراف',box),msg=el('p','',box);
  dlg={at:0,inputs:inputs,msg:msg,close:function(){document.body.removeChild(box);dlg=null},
    ok:function(){done(inputs.map(function(n){return n.value.trim()}))}};
  ok.onclick=function(){dlg.ok()};no.onclick=function(){dlg.close()};inputs[0].focus();
}
var ERR={bad_token:'توکن درست نیست',invalid:'توکن درست نیست',expired:'مهلت توکن تمام شده',not_found:'توکن پیدا نشد',device_mismatch:'این توکن روی دستگاه دیگری فعال شده',device_limit:'تعداد دستگاه‌های این توکن پر شده'};
function rpc(fn,body,cb){
  var r=new XMLHttpRequest();r.open('POST',SB+'/rest/v1/rpc/'+fn);r.timeout=15000;
  r.setRequestHeader('apikey',KEY);r.setRequestHeader('Authorization','Bearer '+KEY);r.setRequestHeader('Content-Type','application/json');
  r.onload=function(){var o=null;try{o=JSON.parse(r.responseText)}catch(e){}cb(r.status<300&&o?o:{error:'server'})};
  r.onerror=r.ontimeout=function(){cb({error:'network'})};r.send(JSON.stringify(body));
}
function unlock(i){
  var dev=read('dev','');if(!dev){dev=(Date.now().toString(16)+Math.random().toString(16).slice(2)+'00000000000000000000').slice(0,32);save('dev',dev)}
  function granted(p){
    var c={};for(var k in i)c[k]=i[k];c.locked=false;c.url=p.url||'';
    c.links=(p.links||[]).filter(function(l){return l.url});if(p.images&&p.images.length)c.images=p.images;
    baseOpen({item:c});
  }
  function ask(){
    form('باز کردن «'+i.title+'»',[['توکن']],function(a){
      var d=dlg;d.msg.textContent='در حال بررسی…';
      rpc('lock_redeem',{p_item_id:i.id,p_token:a[0],p_national_code:read('nc',''),p_device_id:dev},function(o){
        if(dlg!==d)return;
        if(o.ok){d.close();granted(o.payload||{})}else d.msg.textContent=ERR[o.error]||'باز نشد: '+(o.error||'خطا');
      });
    });
  }
  var nc=read('nc','');if(!nc)return login();
  message('در حال بررسی دسترسی…');
  rpc('lock_get',{p_item_id:i.id,p_national_code:nc,p_device_id:dev},function(o){
    if(v.style.display!=='block')return;close();if(o.ok)granted(o.payload||{});else ask();
  });
}
var baseEntries=entries;
entries=function(view){
  if(view.kind==='home')return baseEntries(view).concat([['⌕','جستجو','search'],['★','علاقه‌مندی‌ها','fav'],['i','درباره ما','about']].map(function(a){return {title:a[1],icon:a[0],act:a[2]}}));
  if(view.kind==='fav'){var f=read('fav',[]);return items.filter(function(i){return f.indexOf(key(i))>=0}).map(card)}
  if(view.kind==='search')return items.filter(function(i){return norm(i.title).indexOf(view.q)>=0}).slice(0,200).map(card);
  return baseEntries(view);
};
function norm(t){return String(t).toLowerCase().replace(/ي/g,'ی').replace(/ك/g,'ک')}
function about(){
  var r=new XMLHttpRequest();r.open('GET',BASE+'contacts.json?t='+Date.now());
  function show(a){message('آسان نت\nبا آسان نت کافی نت تو جیبته\n\n'+a.map(function(c){return ({eitaa:'ایتا',telegram:'تلگرام',phone:'تلفن',instagram:'اینستاگرام'}[c.type]||c.type)+': '+c.value}).join('\n'));v.firstChild.style.bottom='300px'}
  r.onload=function(){try{show(JSON.parse(r.responseText))}catch(e){show([{type:'eitaa',value:'ASAN_NETT'}])}};
  r.onerror=function(){show([{type:'eitaa',value:'ASAN_NETT'}])};r.send();
}
var baseOpen=open;
open=function(e){
  if(!e)return;
  if(e.act==='search')return form('جستجو',[['نام فیلم، شبکه، آهنگ…']],function(a){if(a[0]){dlg.close();push({kind:'search',title:'جستجو: '+a[0],q:norm(a[0])})}});
  if(e.act==='fav')return push({kind:'fav',title:'علاقه‌مندی‌ها'});
  if(e.act==='about')return about();
  if(!e.go&&!e.retry){queue=list;qi=list.indexOf(e)}
  if(e.item&&e.item.locked)return unlock(e.item);
  baseOpen(e);
};
function step(d){
  var n=qi+d;while(queue[n]&&(queue[n].go||queue[n].act))n+=d;
  if(!queue[n])return;var q=queue;close();qi=n;if(q===list)focus(n);
  var e=q[n];if(e.item&&e.item.locked)unlock(e.item);else baseOpen(e);
  queue=q;
}
var basePlay=play;
play=function(url,title,type){
  basePlay(url,title,type);if(!player)return;
  [['قبلی',function(){step(-1)}],['بعدی',function(){step(1)}]].forEach(function(b){
    var k=btns.length,n=el('span',b[0],bar);n.run=b[1];n.onclick=b[1];n.onmouseover=function(){select(k)};btns.push(n);bar.insertBefore(n,timeEl);
  });
  var p=player,id=abs(url),pos=read('pos',{}),resume=type==='video'?pos[id]:0,last=0;
  p.addEventListener('timeupdate',function(){
    var d=p.duration,t=p.currentTime;if(type!=='video'||!isFinite(d)||d<60)return;
    if(resume){var r=resume;resume=0;if(r<d-30){p.currentTime=r;return}}
    if(Math.abs(t-last)<5)return;last=t;
    var all=read('pos',{});if(t>d-30)delete all[id];else if(t>10)all[id]=Math.floor(t);save('pos',all);
  });
};
var baseMore=more;
more=function(){
  var from=shown;baseMore();
  for(var n=from;n<shown;n++)(function(e,d){
    if(e.icon){var ic=el('div',e.icon);ic.className='ic';d.insertBefore(ic,d.firstChild)}
    if(!e.item)return;
    var st=el('b','★',d);if(read('fav',[]).indexOf(key(e.item))>=0)st.className='on';
    st.onclick=function(ev){ev.stopPropagation();fav(e,st)};
  })(list[n],T[n]);
};
function fav(e,st){
  if(!e||!e.item)return;var f=read('fav',[]),k=key(e.item),at=f.indexOf(k);
  if(at<0)f.push(k);else f.splice(at,1);save('fav',f);st.className=at<0?'on':'';
}
var baseKey=document.onkeydown;
document.onkeydown=function(ev){
  var k=ev.keyCode;
  if(dlg){
    if(k===461||k===27){ev.preventDefault();dlg.close()}
    else if(k===38||k===40){ev.preventDefault();dlg.at=Math.max(0,Math.min(dlg.inputs.length-1,dlg.at+(k===40?1:-1)));dlg.inputs[dlg.at].focus()}
    else if(k===13){ev.preventDefault();if(dlg.at<dlg.inputs.length-1)dlg.inputs[++dlg.at].focus();else dlg.ok()}
    return;
  }
  if(player&&(k===33||k===34)){ev.preventDefault();return step(k===33?1:-1)}
  if(k===403&&v.style.display!=='block'){var st=T[cur]&&T[cur].getElementsByTagName('b')[0];if(st)fav(list[cur],st);return}
  baseKey(ev);
};
css.textContent+='.t{position:relative}.t b{position:absolute;top:6px;left:10px;font-size:50px;color:#D1D5DB}.t b.on{color:#F59E0B}.ic{width:140px;height:140px;margin:4px auto 6px;line-height:140px;font-size:80px;color:#fff;background:#512DA8;border-radius:30px}#c{font-size:28px}#c span{padding:10px 18px;margin:0 6px}#q{position:fixed;top:0;bottom:0;left:0;right:0;background:rgba(16,20,50,.96);color:#fff;text-align:center;font-size:40px;padding-top:80px}#q input{display:block;width:900px;margin:24px auto;font-size:40px;padding:14px;text-align:center}#q span{display:inline-block;margin:10px 20px;padding:14px 50px;background:#4F46E5;border-radius:18px}';
var ent2=entries;
entries=function(view){
  if(view.kind!=='detail')return ent2(view);
  var i=view.info,all=(i.url?[{label:'پخش',url:i.url}]:[]).concat(i.links),ss=[];
  i.links.forEach(function(l){if(l.season&&ss.indexOf(l.season)<0)ss.push(l.season)});ss.sort(function(a,b){return b-a});
  return (ss.length>1?ss.map(function(n){return {title:'فصل '+n,season:n,cls:n===view.s?' tab on':' tab'}}):[])
    .concat(all.filter(function(l){return ss.length<2||(l.season||0)===view.s||!l.season}).map(function(l){return {title:l.label||'پخش',url:l.url,type:'video',cls:' row'}}));
};
var open2=open;
open=function(e){
  if(e&&e.season){var w=stack[stack.length-1];w.s=e.season;w.cur=list.indexOf(e);var y=g.scrollTop;render();g.scrollTop=y;return}
  open2(e);
};
var more2=more;
more=function(){
  var from=shown;more2();
  for(var n=from;n<shown;n++){var x=list[n].cls||'';if(list[n].item&&list[n].item.type==='video')x=' poster';if(x){T[n].x=x;T[n].className='t'+x}}
};
var render2=render;
render=function(){render2();if(stack[stack.length-1].kind==='detail')g.scrollTop=0};
function vert(d){
  var a=T[cur],best=-1,score=1e9;if(!a)return;
  if(cur+12>=shown&&shown<list.length)more();
  T.forEach(function(b,n){var dy=(b.offsetTop-a.offsetTop)*d;if(dy<=0)return;var sc=dy*100+Math.abs(b.offsetLeft+b.offsetWidth/2-a.offsetLeft-a.offsetWidth/2);if(sc<score){score=sc;best=n}});
  if(best>=0)focus(best);else g.scrollTop+=d*300;
}
var key2=document.onkeydown;
document.onkeydown=function(ev){
  var k=ev.keyCode,open_=v.style.display==='block';
  if(!dlg&&!open_&&(k===38||k===40)){ev.preventDefault();return vert(k===40?1:-1)}
  if(!dlg&&open_&&!player&&(k===37||k===39)&&v.getElementsByTagName('img')[0]){ev.preventDefault();return step(k===37?1:-1)}
  key2(ev);
};
css.textContent+='#b{left:545px;top:165px;width:830px;height:560px}#g.home{left:96px;right:96px;top:735px;bottom:10px}#g.home .t{width:180px;height:160px;margin:2px 6px;font-size:24px;border-width:4px}#g.home .t img,#g.home .ic{width:100px;height:100px;padding:15px;margin:0 auto 2px;line-height:70px;font-size:56px;box-sizing:border-box;border-radius:24px}.t.poster{width:340px;height:540px;padding:8px;font-size:28px}.t.poster img{height:440px}.t.poster small{display:none}#info{height:auto;min-height:420px}#info img{height:420px}.t.tab{width:220px;height:80px;border-radius:40px;border-color:#4F46E5;color:#4F46E5;line-height:56px;padding:6px}.t.tab.on{background:#4F46E5;color:#fff}.t.row{width:1780px;height:78px;margin:6px 10px;padding:6px;line-height:54px;background:#4F46E5;border-color:#4F46E5;color:#fff;direction:ltr}.t.row b,.t.tab b{display:none}.t.f{border-color:#F59E0B}';
var LE={wrong:'شماره یا رمز اشتباه است',locked:'حساب موقتاً قفل است، کمی بعد امتحان کنید',network:'اتصال برقرار نشد'};
function login(){
  form('ورود به آسان نت (اگر حساب ندارید، اول در اپ گوشی ثبت‌نام کنید)',[['شماره موبایل ۰۹…'],['رمز عبور']],function(a){
    var d=dlg,ph=a[0].replace(/[۰-۹]/g,function(c){return c.charCodeAt(0)-1776});
    if(!/^09\d{9}$/.test(ph))return void(d.msg.textContent='شماره موبایل درست نیست');
    d.msg.textContent='در حال ورود…';
    rpc('login_user',{p_phone:ph,p_password:a[1]},function(o){
      if(dlg!==d)return;
      if(o.status==='ok'){save('nc',ph);save('session',o.token);d.close=d.done;d.close()}
      else d.msg.textContent=LE[o.status||o.error]||'ورود انجام نشد: '+(o.status||o.error);
    });
  });
  dlg.inputs[1].type='password';dlg.done=dlg.close;dlg.close=function(){window.close()};
}
var play3=play;
play=function(url,title,type){
  play3(url,title,type);if(!player)return;
  var p=player,line=document.createElement('div'),fill=el('i','',line);line.id='pr';bar.insertBefore(line,bar.firstChild);
  p.addEventListener('timeupdate',function(){var d=p.duration;line.style.display=isFinite(d)&&d>0?'block':'none';if(d>0)fill.style.width=(100*p.currentTime/d)+'%'});
  line.onclick=function(ev){if(isFinite(p.duration))p.currentTime=p.duration*(ev.clientX-line.getBoundingClientRect().left)/line.offsetWidth};
};
css.textContent+='#pr{display:none;width:1600px;height:18px;margin:0 auto 16px;background:rgba(255,255,255,.35);border-radius:9px;overflow:hidden}#pr i{display:block;height:100%;width:0;background:#F59E0B}';
if(!read('session',''))login();
var web_=null,CDN='https://cdnjs.cloudflare.com/ajax/libs/pdf.js/1.10.100/';
function shell(title,buttons){
  closeWeb();var box=el('div','',document.body);box.id='w';var top=el('p','',box);
  [['✕ بستن',closeWeb]].concat(buttons).forEach(function(b){el('span',b[0],top).onclick=b[1]});
  var info=el('em',title||'',top);web_={box:box,body:el('div','',box),info:info};return web_;
}
function closeWeb(){if(web_){document.body.removeChild(web_.box);web_=null;window.focus()}}
function openWeb(u,title,local){
  var w=shell(title,[]),f=document.createElement('iframe');
  f.setAttribute('sandbox','allow-scripts allow-forms allow-popups'+(local?'':' allow-same-origin'));
  if(!local){f.src=u;w.body.appendChild(f);return}
  var r=new XMLHttpRequest();r.open('GET',u);r.onload=function(){f.srcdoc='<base href="'+u+'">'+r.responseText;if(web_===w)w.body.appendChild(f)};r.send();
}
toBrowser=function(u){openWeb(u,u)};
function openPdf(u,title){
  var doc,page=1,zoom=1,job=0;
  var w=shell('در حال دریافت…',[['صفحهٔ قبل',function(){go(-1)}],['صفحهٔ بعد',function(){go(1)}],['＋',function(){z(1.25)}],['－',function(){z(.8)}]]);
  function draw(){
    var mine=++job;doc.getPage(page).then(function(p){
      if(mine!==job||web_!==w)return;
      var vp=p.getViewport(1400/p.getViewport(1).width*zoom),c=document.createElement('canvas');c.width=vp.width;c.height=vp.height;
      w.body.innerHTML='';w.body.appendChild(c);p.render({canvasContext:c.getContext('2d'),viewport:vp});w.info.textContent=page+' / '+doc.numPages;
    });
  }
  function go(d){if(doc&&page+d>0&&page+d<=doc.numPages){page+=d;w.body.scrollTop=0;draw()}}
  function z(m){if(doc){zoom=Math.max(.4,Math.min(3,zoom*m));draw()}}
  w.go=go;
  function bad(){w.info.textContent='این PDF باز نشد'}
  function run(){PDFJS.workerSrc=CDN+'pdf.worker.min.js';PDFJS.getDocument({url:u,isEvalSupported:false}).then(function(d){doc=d;draw()},bad)}
  if(window.PDFJS)return run();
  var sc=el('script','',document.head);sc.onload=run;sc.onerror=bad;sc.src=CDN+'pdf.min.js';
}
function owner(){var t=read('owner','');if(!t){t=Date.now().toString(16)+Math.random().toString(16).slice(2);save('owner',t)}return t}
function polls(){
  var view={kind:'polls',title:'نظرسنجی',list:[{title:'＋ ساخت نظرسنجی',make:1},{title:'ورود با کد',ask:1}]};push(view);
  [['my_polls',{p_token:owner()},'ساختهٔ من'],['participated_polls',{p_voter_code:read('nc','')},'شرکت‌کرده']].forEach(function(q){
    rpc(q[0],q[1],function(a){
      if(!a.forEach)return;
      a.forEach(function(p){view.list.push({title:p.title,sub:q[2]+' • کد '+p.code+(p.closed?' • پایان‌یافته':''),code:p.code})});
      if(stack[stack.length-1]===view){view.cur=cur;render()}
    });
  });
}
function poll(code,replace){
  rpc('get_poll',{p_code:code,p_voter_code:read('nc',''),p_token:owner()},function(o){
    if(!o.found)return message('نظرسنجی پیدا نشد');
    var done=o.voted||o.closed,sel={};
    var view={kind:'detail2',title:o.title,list:(o.options||[]).map(function(x){return {title:(done?'':'○ ')+x.label+(o.can_see_results&&x.votes!==null?' — '+x.votes+' رأی':''),opt:x.id,cls:' row'}})};
    view.sel=sel;view.multiple=o.multiple;view.code=code;view.done=done;
    if(!done)view.list.push({title:'ثبت رأی',send:1,cls:' row'});
    view.list.push({title:(o.voted?'رأی شما ثبت شده • ':'')+'کد: '+code,cls:' row'});
    if(replace)stack.pop();push(view);
  });
}
var ent3=entries;
entries=function(view){return view.kind==='polls'||view.kind==='detail2'?view.list:ent3(view)};
var open3=open;
open=function(e){
  if(!e)return;var w=stack[stack.length-1];
  if(e.go&&e.go.type==='poll'&&!e.go.path)return polls();
  if(e.ask)return form('ورود با کد',[['کد نظرسنجی']],function(a){dlg.close();poll(a[0])});
  if(e.make)return form('ساخت نظرسنجی',[['عنوان'],['گزینه ۱'],['گزینه ۲'],['گزینه ۳ (اختیاری)'],['گزینه ۴ (اختیاری)']],function(a){
    var opts=a.slice(1).filter(Boolean),d=dlg;if(!a[0]||opts.length<2)return void(d.msg.textContent='عنوان و دو گزینه لازم است');
    rpc('create_poll',{p_owner_code:read('nc',''),p_token:owner(),p_organizer:'',p_title:a[0],p_description:'',p_options:opts,p_multiple:false,p_show_results:'after_vote',p_ends_at:null},function(o){
      var code=typeof o==='string'?o:o.code;if(!code)return void(d.msg.textContent='ساخته نشد');d.close();poll(code);
    });
  });
  if(e.code)return poll(e.code);
  if(e.opt){if(w.done)return;if(!w.multiple){w.sel={};w.list.forEach(function(x){if(x.opt)x.title='○'+x.title.slice(1)})}w.sel[e.opt]=!w.sel[e.opt];e.title=(w.sel[e.opt]?'● ':'○ ')+e.title.slice(2);w.cur=list.indexOf(e);return render()}
  if(e.send){var ids=Object.keys(w.sel).filter(function(k){return w.sel[k]});if(ids.length)rpc('vote_poll',{p_code:w.code,p_voter_code:read('nc',''),p_option_ids:ids},function(){poll(w.code,true)});return}
  if(w.kind==='detail2')return;
  open3(e);
};
var key3=document.onkeydown;
document.onkeydown=function(ev){
  if(!web_)return key3(ev);
  var k=ev.keyCode;ev.preventDefault();
  if(k===461||k===27||k===13)closeWeb();
  else if(web_.go&&(k===37||k===39))web_.go(k===37?1:-1);
  else if(k===38||k===40)web_.body.scrollTop+=k===40?200:-200;
};
var wheel=document.onmousewheel;
document.onmousewheel=function(ev){if(web_)web_.body.scrollTop-=ev.wheelDelta;else wheel(ev)};
css.textContent+='#w{position:fixed;top:0;left:0;width:1920px;height:1080px;background:#F4F5FB;z-index:5}#w p{margin:0;height:90px;line-height:90px;background:#4F46E5;color:#fff;font-size:32px;white-space:nowrap;overflow:hidden}#w span{display:inline-block;margin:0 14px;padding:0 24px;line-height:64px;background:rgba(0,0,0,.25);border-radius:14px}#w>div{height:990px;overflow:auto;text-align:center}#w iframe{width:100%;height:100%;border:0;background:#fff}#q input{margin:14px auto}';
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
