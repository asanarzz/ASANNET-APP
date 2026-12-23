(function(){
var URL_='https://raw.githubusercontent.com/asanarzz/ASANNET-APP/main/tv-webos/app/app.js';
var done=false;
function local(){var s=document.createElement('script');s.src='app.js';document.body.appendChild(s)}
function fallback(){if(!done){done=true;local()}}
document.getElementById('h').textContent='آسان نت';
var x=new XMLHttpRequest();x.open('GET',URL_+'?t='+Date.now());x.timeout=8000;
x.onload=function(){
  if(x.status!==200||!x.responseText)return fallback();
  done=true;
  try{new Function(x.responseText)()}catch(e){window.ASN_ERR=e.message;local()}
};
x.onerror=x.ontimeout=fallback;x.send();
})();
