var __ask=window.prompt.bind(window),__str=JSON.stringify,__par=JSON.parse,__q=0;
function __pear(tok,sid,when,info,res,fn){
 function call(op,k,v){return __ask(tok,__str({s:sid,op:op,k:k==null?'':String(k),v:v==null?'':String(v)}))||''}
 function cb(f){var id='c'+(++__q);window[tok][id]=f;return id}
 function getV(k,d){var r=call('get',k);return r===''?d:__par(r)}
 function setV(k,v){if(v===undefined)call('del',k);else call('set',k,__str(v))}
 function delV(k){call('del',k)} function listV(){return __par(call('list')||'[]')}
 function root(){return document.head||document.documentElement}
 function addEl(p,t,a){if(typeof p==='string'){a=t;t=p;p=null}var e=document.createElement(t);for(var k in a||{})k==='textContent'?e.textContent=a[k]:e.setAttribute(k,a[k]);(p||root()).appendChild(e);return e}
 function style(c){return addEl('style',{textContent:c})}
 function open(u){call('open','',new URL(u,location.href).href);return{close:function(){},closed:false}}
 function clip(t){call('clip','',t)} function note(o,t){call('note','',typeof o==='object'?[o.title,o.text].filter(Boolean).join(': '):o)}
 function menu(n,f){var id=cb(f);call('menu',id,n);return id} function unmenu(id){call('unmenu',id)}
 function resT(n){return res[n]} function resU(n){return'data:text/plain;charset=utf-8,'+encodeURIComponent(res[n]||'')}
 function dl(o,n){if(typeof o==='string')o={url:o,name:n};call('dl',o.name||'',new URL(o.url,location.href).href);o.onload&&setTimeout(o.onload,0)}
 function xhr(o){var gone=false,id=cb(function(r){delete window[tok][id];if(gone)return;var e={status:r.status||0,statusText:r.statusText||'',readyState:4,finalUrl:r.finalUrl||o.url,responseHeaders:r.headers||'',context:o.context};
   if(r.error){e.error=r.error;o.onerror&&o.onerror(e);o.onloadend&&o.onloadend(e);return}
   if(r.b64!=null){var b=atob(r.b64),a=new Uint8Array(b.length);for(var i=0;i<b.length;i++)a[i]=b.charCodeAt(i);e.response=o.responseType==='blob'?new Blob([a]):a.buffer}
   else{e.responseText=r.text;e.response=r.text;if(o.responseType==='json')try{e.response=__par(r.text)}catch(_){e.response=null}
    if(o.responseType==='document')e.response=new DOMParser().parseFromString(r.text,'text/html')}
   o.onreadystatechange&&o.onreadystatechange(e);o.onload&&o.onload(e);o.onloadend&&o.onloadend(e)});
  var no=call('xhr',id,__str({url:new URL(o.url,location.href).href,method:o.method||'GET',headers:o.headers||{},data:o.data==null?'':String(o.data),bin:/blob|arraybuffer/.test(o.responseType||'')}));
  if(no)setTimeout(function(){window[tok][id]({error:'GM_xmlhttpRequest is not granted'})},0);return{abort:function(){gone=true;o.onabort&&o.onabort()}}}
 function P(f){return function(){var a=arguments;return new Promise(function(y){y(f.apply(null,a))})}}
 var GM={info:info,getValue:P(getV),setValue:P(setV),deleteValue:P(delV),listValues:P(listV),addStyle:P(style),addElement:P(addEl),openInTab:P(open),setClipboard:P(clip),notification:P(note),registerMenuCommand:P(menu),unregisterMenuCommand:P(unmenu),getResourceText:P(resT),getResourceUrl:P(resU),download:P(dl),
  xmlHttpRequest:function(o){return new Promise(function(y,n){var c=Object.assign({},o);c.onload=function(e){o.onload&&o.onload(e);y(e)};c.onerror=function(e){o.onerror&&o.onerror(e);n(e)};xhr(c)})}};
 function run(){try{fn.call(window,GM,info,window,getV,setV,delV,listV,style,addEl,open,clip,note,menu,unmenu,resT,resU,xhr,dl,console.log.bind(console))}catch(e){console.error('User script "'+info.script.name+'":',e)}}
 if(when==='document-start'||when==='document-body'&&document.body)run();
 else{var go=when==='document-end'||when==='document-body'?run:function(){setTimeout(run,0)};document.readyState==='loading'?document.addEventListener('DOMContentLoaded',go,{once:true}):go()}
}
