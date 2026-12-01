'use strict';
// Retain upstream result/transfer semantics; on failures also read the TeX log
// directly from the in-memory filesystem before the next compile resets it.
const originalPost=self.postMessage.bind(self);
self.postMessage=function(message,transfer){
 if(message&&message.cmd==='compile'&&message.result==='failed'){
  try{
   const source=String(self.mainfile||'main.tex');
   const stem=source.replace(/\.tex$/i,'');
   const candidates=[stem+'.log',stem.split('/').pop()+'.log'];
   for(const candidate of new Set(candidates)){
    try{
     const bytes=FS.readFile('/work/'+candidate);
     const tail=bytes.subarray(Math.max(0,bytes.length-40000));
     message.leafFileLog=new TextDecoder('utf-8').decode(tail);
     break;
    }catch(_){}
   }
  }catch(_){}
 }
 return transfer===undefined?originalPost(message):originalPost(message,transfer);
};
importScripts('swiftlatexpdftex.js');
