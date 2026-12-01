'use strict';
// Separate single-use worker. No project filesystem, networking or shell commands.
importScripts('gs-core.js');
self.onmessage=async({data})=>{
 let logs=[];
 const log=m=>{logs.push(String(m));if(logs.length>40)logs.shift();};
 try{
  const core=await createGhostscriptCore({locateFile:name=>new URL(name,self.location.href).href,print:log,printErr:log});
  core.FS.writeFile('/input.eps',new Uint8Array(data));
  let code=0;
  try{const n=core.callMain(['-dSAFER','-dBATCH','-dNOPAUSE','-dEPSCrop','-sDEVICE=pdfwrite','-dCompatibilityLevel=1.5','-sOutputFile=/output.pdf','/input.eps']);if(typeof n==='number')code=n;}
  catch(e){if(typeof e.status==='number')code=e.status;else throw e;}
  if(code!==0)throw new Error('Ghostscript exit '+code);
  const bytes=core.FS.readFile('/output.pdf');
  if(bytes.length<5||String.fromCharCode(...bytes.subarray(0,5))!=='%PDF-'||bytes.length>32*1024*1024)throw new Error('Invalid or oversized EPS conversion result');
  const output=bytes.slice().buffer;self.postMessage({ok:true,pdf:output},[output]);
 }catch(e){self.postMessage({ok:false,error:String(e)+'\n'+logs.join('\n')});}
};
