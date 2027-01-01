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
    function add(title,url,ls){out.push({id:o.id,lg:o.lockGroup,type:NAMES[o.type]?o.type:'link',title:title||'بدون عنوان',desc:o.description||'',url:url||'',links:ls,images:o.images||[],sec:sec,locked:o.locked,pin:o.pinned})}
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
  var p=player=el(sound&&!/m3u8/i.test(u)?'audio':'video','',v),n=0,wait;
  var base=u.replace(/^https?:\/\/stream-\d+\.zeno\.fm\/([^?\/]+).*$/,'https://stream.zeno.fm/$1');
  var urls=(sound||/m3u8/i.test(base))&&/^https:/.test(base)?[base,base.replace(/^https/,'http')]:[base],tries=[];
  if(/\.(mp4|mkv)($|\?)/i.test(base)&&!sound){for(var r=0;r<2;r++)tries.push([base,/mp4/i.test(base)?'video/mp4':''])}else urls.forEach(function(a){(/m3u8/i.test(a)?['application/x-mpegURL','','application/vnd.apple.mpegurl']:sound?['','audio/mpeg','audio/aac','application/x-mpegURL']:['','application/x-mpegURL','video/mp4']).forEach(function(t){tries.push([a,t])})});
  if(type==='tv')tries=/m3u8/i.test(base)?[[base,'application/x-mpegURL'],[base,''],[base,'application/vnd.apple.mpegurl']]:[[base,''],[base,'application/x-mpegURL'],[base,'video/mp4']];
  var triedHls=false;
  function start(){
    if(player!==p)return;
    if(useHls){useHls=false;triedHls=true;clearTimeout(wait);return hlsPlay(p,base,title,m)}
    var a=tries[n][0],type=tries[n][1],mine=n;
    clearTimeout(wait);{m.textContent=title+' - در حال اتصال '+(n+1)+' از '+tries.length;wait=setTimeout(function(){if(n===mine&&p.currentTime===0)fail1()},9000)}
    p.innerHTML='';p.removeAttribute('src');
    if(type){var src=el('source','',p);src.type=type;src.onerror=function(){if(n===mine)fail1()};src.src=a;p.load()}else p.src=a;
    var q=p.play();if(q&&q.catch)q.catch(function(){});
  }
  function fail1(){
    if(player!==p)return;clearTimeout(wait);
    if(n+1>=tries.length&&!triedHls&&/\.m3u8/i.test(base)&&window.MediaSource){useHls=true;return start()}
    if(++n>=tries.length&&!probed&&type!=='tv'&&/\.m3u8/i.test(base)){
      probed=1;m.style.display='block';m.textContent='در حال بررسی لینک…';
      var x=new XMLHttpRequest();x.open('GET',base);x.timeout=10000;
      x.onloadend=function(){
        if(player!==p)return;var t=x.status===200?x.responseText:'',L=t.split('\n'),found=[];
        L.forEach(function(line,k){if(line.indexOf('#EXT-X-STREAM-INF')===0&&L[k+1]){var bw=/BANDWIDTH=(\d+)/.exec(line),a=document.createElement('a');var u=L[k+1].trim();
          found.push([/^https?:/i.test(u)?u:base.replace(/[^\/]*([?#].*)?$/,'')+u,bw?+bw[1]:0])}});
        note=x.status===200?(found.length?'فهرست خوانده شد':'فهرست کیفیت ندارد'):'تلویزیون به سرور وصل نشد (کد '+x.status+')';
        found.sort(function(a,b){return a[1]-b[1]}).forEach(function(f){tries.push([f[0],'application/x-mpegURL'],[f[0],''])});
        if(n<tries.length)start();else{n=tries.length-1;fail1()}
      };
      x.send();return;
    }
    if(n<tries.length){m.style.display='block';m.textContent='تلاش دوباره…';return setTimeout(start,1500)}
    m.textContent='پخش نشد (خطای '+(p.error?p.error.code:p.networkState)+') '+note+' '+base.slice(0,90);m.style.display='block';
  }
  p.onerror=function(){if(n<tries.length&&(!tries[n][1]||at>0))fail1()};
  var at=0,probed=0,note='';p.addEventListener('timeupdate',function(){if(p.currentTime>1){if(p.currentTime>at+5)n=0;at=p.currentTime}});p.addEventListener('loadedmetadata',function(){if(at>5)p.currentTime=at});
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
function unlock(i,done){
  var dev=read('dev','');if(!dev){dev=(Date.now().toString(16)+Math.random().toString(16).slice(2)+'00000000000000000000').slice(0,32);save('dev',dev)}
  function granted(p){
    if(done)return done();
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
  if(ss.length>1&&i.links.some(function(l){return !l.season}))ss.push(0);
  return (ss.length>1?ss.map(function(n){return {title:n?'فصل '+n:'سایر',season:n,cls:n===view.s?' tab on':' tab'}}):[])
    .concat(all.filter(function(l){return ss.length<2||(l.season||0)===view.s}).map(function(l){return {title:l.label||'پخش',url:l.url,type:'video',cls:' row'}}));
};
var open2=open;
open=function(e){
  if(e&&e.season!==undefined){var w=stack[stack.length-1];w.s=e.season;w.cur=list.indexOf(e);var y=g.scrollTop;render();g.scrollTop=y;return}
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
  dlg.inputs[1].type='password';var fp=el('span','فراموشی رمز',dlg.msg.parentNode);fp.onclick=function(){dlg.done();recover()};var rg=el('span','ثبت‌نام',dlg.msg.parentNode);rg.onclick=function(){var x=dlg;x.done();register()};dlg.done=dlg.close;dlg.close=function(){window.close()};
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
  function bad(e){w.info.textContent='PDF باز نشد: '+((e&&e.message)||'نمایشگر PDF دریافت یا اجرا نشد')}
  function run(){w.info.textContent='۲ از ۲: دریافت فایل…';PDFJS.disableWorker=true;PDFJS.disableFontFace=true;PDFJS.workerSrc=BASE+'tv-webos/app/pdf.worker.min.js';(function get(url,again){PDFJS.getDocument({url:url,isEvalSupported:false}).then(function(d){doc=d;draw()},function(e){if(again)get(again);else bad(e)})})(u,u.indexOf(PROXY)===0||u.indexOf(BASE)===0?null:PROXY+encodeURIComponent(u))}
  window.onerror=function(m){if(web_===w&&!doc)w.info.textContent='خطای PDF: '+m};
  if(window.PDFJS)return run();
  w.info.textContent='۱ از ۲: دریافت نمایشگر PDF…';
  (function next(files){
    if(!files.length)return window.PDFJS?run():bad();
    var x=new XMLHttpRequest();x.open('GET',BASE+'tv-webos/app/'+files[0]);x.timeout=30000;
    x.onload=function(){if(x.status!==200&&x.status!==0)return bad({message:'فایل نمایشگر در مخزن نیست'});el('script',x.responseText,document.head);next(files.slice(1))};
    x.onerror=x.ontimeout=function(){bad({message:'نمایشگر دریافت نشد'})};x.send();
  })(['pdf.min.js','pdf.worker.min.js']);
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
var open4=open;
open=function(e){
  var i=e&&e.item;
  if(i&&!i.locked&&i.images.length&&i.type!=='video'&&i.type!=='music'&&(/^(newspaper|price|weather)$/.test(i.type)||((!i.url||isImg(i.url))&&!i.links.length))){
    queue=list;qi=list.indexOf(e);
    if(i.images.length===1)return picture(i.images[0],i.title);
    return push({kind:'detail2',title:i.title,list:i.images.map(function(u,k){return {title:'تصویر '+(k+1),img:u,url:u,type:'image'}})});
  }
  open4(e);
};
function picture(u,title){message(title);el('img','',v).src=abs(u);v.firstChild.style.bottom='20px'}
var back=el('div','→',document.body);back.id='bk';
back.onclick=function(){if(v.style.display==='block')close();else if(stack.length>1){stack.pop();render()}};
setInterval(function(){back.style.display=player&&player.tagName==='VIDEO'&&bar&&bar.style.display==='none'?'none':stack.length>1||v.style.display==='block'?'block':'none'},200);
var MONTHS=['فروردین','اردیبهشت','خرداد','تیر','مرداد','شهریور','مهر','آبان','آذر','دی','بهمن','اسفند'],events=null;
function calendar(){
  var off=0,w=shell('',[['ماه قبل',function(){go(-1)}],['ماه بعد',function(){go(1)}]]);
  function day(d,n){return new Date(d.getFullYear(),d.getMonth(),d.getDate()+n,12)}
  function parts(d){return jalali(d).split('/').map(Number)}
  function draw(){
    var today=new Date(),first=day(today,1-parts(today)[2]),k;
    for(k=0;k<Math.abs(off);k++){first=off>0?day(first,32):day(first,-1);first=day(first,1-parts(first)[2])}
    var p=parts(first),todayJ=jalali(today),list_=[];w.body.innerHTML='';w.info.textContent=MONTHS[p[1]-1]+' '+p[0];
    var grid=el('div','',w.body);grid.id='cal';
    ['شنبه','یکشنبه','دوشنبه','سه‌شنبه','چهارشنبه','پنجشنبه','جمعه'].forEach(function(n){el('b',n,grid)});
    for(k=0;k<(first.getDay()+1)%7;k++)el('i','',grid);
    for(var d=first;parts(d)[1]===p[1];d=day(d,1)){
      var j=parts(d)[2],ev=(events&&events.shamsi||[]).filter(function(x){return x.m===p[1]&&x.d===j});
      var c=el('i',String(j),grid);el('small',String(d.getDate()),c);
      if(d.getDay()===5||ev.some(function(x){return x.h}))c.className='off';
      if(jalali(d)===todayJ)c.className+=' now';
      var q=hijri(day(d,read('hoff',0)));(events&&events.hijri||[]).forEach(function(x){if(q&&x.m===q.m&&(x.d===q.d||(x.alt29&&q.d===29&&q.len===29))){ev.push(x);if(x.h)c.className=c.className.replace(/^(?!off)/,'off ')}});
      ev.forEach(function(x){list_.push(j+' '+MONTHS[p[1]-1]+': '+x.t)});
    }
    el('p',list_.join('  •  '),w.body).id='ev';
  }
  function go(n){off+=n;draw()}
  w.go=go;draw();
  if(!events){var r=new XMLHttpRequest();r.open('GET',BASE+'app/src/main/assets/calendar_events.json');r.onload=function(){try{events=JSON.parse(r.responseText);if(web_===w)draw()}catch(e){}};r.send()}
}
dateBox.onclick=calendar;
css.textContent+='#bk{display:none;position:fixed;left:420px;top:40px;width:90px;height:80px;line-height:76px;text-align:center;font-size:56px;color:#fff;background:rgba(0,0,0,.45);border-radius:20px;z-index:4}#cal{width:1610px;margin:10px auto;overflow:hidden}#cal b,#cal i{float:right;width:222px;margin:3px;border-radius:14px;font-style:normal}#cal b{height:50px;line-height:50px;font-size:28px}#cal i{height:100px;background:#fff;font-size:44px;line-height:64px}#cal i:empty{background:none}#cal small{display:block;font-size:22px;line-height:28px;color:#6B7280}#cal .off{color:#E53935}#cal .now{background:#4F46E5;color:#fff}#ev{height:auto!important;line-height:1.7!important;background:none!important;color:#1E1B2E!important;white-space:normal!important;font-size:28px!important;padding:0 40px}';
function hdr(){return {apikey:KEY,Authorization:'Bearer '+KEY,'Content-Type':'application/json'}}
function http(method,path,body,cb,extra){
  var r=new XMLHttpRequest(),h=hdr(),k;r.open(method,SB+path);for(k in extra)h[k]=extra[k];for(k in h)r.setRequestHeader(k,h[k]);
  r.onload=function(){var o=null;try{o=JSON.parse(r.responseText)}catch(e){}cb(r.status<300,o)};r.onerror=function(){cb(false,null)};r.send(body?JSON.stringify(body):null);
}
function sha256(str){
  var K=[],H=[],n=2,c=0,i,j;function f(x){return (x-Math.floor(x))*4294967296|0}
  while(c<64){for(i=2;i*i<=n&&n%i;i++);if(i*i>n){if(c<8)H[c]=f(Math.pow(n,.5));K[c++]=f(Math.pow(n,1/3))}n++}
  var b=[];for(i=0;i<str.length;i++)b.push(str.charCodeAt(i));var len=b.length*8;b.push(128);while(b.length%64!==56)b.push(0);
  for(i=7;i>=0;i--)b.push(i>3?0:(len>>>(i*8))&255);
  function R(x,y){return (x>>>y)|(x<<(32-y))}
  for(j=0;j<b.length;j+=64){
    var w=[],a=H.slice(0);
    for(i=0;i<64;i++){
      w[i]=i<16?(b[j+4*i]<<24|b[j+4*i+1]<<16|b[j+4*i+2]<<8|b[j+4*i+3]):(w[i-16]+(R(w[i-15],7)^R(w[i-15],18)^(w[i-15]>>>3))+w[i-7]+(R(w[i-2],17)^R(w[i-2],19)^(w[i-2]>>>10)))|0;
      var e=a[4],t1=(a[7]+(R(e,6)^R(e,11)^R(e,25))+((e&a[5])^(~e&a[6]))+K[i]+w[i])|0,t2=((R(a[0],2)^R(a[0],13)^R(a[0],22))+((a[0]&a[1])^(a[0]&a[2])^(a[1]&a[2])))|0;
      a.pop();a.unshift((t1+t2)|0);a[4]=(a[4]+t1)|0;
    }
    for(i=0;i<8;i++)H[i]=(H[i]+a[i])|0;
  }
  return H.map(function(x){return ('0000000'+(x>>>0).toString(16)).slice(-8)}).join('');
}
var stats={};
http('GET','/rest/v1/rating_stats?select=item_id,avg_score,votes',null,function(ok,a){if(ok&&a)a.forEach(function(x){stats[x.item_id]=x})});
function rate(i){
  form('امتیاز شما به «'+i.title+'» از ۱ تا ۱۰',[['۱ تا ۱۰']],function(a){
    var d=dlg,n=parseInt(a[0].replace(/[۰-۹]/g,function(c){return c.charCodeAt(0)-1776}),10);if(!(n>=1&&n<=10))return void(d.msg.textContent='عدد ۱ تا ۱۰ بنویسید');
    http('POST','/rest/v1/ratings?on_conflict=item_id,voter_id',{item_id:i.id,voter_id:sha256('kafinet-rating:'+read('nc','')),score:n},function(ok){
      if(ok){d.close();message('امتیاز ثبت شد')}else d.msg.textContent='ثبت نشد';
    },{Prefer:'resolution=merge-duplicates,return=minimal'});
  });
}
function register(){
  form('ثبت‌نام در آسان نت',[['نام'],['نام خانوادگی'],['شماره موبایل'],['ایمیل'],['رمز عبور']],function(a){
    var d=dlg;d.msg.textContent='در حال ارسال کد…';
    http('POST','/functions/v1/auth-mail',{action:'code',email:a[3],purpose:'register'},function(ok){
      if(dlg!==d)return;if(!ok)return void(d.msg.textContent='کد ارسال نشد');d.done();
      form('کدی که به ایمیل آمد',[['کد تأیید']],function(c){
        var q=dlg;rpc('register_user',{p_first_name:a[0],p_last_name:a[1],p_phone:a[2],p_email:a[3],p_code:c[0],p_password:a[4],p_photo_url:'',p_device_id:owner()},function(o){
          if(o.status==='ok'){save('nc',a[2]);save('session',o.token);q.close()}else q.msg.textContent='ثبت‌نام نشد: '+(o.status||o.error);
        });
      });
      dlg.done=dlg.close;dlg.close=function(){dlg.done();login()};
    });
  });
  dlg.done=dlg.close;dlg.close=function(){dlg.done();login()};
}
function support(){
  var w=shell('پشتیبانی',[['✎ پیام جدید',write]]);
  function show(){rpc('support_fetch',{p_token:owner()},function(a){if(web_!==w||!a.forEach)return;w.body.innerHTML='';a.forEach(function(m){el('h2',(m.sender==='user'?'شما: ':'پشتیبانی: ')+(m.message||'(پیوست)'),w.body)});if(!a.length)el('h2','هنوز پیامی نیست',w.body);w.body.scrollTop=w.body.scrollHeight})}
  function write(){form('پیام به پشتیبانی',[['متن پیام']],function(a){if(!a[0])return;dlg.close();rpc('support_send',{p_token:owner(),p_message:a[0],p_attachment_url:null,p_attachment_type:null,p_attachment_name:null},show)})}
  show();
}
var ent5=entries;
entries=function(view){
  if(view.kind==='menu')return [['درباره آسان‌نت و راه‌های ارتباطی','about'],['پیام به پشتیبانی','support'],['به‌روزرسانی برنامه','update'],['معرفی برنامه به دوستان','share'],['خروج از حساب','logout']].map(function(a){return {title:a[0],menu:a[1],cls:' row'}});
  var out=ent5(view);
  if(view.kind==='detail'&&view.info.type==='video'){var st=stats[view.info.id];out=[{title:(st?'★ '+Number(st.avg_score).toFixed(1)+' ('+st.votes+' رأی) — ':'')+'امتیاز دادن',rate:view.info,cls:' rate'}].concat(out)}
  return out;
};
var open5=open;
open=function(e){
  if(e&&e.rate)return rate(e.rate);
  if(e&&e.menu){
    if(e.menu==='about')return about();if(e.menu==='support')return support();if(e.menu==='update')return checkUpdate();
    if(e.menu==='share')return message('آسان نت را از این آدرس بگیرید:\nasanarzz.github.io/ASANNET-APP/apk/latest.apk');
    save('session','');return location.reload();
  }
  open5(e);
};
function checkUpdate(){
    message('در حال بررسی…');
    var r=new XMLHttpRequest();r.open('GET',BASE+'tv-webos/app/app.js?t='+Date.now());r.timeout=15000;
    function fail(){if(v.style.display==='block')message('به گیت‌هاب وصل نشد. کد فعلی: '+CODE)}
    r.onload=function(){
      var m=/var CODE=(\d+)/.exec(r.responseText);if(r.status!==200||!m)return fail();if(v.style.display!=='block')return;
      if(+m[1]<=CODE)return message('برنامه به‌روز است. کد '+CODE);
      message('کد جدید '+m[1]+' آماده است. در حال به‌روزرسانی…');setTimeout(function(){location.reload()},2000);
    };
    r.onerror=r.ontimeout=fail;r.send();
  }
var mb=el('div','',document.body);mb.id='mb';for(var q=0;q<3;q++)el('i','',mb);mb.onclick=function(){if(stack[stack.length-1].kind==='home'&&!dlg)push({kind:'menu',title:'منو'})};
setInterval(function(){mb.style.display=stack.length===1&&v.style.display!=='block'?'block':'none'},200);
css.textContent+='#mb{position:fixed;left:420px;top:40px;width:90px;height:80px;line-height:76px;text-align:center;font-size:56px;color:#fff;cursor:pointer;z-index:4}#w h2{font-size:34px;background:#fff;margin:12px 200px;padding:14px;border-radius:18px}#q{overflow:auto}';
var HS=20089,HM=7,HL='100100101110101010010110110101001010110110101001010110111001001101101100100101101101010010101101101010010110101101001010101';
function hijri(d){var n=Date.UTC(d.getFullYear(),d.getMonth(),d.getDate())/864e5-HS,m=0,len;if(n<0)return;while(m<HL.length){len=29+(+HL[m]);if(n<len)return {m:(HM-1+m)%12+1,d:n+1,len:len};n-=len;m++}}
function ads(){
  var view={kind:'polls',title:'تبلیغات کاربران',list:[]};push(view);
  http('GET','/rest/v1/ads_public?select=*&order=created_at.desc&limit=300',null,function(ok,a){
    if(!ok||!a)return message('تبلیغات دریافت نشد');
    view.list=a.map(function(x){var im=x.images||[];return {title:x.title,sub:(x.price?x.price+' • ':'')+(x.city||''),img:im[0],ad:x}});
    if(stack[stack.length-1]===view)render();
  });
}
function showAd(x){
  var list_=[{title:'قیمت: '+(x.price||'توافقی')+' • '+(x.city||''),cls:' row'},{title:'فروشنده: '+(x.seller_name||'')+(x.phone?' • '+x.phone:'')+(x.eitaa_id?' • ایتا: '+x.eitaa_id:''),cls:' row'}];
  (x.images||[]).forEach(function(u,k){list_.push({title:'تصویر '+(k+1),img:u,url:u,type:'image'})});
  push({kind:'detail',title:x.title,info:{type:'ad',images:x.images||[],desc:x.description,links:[]},list:list_});
}
var ent6=entries;entries=function(view){if(view.info&&view.info.type==='ad')return view.list;return ent6(view)};
var open6=open;
open=function(e){
  if(e&&e.go&&e.go.type==='banner'&&!e.go.path)return ads();
  if(e&&e.ad)return showAd(e.ad);
  var w=stack[stack.length-1];if(e&&w.info&&w.info.type==='ad'&&!e.url)return;
  open6(e);
};
function recover(){
  function back(f){dlg.done=dlg.close;dlg.close=function(){dlg.done();f()}}
  form('بازیابی رمز',[['ایمیل حساب']],function(a){
    var d=dlg;d.msg.textContent='در حال ارسال کد…';
    http('POST','/functions/v1/auth-mail',{action:'code',email:a[0],purpose:'reset'},function(ok){
      if(dlg!==d)return;if(!ok)return void(d.msg.textContent='کد ارسال نشد');d.done();
      form('رمز جدید',[['کد ایمیل'],['رمز جدید']],function(c){
        var q=dlg;rpc('reset_password_by_email',{p_email:a[0],p_code:c[0],p_new_password:c[1]},function(o){if(o.status==='ok')q.done();else q.msg.textContent='انجام نشد: '+(o.status||o.error);if(o.status==='ok')login()});
      });
      dlg.inputs[1].type='password';back(login);
    });
  });
  back(login);
}
var ent7=entries;
entries=function(view){
  if(view.kind==='settings'){var h=read('hoff',0);return [{title:'تنظیم تاریخ قمری: '+(h>0?'+':'')+h+' روز (برای تغییر بزنید)',set:'hoff',cls:' row'},{title:'پاک کردن علاقه‌مندی‌ها',set:'fav',cls:' row'},{title:'پاک کردن محل ادامهٔ فیلم‌ها',set:'pos',cls:' row'}]}
  var out=ent7(view);
  if(view.kind==='menu')out=[{title:'تنظیمات',set:'open',cls:' row'}].concat(out);
  return out;
};
var poll0=poll;
poll=function(code,replace){
  poll0(code,replace);
  rpc('my_polls',{p_token:owner()},function(a){
    var w=stack[stack.length-1];
    if(!a.some||w.code!==code||!a.some(function(p){return p.code===code})||w.owned)return;
    w.owned=1;w.list.push({title:'پایان دادن به رأی‌گیری',manage:'close_poll',cls:' row'},{title:'حذف نظرسنجی',manage:'delete_poll',cls:' row'});w.cur=cur;render();
  });
};
var open7=open;
open=function(e){
  if(e&&e.set){
    if(e.set==='open')return push({kind:'settings',title:'تنظیمات'});
    if(e.set==='hoff'){var h=read('hoff',0)+1;save('hoff',h>2?-2:h)}else{save(e.set,e.set==='fav'?[]:{});return message('پاک شد')}
    stack[stack.length-1].cur=cur;return render();
  }
  if(e&&e.manage){
    var w=stack[stack.length-1];
    if(e.manage==='delete_poll'&&!e.sure){e.sure=1;e.title='برای حذف قطعی دوباره بزنید';w.cur=cur;return render()}
    return rpc(e.manage,{p_code:w.code,p_token:owner()},function(o){
      if(o!==true&&o!=='true')return message('انجام نشد');
      if(e.manage==='close_poll')return poll(w.code,true);
      stack.pop();stack.pop();polls();
    });
  }
  open7(e);
};
function season(l){return Number(l.season)>0?Number(l.season):0}
var VG=['فیلم','سریال','فیلم ایرانی','سریال ایرانی'];
function group(i){var x=i.sec.trim();return VG.indexOf(x)>0?x:'فیلم'}
var ent8=entries;
entries=function(view){
  if(view.kind==='folder'&&view.type==='video'){
    if(!view.group)return VG.map(function(n){return {title:n,icon:'▶',group:n,cls:' cat'}});
    return items.filter(function(i){return i.type==='video'&&group(i)===view.group}).map(card);
  }
  if(view.kind==='detail'&&view.info.type==='video'){
    var has=view.info.links.some(function(l){return season(l)>0});
    view.info.links.forEach(function(l){var m=!has&&/S\s*0*(\d{1,2})[\s._-]*E\s*\d/i.exec(l.label||'');l.season=m?+m[1]:season(l)});
    var nums=view.info.links.map(function(l){return l.season}).filter(function(n){return n>0});
    if(!view.s&&nums.length)view.s=Math.max.apply(null,nums);
  }
  return ent8(view);
};
var PAGES='https://asanarzz.github.io/ASANNET-APP/';
var open8=open;
open=function(e){
  if(e&&e.group)return push({kind:'folder',type:'video',path:'',group:e.group,title:e.group});
  var i=e&&e.item;
  if(i&&!i.locked&&!(i.images.length&&/^(price|weather|newspaper)$/.test(i.type))){
    var links=(i.url?[i.url]:[]).concat(i.links.map(function(l){return l.url}));
    var pdf=links.filter(function(u){return /\.pdf/i.test(u)})[0],page=links.filter(function(u){return /\.html?($|[?#])/i.test(u)})[0];
    if(pdf&&i.type!=='video'&&links.length===1)return openPdf(abs(pdf),i.title);
    if(page&&i.type!=='video'&&links.length===1){queue=list;qi=list.indexOf(e);var u=/^https?:/i.test(page)?page:PAGES+encodeURI(page);return openWeb(u,i.title)}
  }
  open8(e);
};
css.textContent+='.t.rate{float:none;clear:both;width:460px;height:70px;margin:14px auto;padding:4px;line-height:50px;font-size:28px;background:#FFF7E0;border-color:#F59E0B;color:#B45309;border-radius:36px}.t.rate b{display:none}.t.cat{width:830px;height:340px;font-size:54px}';
openWeb=function(u,title){
  u=String(u).replace(/^https:\/\/raw\.githubusercontent\.com\/asanarzz\/ASANNET-APP\/main\//,PAGES);
  var zoom=1,f=null;
  var w=shell(title,[['＋ بزرگ',function(){z(.25)}],['－ کوچک',function(){z(-.25)}],['↻ دوباره',function(){openWeb(u,title)}]]);
  var line=el('u','',w.box),own=/^https:\/\/[^\/]+\.github\.io\//.test(u);
  function status(t,pc){if(web_!==w)return;w.info.textContent=t;line.style.width=pc+'%'}
  function fit(){if(!f)return;f.style.position='absolute';f.style.left=0;f.style.top='98px';f.style.width=(1920/zoom)+'px';f.style.height=(982/zoom)+'px';f.style.webkitTransform=f.style.transform='scale('+zoom+')'}
  function z(d){zoom=Math.max(.5,Math.min(3,zoom+d));fit()}
  function show(html){
    if(web_!==w)return;status('در حال ساختن صفحه…',80);
    f=document.createElement('iframe');f.setAttribute('sandbox','allow-scripts allow-forms'+(own?' allow-same-origin':''));
    f.onload=function(){status(title+' - آماده',100)};
    if(html===null)f.src=u;else f.srcdoc='<base href="'+u.replace(/"/g,'%22')+'">'+html;
    w.body.appendChild(f);fit();
  }
  if(own)return show(null);
  status('در حال دریافت صفحه…',10);
  var r=new XMLHttpRequest();r.open('GET',PROXY+encodeURIComponent(u));r.timeout=12000;
  r.onprogress=function(ev){status('در حال دریافت… '+Math.round(ev.loaded/1024)+' کیلوبایت',ev.lengthComputable?10+60*ev.loaded/ev.total:40)};
  r.onload=function(){
    var t=r.getResponseHeader('Content-Type')||'';
    if(/pdf/i.test(t)||r.responseText.slice(0,5)==='%PDF-'){if(web_===w)openPdf(PROXY+encodeURIComponent(u),title);return}
    if(r.status!==200)return show(null);
    show(r.responseText);
  };
  r.onerror=r.ontimeout=function(){show(null)};r.send();
};
css.textContent+='#w u{position:absolute;top:90px;right:0;height:8px;background:#F59E0B;z-index:2}#w iframe{-webkit-transform-origin:0 0;transform-origin:0 0}#w>div{direction:rtl}';
var play9=play;
play=function(url,title,type){
  play9(url,title,type);if(!player)return;
  var w=stack[stack.length-1],name=el('div',w.kind==='detail'?w.title+' - '+title:title,bar);name.id='tt';
};
function un64(x){x=x.replace(/-/g,'+').replace(/_/g,'/');while(x.length%4)x+='=';return JSON.parse(decodeURIComponent(escape(atob(x))))}
function money(n){return '\u200E'+String(Math.round(n*100)/100).replace(/\B(?=(\d{3})+(?!\d))/g,',')}
var LB={usd:'دلار',eur:'یورو',gbp:'پوند',aed:'درهم',try:'لیر ترکیه','18ayar':'طلای ۱۸ عیار',sekkeh:'سکه امامی',bahar:'سکه بهار آزادی',nim:'نیم سکه',rob:'ربع سکه',gerami:'سکه گرمی',btc:'بیت‌کوین (دلار)',eth:'اتریوم (دلار)'};
var web9=openWeb;
openWeb=function(u,title,local){
  var m=/\/ASANNET-APP\/(price|asasi|khodro)\/[^#]*[?#&][sd]=([A-Za-z0-9_-]+)/.exec(u),D,rows=[];
  if(!m)return web9(u,title,local);
  try{
    D=un64(m[2]);
    if(m[1]==='price'){
      var usd=0;D.i.forEach(function(p){if(p[0]==='usd')usd=+p[1]});
      D.i.forEach(function(p){var k=String(p[0]).toLowerCase(),n=+p[1];if(/^(sekkeh|bahar|nim|rob|gerami)$/.test(k))n*=1000;if(/^(btc|eth)$/.test(k)&&n>1e7&&usd)n/=usd;rows.push([LB[k]||k,money(n)])});
    }else if(m[1]==='asasi')D.n.forEach(function(r){rows.push([r[0],(D.u||[])[r[1]]||'',money(r[2])])});
    else D.n.forEach(function(r){rows.push([r[0],'بازار: '+money(r[1]),+r[2]>0?'کارخانه: '+money(r[2]):''])});
  }catch(e){return web9(u,title,local)}
  var zoom=1,w=shell('',[['＋ بزرگ',function(){z(.2)}],['－ کوچک',function(){z(-.2)}]]),t=new Date(D.t*1000),box=el('div','',w.body);box.id='wx';
  w.info.textContent=title+' • '+jalali(t)+' ساعت '+two(t.getHours())+':'+two(t.getMinutes());
  function z(d){zoom=Math.max(.6,Math.min(1.4,zoom+d));box.style.zoom=zoom}
  rows.forEach(function(r){var p=el('p','',box);el('b',r[0],p);r.slice(1).forEach(function(c){el('span',c,p)})});
};
css.textContent+='#tt{direction:rtl;font-size:34px;margin-top:14px;text-shadow:0 0 8px #000}';
var web10=openWeb;
openWeb=function(u,title,local){
  if(/kanoon\.ir\/Downloads\//i.test(u))return openPdf(u,'نمونه سوال '+title);
  return web10(u,title,local);
};
var web11=openWeb;
openWeb=function(u,title,local){
  if(!/^https?:\/\/(www\.)?google\.com\/?$/i.test(u))return web11(u,title,local);
  var w=shell(title,[]),f=document.createElement('iframe');f.setAttribute('sandbox','allow-scripts allow-forms allow-same-origin');
  f.src='https://www.google.com/webhp?igu=1';w.body.appendChild(f);
};
var tvPages={};
(function(){var r=new XMLHttpRequest();r.open('GET',BASE+'tv-webos/pages/index.json?t='+Date.now());r.onload=function(){try{if(r.status===200)tvPages=JSON.parse(r.responseText)}catch(e){}};r.send()})();
var web12=openWeb;
openWeb=function(u,title,local){
  var k=u.replace(/[?#].*$/,'').replace(/^https?:\/\//,'').replace(/^raw\.githubusercontent\.com\/asanarzz\/ASANNET-APP\/main\//,'asanarzz.github.io/ASANNET-APP/').replace(/index\.html$/,'');
  var file=tvPages[k];
  if(/\/(weather|price|asasi|khodro)\/[^#]*[?#&][sd]=/.test(u))return web12(u,title,local);
  if(!file)return web12(u,/asanarzz\.github\.io|ASANNET-APP\/main/.test(u)?title+' (تبدیل‌نشده)':title,local);
  return web12(PAGES+'tv-webos/pages/'+file+(/[?#].*$/.exec(u)||[''])[0],title+' (نسخهٔ تلویزیون)');
};
var opened={},open13=open;
open=function(e){
  var f=e&&e.go;
  if(f&&f.kind==='folder'&&f.path){
    var m=items.filter(function(i){return i.type===f.type&&(i.sec===f.path||i.sec.indexOf(f.path+'/')===0)}),key=f.type+'|'+f.path;
    if(m.length&&!opened[key]&&m.every(function(i){return i.locked&&i.lg})){
      var c={};for(var k in m[0])c[k]=m[0][k];c.title='پوشه '+f.title;
      return unlock(c,function(){opened[key]=1;push(f)});
    }
  }
  open13(e);
};
// arrow keys reach every button: header, toolbar and forms
var hi=-1,si=0,sh=null;
function mark(list_,n){list_.forEach(function(b,k){b.style.outline=k===n?'6px solid #F59E0B':''})}
function heads(){return [dateBox,back,mb].filter(function(b){return b.offsetWidth})}
var key13=document.onkeydown;
document.onkeydown=function(ev){
  var k=ev.keyCode,arrow=k>=37&&k<=40,h,n;
  if(dlg){
    var box=document.getElementById('q'),all=Array.prototype.slice.call(box.querySelectorAll('input,span'));
    if(k===38||k===40||(k===13&&document.activeElement.tagName!=='INPUT')){
      ev.preventDefault();
      if(k===13)return all[dlg.at]&&all[dlg.at].click();
      dlg.at=Math.max(0,Math.min(all.length-1,dlg.at+(k===40?1:-1)));
      mark(all,dlg.at);if(all[dlg.at].tagName==='INPUT')all[dlg.at].focus();else document.activeElement.blur();return;
    }
    return key13(ev);
  }
  if(web_&&(k===37||k===39||k===13)){
    ev.preventDefault();var t=Array.prototype.slice.call(web_.box.querySelectorAll('p>span'));
    if(sh!==web_){sh=web_;si=0}
    if(k===13)return t[si].click();
    si=Math.max(0,Math.min(t.length-1,si+(k===37?1:-1)));return mark(t,si);
  }
  if(!web_&&v.style.display!=='block'){
    h=heads();
    if(hi>=0&&(arrow||k===13)){
      ev.preventDefault();mark(h,-1);
      if(k===40){hi=-1;return}
      if(k===13){n=h[hi];hi=-1;return n&&n.click()}
      hi=Math.max(0,Math.min(h.length-1,hi+(k===37?-1:k===39?1:0)));return mark(h,hi);
    }
    if(k===38&&T[cur]&&!T.some(function(b){return b.offsetTop<T[cur].offsetTop})){ev.preventDefault();hi=0;g.scrollTop=0;return mark(h,0)}
  }
  key13(ev);
};
setInterval(function(){
  if(player&&player.tagName==='VIDEO'&&bar&&bar.style.display==='none')back.style.display='none';
},100);
var PS={};
(function(){var r=new XMLHttpRequest();r.open('GET',BASE+'player_settings.json?t='+Date.now());r.onload=function(){try{if(r.status===200)PS=JSON.parse(r.responseText)}catch(e){}};r.send()})();
function mb_(b){return b>1e9?(b/1073741824).toFixed(2)+' گیگابایت':(b/1048576).toFixed(1)+' مگابایت'}
var play15=play;
play=function(url,title,type){
  play15(url,title,type);if(!player||!bar)return;
  var p=player,src=abs(url),vars=[],q=-1,used=0,last=0,size=0,hls=/\.m3u8/i.test(src),pre=type==='tv'?'tv':type==='radio'?'radio':'';
  var meter=!pre||PS[pre+'UsageMeter']!==false,info=el('div','',bar);info.id='us';
  if(hls&&(!pre||PS[pre+'Quality']!==false)){
    var x=new XMLHttpRequest();x.open('GET',src);x.onload=function(){
      if(player!==p||x.status!==200)return;var L=x.responseText.split('\n');
      L.forEach(function(line,k){if(line.indexOf('#EXT-X-STREAM-INF')||!L[k+1])return;var bw=/[:,]BANDWIDTH=(\d+)/.exec(line),h=/RESOLUTION=\d+x(\d+)/.exec(line),u=L[k+1].trim();
        vars.push({u:/^https?:/i.test(u)?u:src.replace(/[^\/]*([?#].*)?$/,'')+u,bw:bw?+bw[1]:0,h:h?+h[1]:0})});
      if(vars.length<2)return;vars.sort(function(a,b){return b.bw-a.bw});
      var k=btns.length,b=el('span','کیفیت: خودکار',bar);
      b.run=b.onclick=function(){
        q=q+1>=vars.length?-1:q+1;var o=vars[q];b.textContent='کیفیت: '+(o?(o.h?o.h+'p':Math.round(o.bw/1000)+' kbps'):'خودکار');
        if(p.hls){p.hls.currentLevel=o?vars.length-1-q:-1;return}
        p.innerHTML='';p.src=o?o.u:src;p.load();p.play();
      };
      b.onmouseover=function(){select(k)};btns.push(b);bar.insertBefore(b,timeEl);
    };x.send();
  }else if(!hls){
    var hd=new XMLHttpRequest();hd.open('HEAD',src);hd.onload=function(){if(hd.status===200)size=+hd.getResponseHeader('Content-Length')||0};hd.send();
  }
  p.addEventListener('timeupdate',function(){
    if(!meter)return;var t=p.currentTime,step=t-last;last=t;if(step<0||step>2)step=0;
    var rate=0,o=vars[q];
    if(!o&&vars.length)o=vars.filter(function(a){return a.h&&a.h===p.videoHeight})[0]||vars[0];
    if(o)rate=o.bw/8;else if(size&&isFinite(p.duration)&&p.duration>0)rate=size/p.duration;
    used+=rate*step;
    var real=(p.webkitVideoDecodedByteCount||0)+(p.webkitAudioDecodedByteCount||0),n=used||real;
    info.textContent=n?'مصرف تقریبی: '+mb_(n):'مصرف: نامشخص';
  });
};
css.textContent+='#us{direction:rtl;font-size:28px;margin-top:8px;text-shadow:0 0 8px #000}';
// when a stream fails: show which step the TV cannot do (playlist, quality list, first segment)
var play35=play;
play=function(url,title,type){
  play35(url,title,type);if(!player||!/\.m3u8/i.test(url))return;
  var p=player,done=false,box=el('div','',v);box.id='dg';
  var timer=setInterval(function(){
    if(player!==p)return clearInterval(timer);
    if(done||p.currentTime>0)return;
    if(v.firstChild.textContent.indexOf('پخش نشد')<0)return;
    done=true;clearInterval(timer);test(abs(url));
    if(/^https:/.test(abs(url)))test(abs(url).replace(/^https/,'http'));
  },1000);
  function line(t){if(player===p)el('div',t,box)}
  function get(u,name,binary,next){
    var x=new XMLHttpRequest(),t0=Date.now(),over=false;
    function end(){if(over)return;over=true;var st=x.status;x.onprogress=x.onloadend=null;line(u.split(':')[0]+' '+name+': '+st+' ('+(Date.now()-t0)+'ms)');if(st>=400){var body='';try{body=x.responseText.slice(0,150)}catch(e){}line('server: '+body)}if(next&&(st===200||st===206))next(x.responseText)}
    x.open('GET',u);x.timeout=10000;if(binary){x.setRequestHeader('Range','bytes=0-1000')}x.onloadend=end;x.send();
  }
  function first(text,base){
    var L=text.split('\n');for(var k=0;k<L.length;k++){var t=L[k].trim();if(t&&t.charAt(0)!=='#')return /^https?:/i.test(t)?t:t.charAt(0)==='/'?base.replace(/^(https?:\/\/[^\/]+).*/,'$1')+t:base.replace(/[^\/]*([?#].*)?$/,'')+t}
  }
  function test(u){
    get(u,'playlist',false,function(a){
      var one=first(a,u),codec=/CODECS="([^"]+)"/.exec(a);if(codec)line('codec: '+codec[1]);if(!one)return line('playlist is empty');
      if(a.indexOf('#EXT-X-STREAM-INF')<0)return get(one,'segment',true);
      line(one.slice(0,200));
      get(one,'quality',false,function(b){var seg=first(b,one);if(/#EXT-X-KEY:METHOD=(?!NONE)/.test(b))line('encrypted');if(seg)get(seg,'segment',true)});
    });
  }
};
css.textContent+='#dg{word-break:break-all;right:60px;position:absolute;top:140px;left:60px;direction:ltr;text-align:left;font-size:32px;line-height:1.6;color:#fff}';
// some playlists have a broken line (a tag without '#'): the TV takes it for an address.
// Then play the real quality playlist directly. Healthy playlists are left as they are.
var play37=play;
play=function(url,title,type){
  if(!/\.m3u8/i.test(url))return play37(url,title,type);
  var src=abs(url),x=new XMLHttpRequest();
  message(title+' - در حال اتصال…');var mine=v.firstChild;
  x.open('GET',src);x.timeout=7000;
  x.onloadend=function(){
    if(mine.parentNode!==v||v.style.display!=='block')return;
    var L=x.status===200?x.responseText.split('\n').map(function(l){return l.trim()}):[],broken=false,found=[],info=null;
    L.forEach(function(l){
      if(!l)return;
      if(l.indexOf('#EXT-X-STREAM-INF')===0){info=l;return}
      if(l.charAt(0)==='#')return;
      if(info){var h=/RESOLUTION=\d+x(\d+)/.exec(info),b=/[:,]BANDWIDTH=(\d+)/.exec(info);
        found.push({u:/^https?:/i.test(l)?l:l.charAt(0)==='/'?src.replace(/^(https?:\/\/[^\/]+).*/,'$1')+l:src.replace(/[^\/]*([?#].*)?$/,'')+l,h:h?+h[1]:0,b:b?+b[1]:0});info=null}
      else if(/^EXT/.test(l))broken=true;
    });
    if(broken&&found.length)useHls=true;
    play37(url,title,type);
  };
  x.send();
};
var useHls=false,hlsNow=null;
function hlsPlay(p,url,title,m){
  function say(t){if(player===p){m.textContent=t;m.style.display='block'}}
  p.onerror=null;p.innerHTML='';p.removeAttribute('src');
  say(title+' - در حال اتصال (روش دوم)…');
  function go(){
    if(player!==p)return;if(!window.Hls||!Hls.isSupported())return say('پخش نشد: روش دوم روی این تلویزیون اجرا نمی‌شود');
    if(hlsNow)hlsNow.destroy();
    var h=hlsNow=p.hls=new Hls({enableWorker:false,maxBufferLength:20}),fixed=0;
    h.on(Hls.Events.ERROR,function(e,d){
      if(!d.fatal||player!==p)return;
      if(d.type===Hls.ErrorTypes.MEDIA_ERROR&&fixed++<2)return h.recoverMediaError();
      say('پخش نشد ('+d.details+(d.response&&d.response.code?' '+d.response.code:'')+') '+url.slice(0,90));h.destroy();
    });
    h.on(Hls.Events.MANIFEST_PARSED,function(){var q=p.play();if(q&&q.catch)q.catch(function(){})});
    h.loadSource(url);h.attachMedia(p);
  }
  if(window.Hls)return go();
  var x=new XMLHttpRequest();x.open('GET',BASE+'tv-webos/app/hls.min.js');x.timeout=30000;
  x.onload=function(){if(x.status!==200&&x.status!==0)return say('پخش نشد: فایل hls.min.js در مخزن نیست');el('script',x.responseText,document.head);go()};
  x.onerror=x.ontimeout=function(){say('پخش نشد: فایل پخش دریافت نشد')};x.send();
}
var close38=close;
close=function(){if(hlsNow){hlsNow.destroy();hlsNow=null}close38()};
// sign-in screens laid out like the Android app
function fa(t){return String(t).replace(/[۰-۹]/g,function(c){return c.charCodeAt(0)-1776})}
var AE={invalid_phone:'شماره موبایل معتبر نیست',invalid_email:'ایمیل معتبر نیست',email_taken:'این ایمیل قبلاً ثبت شده',bad_code:'کد درست نیست',code_expired:'مهلت کد تمام شده',code_locked:'تلاش زیاد شد؛ کد تازه بگیرید',device_limit:'تعداد حساب‌های این دستگاه پر شده',wrong:'شماره موبایل یا رمز عبور اشتباه است',bad:'شماره موبایل یا رمز عبور اشتباه است',locked:'حساب موقتاً قفل است',network:'اتصال برقرار نشد'};
function err(o){var k=String(o.status||o.error).toLowerCase();return AE[k]||'انجام نشد: '+k}
function screen(title,intro,fields,okText,done,links,back_){
  form(title,fields,done);
  var box=document.getElementById('q');box.className='auth';
  var sp=box.getElementsByTagName('span');sp[0].textContent=okText;box.removeChild(sp[1]);
  if(intro)box.insertBefore(el('small',intro),dlg.inputs[0]);
  dlg.inputs.forEach(function(n,k){if(/رمز/.test(fields[k][0]))n.type='password'});
  links.forEach(function(l){var a=el('em',l[0],box),x=dlg;var s_=el('span','',a);s_.textContent=l[0];a.textContent='';a.appendChild(s_);s_.onclick=function(){x.done();l[1]()}});
  dlg.done=dlg.close;dlg.close=function(){dlg.done();if(back_)back_();else window.close()};
}
function entered(ph,token){save('nc',ph);save('session',token)}
login=function(){
  screen('آسان نت','با حساب خودت وارد شو. ثبت‌نام فقط از طریق اپ موبایل آسان‌نت انجام می‌شود.',[['شماره موبایل ۰۹…'],['رمز عبور']],'ورود',function(a){
    var d=dlg,ph=fa(a[0]);if(!ph||!a[1])return void(d.msg.textContent='همهٔ کادرها را پر کنید');
    if(!/^09\d{9}$/.test(ph))return void(d.msg.textContent=AE.invalid_phone);
    d.msg.textContent='در حال ورود…';
    rpc('login_user',{p_phone:ph,p_password:a[1]},function(o){if(dlg!==d)return;if(o.status==='ok'){entered(ph,o.token);d.done()}else d.msg.textContent=err(o)});
  },[['رمز عبور را فراموش کرده‌اید؟',function(){recover()}]]);
};
register=function(){
  screen('ثبت‌نام','',[['نام'],['نام خانوادگی'],['شماره موبایل ۰۹…'],['ایمیل'],['رمز عبور (حداقل ۶ کاراکتر)'],['تکرار رمز عبور'],['کد معرف (اختیاری)']],'ثبت‌نام',function(a){
    var d=dlg,ph=fa(a[2]),ref=fa(a[6]).toUpperCase();
    function say(t){d.msg.textContent=t}
    if(!a[0]||!a[1]||!ph||!a[3]||!a[4]||!a[5])return say('همهٔ کادرها را پر کنید');
    if(!/^09\d{9}$/.test(ph))return say(AE.invalid_phone);
    if(!/^\S+@\S+\.\S+$/.test(a[3]))return say(AE.invalid_email);
    if(a[4].length<6)return say('رمز عبور باید حداقل ۶ کاراکتر باشد');
    if(a[4]!==a[5])return say('رمز عبور و تکرار آن یکسان نیستند');
    function send(then){http('POST','/functions/v1/auth-mail',{action:'code',email:a[3],purpose:'register'},function(ok){then(ok)})}
    function start(){say('در حال ارسال کد…');send(function(ok){
      if(dlg!==d)return;if(!ok)return say('کد ارسال نشد');d.done();
      screen('کد تأیید','کد ۶ رقمی به '+a[3]+' فرستاده شد',[['کد تأیید']],'تکمیل ثبت‌نام',function(c){
        var q=dlg,code=fa(c[0]);if(code.length!==6)return void(q.msg.textContent='کد ۶ رقمی را وارد کنید');
        rpc('register_user',{p_first_name:a[0],p_last_name:a[1],p_phone:ph,p_email:a[3],p_code:code,p_password:a[4],p_photo_url:'',p_device_id:owner()},function(o){
          if(dlg!==q)return;if(String(o.status).toLowerCase()!=='ok')return void(q.msg.textContent=err(o));
          entered(ph,o.token);if(ref)rpc('apply_referral_v2',{p_token:owner(),p_code:ref},function(){});q.done();
        });
      },[],login);
      var q2=dlg,again=el('span','ارسال دوبارهٔ کد',document.getElementById('q'));
      again.onclick=function(){q2.msg.textContent='در حال ارسال کد…';send(function(ok){q2.msg.textContent=ok?'کد دوباره ارسال شد':'کد ارسال نشد'})};
    })}
    if(!ref)return start();
    rpc('check_referral_code',{p_code:ref},function(o){if(dlg!==d)return;if(o===true||o==='true')start();else say('کد معرف درست نیست')});
  },[['قبلاً ثبت‌نام کرده‌ای؟ ورود',function(){login()}]],login);
};
recover=function(){
  screen('بازیابی رمز عبور','ایمیلی که موقع ثبت‌نام وارد کردی را بنویس؛ یک کد ۶ رقمی می‌فرستیم',[['ایمیل']],'ارسال کد',function(a){
    var d=dlg;d.msg.textContent='در حال ارسال کد…';
    http('POST','/functions/v1/auth-mail',{action:'code',email:a[0],purpose:'reset'},function(ok){
      if(dlg!==d)return;if(!ok)return void(d.msg.textContent='کد ارسال نشد');d.done();
      screen('رمز جدید','',[['کد ایمیل'],['رمز عبور جدید'],['تکرار رمز عبور']],'تغییر رمز',function(c){
        var q=dlg;if(c[1].length<6||c[1]!==c[2])return void(q.msg.textContent='رمز حداقل ۶ کاراکتر و هر دو یکسان باشند');
        rpc('reset_password_by_email',{p_email:a[0],p_code:fa(c[0]),p_new_password:c[1]},function(o){if(dlg!==q)return;if(o.status!=='ok')return void(q.msg.textContent=err(o));q.done();login()});
      },[],login);
    });
  },[['به ایمیل دسترسی ندارم',function(){askAdmin()}]],login);
};
function askAdmin(){
  screen('درخواست از ادمین','ادمین بعد از بررسی، یک رمز موقت به تو می‌دهد',[['شماره موبایل'],['نام (اختیاری)'],['توضیح (اختیاری)']],'ارسال درخواست',function(a){
    var d=dlg;http('POST','/functions/v1/auth-mail',{action:'admin_request',phone:fa(a[0]),name:a[1],note:a[2]},function(ok){if(dlg===d)d.msg.textContent=ok?'درخواست ارسال شد':'ارسال نشد'});
  },[],login);
}
if(!read('session','')){if(dlg)dlg.done();login()}
css.textContent+='#q.auth{background:#F4F5FB;color:#1E1B2E;padding-top:0}#q.auth>div{background:-webkit-linear-gradient(right,#4F46E5,#06B6D4);color:#fff;padding:36px;font-size:52px}#q.auth small{display:block;font-size:30px;color:#6B7280;margin:18px}#q.auth input{display:inline-block;width:760px;margin:12px 20px;font-size:34px;border:3px solid #C7C9E0;border-radius:20px;background:#fff}#q.auth span{background:#4F46E5;color:#fff;cursor:pointer}#q.auth{z-index:6}#q.auth>span{display:block;width:760px;margin:18px auto;padding:14px 0}#q.auth em{display:block;font-style:normal}#q.auth em span{background:none;color:#4F46E5;font-size:32px;margin:0;padding:8px 30px}';
// signed-in user's photo and name in the home header
var me=el('div','',document.body);me.id='me';var meFor='';
document.body.insertBefore(me,v);
setInterval(function(){
  var t=read('session',''),home=t&&stack.length===1&&!dlg&&!web_&&v.style.display!=='block';
  me.style.display=home?'block':'none';
  if(!home||meFor===t)return;meFor=t;me.innerHTML='';
  http('POST','/rest/v1/rpc/my_profile',{p_token:t},function(ok,o){
    if(meFor!==t)return;me.innerHTML='';
    if(ok&&o){
      if(o.photo_url){var im=el('img','',me);im.onerror=function(){me.removeChild(im)};im.src=abs(o.photo_url)}
      el('span',((o.first_name||'')+' '+(o.last_name||'')).trim()||'کاربر آسان‌نت',me);
    }else if(ok){
      // the server does not know this session any more
      var b=el('span','برای دیدن نام و عکس، اینجا بزنید و دوباره وارد شوید',me);b.onclick=function(){save('session','');location.reload()};
    }else{
      el('span','نام کاربر دریافت نشد',me);setTimeout(function(){meFor=''},15000);
    }
  });
  },500);
css.textContent+='#me{z-index:4;cursor:pointer;display:none;position:fixed;left:540px;top:35px;height:90px;direction:rtl;white-space:nowrap;color:#fff;font-size:30px;line-height:90px}#me img{width:90px;height:90px;border-radius:45px;object-fit:cover;vertical-align:top;margin-left:16px;background:#fff}';
// header date is red only on official holidays (Friday or a holiday event), as on Android
function isHoliday(d){
  if(d.getDay()===5)return true;
  if(!events)return false;
  var j=jalali(d).split('/').map(Number),q=hijri(new Date(d.getFullYear(),d.getMonth(),d.getDate()+read('hoff',0),12));
  function on(list_,m,day_,len){return (list_||[]).some(function(x){return x.h&&x.m===m&&(x.d===day_||(x.alt29&&day_===29&&len===29))})}
  return on(events.shamsi,j[1],j[2])||on(events.gregorian,d.getMonth()+1,d.getDate())||(!!q&&on(events.hijri,q.m,q.d,q.len));
}
function paintDate(){dateBox.style.background=isHoliday(new Date())?'#E53935':'transparent'}
(function(){var r=new XMLHttpRequest();r.open('GET',BASE+'app/src/main/assets/calendar_events.json');r.onload=function(){try{events=JSON.parse(r.responseText);paintDate()}catch(e){}};r.send()})();
paintDate();setInterval(paintDate,60000);
var CODE=46;
var PROXY='https://myproxy.asanarz2020.workers.dev/?url=';
var web0=openWeb;
openWeb=function(u,title,local){
  var m=/\/ASANNET-APP\/weather\/\?(?:.*&)?s=([^&#]+)/.exec(u),D=null;
  if(m)try{var b=decodeURIComponent(m[1]).replace(/-/g,'+').replace(/_/g,'/');while(b.length%4)b+='=';D=JSON.parse(decodeURIComponent(escape(atob(b))))}catch(e){}
  if(!D||!D.c)return web0(u,title,local);
  var zoom=1,w=shell('',[['＋ بزرگ',function(){z(.2)}],['－ کوچک',function(){z(-.2)}]]),t=new Date((D.t||Date.now()/1000)*1000);
  w.info.textContent='آب‌وهوای '+(D.p||'شهرهای ایران')+' • '+jalali(t)+' ساعت '+two(t.getHours())+':'+two(t.getMinutes());
  var box=el('div','',w.body);box.id='wx';
  function z(d){zoom=Math.max(.6,Math.min(2.4,zoom+d));box.style.zoom=zoom}
  function kind(c){return c===0?'آفتابی':c<=2?'کمی ابری':c===3?'ابری':c<=48?'مه‌آلود':c<=57?'نم‌نم باران':c<=67?'بارانی':c<=77?'برفی':c<=82?'رگبار':c<=86?'بارش برف':'رعد و برق'}
  D.c.forEach(function(r){
    var row=el('p','',box);el('b',r[0],row);el('span',kind(+r[4]),row);
    el('span','از \u200E'+Math.round(r[2])+'° تا \u200E'+Math.round(r[3])+'°',row);el('strong','\u200E'+Math.round(r[1])+'°',row);
  });
};
css.textContent+='#wx{width:1300px;margin:16px auto}#w #wx p{display:-webkit-flex;display:flex;height:84px;line-height:84px;margin:10px 0;padding:0 34px;background:#fff;color:#1E1B2E;border-radius:18px;font-size:36px}#wx p>*{-webkit-flex:1;flex:1}#w #wx span{display:block;margin:0;padding:0;background:none;line-height:84px}#wx strong{color:#4F46E5;font-size:48px}';
var pdf0=openPdf;
openPdf=function(u,title){
  pdf0(u,title);
};
css.textContent+='#mb i{display:block;width:56px;height:8px;margin:11px auto;background:#fff;border-radius:4px}';
/* ارسال از گوشی + کپی/پیست */
var toast_=el('div','',document.body);toast_.id='ts';
function toast(t){toast_.textContent=t;toast_.style.display='block';clearTimeout(toast.t);toast.t=setTimeout(function(){toast_.style.display='none'},2500)}
function copyText(t){if(!t)return toast('چیزی برای کپی نیست');save('clip',t);toast('کپی شد')}
function channel(fresh){
  var c=read('ch','');
  if(!c||fresh){var a=new Uint8Array(16);window.crypto.getRandomValues(a);c=Array.prototype.map.call(a,function(x){return (x<16?'0':'')+x.toString(16)}).join('');save('ch',c);save('chat',0)}
  return c;
}
function toPhone(t){
  if(!t)return toast('چیزی برای ارسال نیست');
  http('POST','/rest/v1/rpc/tv_send',{p_ch:channel(),p_dir:'ph',p_kind:'text',p_name:'',p_body:t},function(ok){toast(ok?'به گوشی فرستاده شد':'ارسال نشد')});
}
function inBrowser(u){
  if(!window.PalmServiceBridge)return toast('باز کردن مرورگر ممکن نشد');
  var b=inBrowser.b=new PalmServiceBridge();
  b.onservicecallback=function(r){try{if(!JSON.parse(r).returnValue)toast('مرورگر باز نشد')}catch(e){toast('مرورگر باز نشد')}};
  b.call('luna://com.webos.applicationManager/launch',JSON.stringify({id:'com.webos.app.browser',params:{target:u}}));
}
var curUrl='',web20=openWeb,pdf20=openPdf,shell0=shell;
openWeb=function(u,title,local){curUrl=u;return web20(u,title,local)};
openPdf=function(u,title){curUrl=u;return pdf20(u,title)};
shell=function(title,buttons){
  var link=/^https?:/.test(curUrl)?curUrl:'';curUrl='';
  if(link)buttons=buttons.concat([['کپی لینک',function(){copyText(link)}],['ارسال به گوشی',function(){toPhone(link)}],['مرورگر TV',function(){inBrowser(link)}]]);
  return shell0(title,buttons);
};
var inbox=[],lastId=0,polling=false,onMsg=null;
function pull(){
  if(polling||!read('session','')||!(onMsg||read('paired',0)))return;polling=true;
  var ch=channel();
  http('POST','/rest/v1/rpc/tv_fetch',{p_ch:ch,p_dir:'tv',p_after:lastId},function(ok,a){
    polling=false;if(!ok||!a||!a.length||ch!==channel())return;
    var fresh=0;
    a.forEach(function(m){lastId=m.id;if(m.id>read('chat',0)){save('chat',m.id);fresh++;if(!read('paired',0))save('paired',1)}if(m.kind!=='hello')inbox.push(m)});
    inbox=inbox.slice(-10);
    if(onMsg)onMsg(fresh);else if(fresh&&inbox.length)toast('پیام جدید از گوشی (منو ← ارتباط با گوشی)');
  });
}
setInterval(pull,4000);
function transfer(){
  var at=inbox.length-1,showQr=!read('paired',0),inp,
  w=shell('ارتباط با گوشی',[['نوشتن',function(){inp.focus()}],['جای‌گذاری',function(){inp.value+=read('clip','')}],['ارسال',send],['قبلی',function(){move(-1)}],['بعدی',function(){move(1)}],['کپی',function(){var m=inbox[at];if(m&&m.kind!=='file')copyText(m.body);else toast('متنی انتخاب نشده')}],['باز کردن',open_],['مرورگر TV',function(){var m=inbox[at],u=m&&m.kind!=='file'&&/https?:\/\/\S+/.exec(m.body);if(u)inBrowser(u[0]);else toast('لینکی انتخاب نشده')}],['QR',function(){showQr=!showQr;paintQr()}],['کد جدید',function(){channel(true);save('paired',0);inbox=[];lastId=0;closeWeb();transfer()}]]);
  inp=el('input','',w.body);inp.id='ti';inp.placeholder='متن را اینجا بنویس';
  inp.onkeydown=function(ev){var k=ev.keyCode;if(k===461)return;ev.stopPropagation();if(k===13){ev.preventDefault();send();inp.blur()}if(k===38||k===40)inp.blur()};
  var qr=el('div','',w.body);qr.id='qr';var view=el('div','',w.body);view.id='tr';
  var s=document.createElement('script');s.src='https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js';
  function draw(){if(web_===w&&!qr.firstChild)new QRCode(qr,{text:PAGES+'tv-webos/send.html#c='+channel(),width:360,height:360})}
  function paintQr(){qr.style.display=showQr?'block':'none';if(!showQr)return;if(window.QRCode)draw();else{s.onload=draw;s.onerror=function(){toast('ساخت کد QR نشد')};document.body.appendChild(s)}}
  function send(){var t=inp.value.trim();if(!t)return toast('اول متن را بنویس');toPhone(t);inp.value=''}
  function move(d){if(inbox.length){at=Math.max(0,Math.min(inbox.length-1,at+d));show()}}
  function type(m){return (/^data:([^;,]*)/.exec(m.body)||[])[1]||''}
  function show(){
    var m=inbox[at];if(!m){view.textContent=showQr?'با دوربین گوشی کد را اسکن کن. فقط بار اول لازم است.':'به گوشی وصل است. هنوز پیامی نیامده.';return}
    view.innerHTML='';el('b',(at+1)+' از '+inbox.length+(m.name?' • '+m.name:''),view);
    if(m.kind!=='file')return el('div',m.body,view);
    var t=type(m),tag=/^image/.test(t)?'img':/^video/.test(t)?'video':/^audio/.test(t)?'audio':'';
    if(tag){var e=el(tag,'',view);e.src=m.body;if(tag!=='img'){e.controls=true;e.autoplay=true}}
    else el('div',t==='application/pdf'?'برای دیدن، «باز کردن» را بزن':'این نوع فایل روی تلویزیون نمایش داده نمی‌شود',view);
  }
  function open_(){
    var m=inbox[at];if(!m)return;
    var u=/https?:\/\/\S+/.exec(m.kind==='file'?'':m.body);
    if(u)return openWeb(u[0],u[0]);
    if(m.kind==='file'&&type(m)==='application/pdf'){
      var b=atob(m.body.split(',')[1]),a=new Uint8Array(b.length),i;for(i=0;i<b.length;i++)a[i]=b.charCodeAt(i);
      return openPdf(URL.createObjectURL(new Blob([a],{type:'application/pdf'})),m.name);
    }
    toast('چیزی برای باز کردن نیست');
  }
  onMsg=function(fresh){
    if(web_!==w){onMsg=null;return}
    if(fresh&&showQr){showQr=false;paintQr()}
    at=inbox.length-1;show();
  };
  var watch=setInterval(function(){if(web_!==w){clearInterval(watch);onMsg=null}},1000);
  paintQr();show();pull();
}
var ent20=entries;entries=function(view){var o=ent20(view);if(view.kind==='menu')o=[{title:'ارتباط با گوشی',menu:'transfer',cls:' row'}].concat(o);return o};
var open20=open;open=function(e){if(e&&e.menu==='transfer')return transfer();return open20(e)};
heads=function(){return [mb,dateBox,back].filter(function(b){return b.offsetWidth})};
setInterval(function(){var home=mb.style.display!=='none';dateBox.style.left=home?'160px':'';me.style.left=home?'530px':''},200);
var key20=document.onkeydown;
document.onkeydown=function(ev){
  var k=ev.keyCode;
  if(k===406&&!dlg&&v.style.display!=='block'){ev.preventDefault();return transfer()}
  if((k===403||k===404)&&!dlg){
    var c=list[cur],i=c&&c.item,t=i&&!i.locked?[i.title,i.url].filter(Boolean).join('\n'):'';
    ev.preventDefault();return k===403?copyText(t):toPhone(t);
  }
  key20(ev);
};
css.textContent+='#mb{left:40px!important}#ti{display:block;width:1100px;margin:16px auto;padding:14px;font-size:34px;border:4px solid #4F46E5;border-radius:18px;direction:rtl}#ts{display:none;position:fixed;bottom:60px;left:660px;width:600px;text-align:center;padding:16px;font-size:32px;background:#1E1B2E;color:#fff;border-radius:16px;z-index:20}#qr{width:360px;margin:20px auto;padding:16px;background:#fff}#tr{margin:10px 200px;padding:20px;background:#fff;color:#1E1B2E;border-radius:18px;font-size:32px;text-align:center;white-space:pre-wrap;word-wrap:break-word}#tr img,#tr video{display:block;max-width:100%;max-height:600px;margin:auto}';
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
(function(){
  var d=document.createElement('div');
  var local=!!document.querySelector('script[src="app.js"]');
  d.style.cssText='position:fixed;left:230px;bottom:8px;font-size:24px;color:#6B7280;z-index:9';
  d.textContent='کد 46 - '+(local?'داخلی':'آنلاین')+(window.ASN_ERR?' - خطا: '+window.ASN_ERR:'');
  document.body.appendChild(d);
})();
