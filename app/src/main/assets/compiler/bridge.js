'use strict';
(async () => {
 let worker;
 try {
  worker = new Worker('tex-worker.js');
  const receive = (accept) => new Promise((resolve,reject) => {
   worker.onmessage = e => { if (accept(e.data)) resolve(e.data); };
   worker.onerror = e => reject(new Error(e.message || 'Compiler worker failed'));
  });
  const ready = await receive(d => d.result !== undefined);
  if(ready.result !== 'ok') throw new Error('Engine initialization failed');
  async function sendChecked(message, transfers=[]){
   const response=receive(d=>d.cmd===message.cmd);
   worker.postMessage(message,transfers);
   const result=await response;
   if(result.result!=='ok')throw new Error('Compiler cannot load '+message.url);
  }
  worker.postMessage({cmd:'settexliveurl',url:location.origin+'/compiler/texlive/'});
  const job = JSON.parse(LeafCompiler.job());
  const dirs = new Set();
  const known=new Set(job.files.map(f=>f.path));
  const conversionNotes=[];
  let generatedBytes=0;
  let gsWasm;
  const convertEps=async(bytes)=>{
   if(!gsWasm){
    const response=await fetch(new URL('gs-core.wasm',location.href));
    if(!response.ok)throw new Error('Ghostscript WASM HTTP '+response.status);
    gsWasm=await response.arrayBuffer();
    if(gsWasm.byteLength<8||new Uint8Array(gsWasm)[0]!==0)throw new Error('Invalid Ghostscript WASM asset');
   }
   return new Promise((resolve,reject)=>{
   const gs=new Worker('eps-worker.js');
   const stop=()=>{clearTimeout(timer);gs.terminate();};
   const timer=setTimeout(()=>{stop();reject(new Error('EPS conversion timed out'));},30000);
   gs.onmessage=e=>{stop();if(e.data.ok)resolve(new Uint8Array(e.data.pdf));else reject(new Error(e.data.error));};
   gs.onerror=e=>{stop();reject(new Error(e.message||'EPS converter failed'));};
   gs.postMessage({eps:bytes,wasm:gsWasm});
   });
  };
  for(let i=0;i<job.files.length;i++){
   const f=job.files[i]; let dir='';
   for(const part of f.path.split('/').slice(0,-1)){
    dir=dir?dir+'/'+part:part;
    if(!dirs.has(dir)){await sendChecked({cmd:'mkdir',url:dir});dirs.add(dir);}
   }
   const bytes=new Uint8Array(f.size);
   for(let offset=0;offset<f.size;offset+=65536){
    const s=atob(LeafCompiler.read(i,offset));
    if(s.length!==Math.min(65536,f.size-offset))throw new Error('Source changed or unreadable: '+f.path);
    for(let j=0;j<s.length;j++)bytes[offset+j]=s.charCodeAt(j);
   }
   if(/\.eps$/i.test(f.path)){
    const stem=f.path.slice(0,-4);
    const target=stem+'-eps-converted-to.pdf';
    const alias=stem+'.pdf';
    const sibling=job.files.some(other=>other.path!==f.path&&['.pdf','.png','.jpg','.jpeg','.mps','.jbig2','.jb2'].some(ext=>other.path.toLowerCase()===stem.toLowerCase()+ext));
    if(!known.has(target)){
     try{
      const converted=await convertEps(bytes);
      generatedBytes+=converted.length;
      if(generatedBytes>64*1024*1024)throw new Error('Generated figures exceed 64 MB');
      if(!sibling&&!known.has(alias)){
       generatedBytes+=converted.length;
       if(generatedBytes>64*1024*1024)throw new Error('Generated figures exceed 64 MB');
       const copy=converted.slice();await sendChecked({cmd:'writefile',url:alias,src:copy},[copy.buffer]);known.add(alias);
      }
      await sendChecked({cmd:'writefile',url:target,src:converted},[converted.buffer]);known.add(target);
      conversionNotes.push('Converted '+f.path+' -> '+target);
     }catch(e){conversionNotes.push('EPS conversion failed for '+f.path+': '+String(e));}
    }
   }
   await sendChecked({cmd:'writefile',url:f.path,src:bytes},[bytes.buffer]);
  }
  worker.postMessage({cmd:'setmainfile',url:job.main});
  let result, completedPass=0;
  for(let pass=0;pass<3;pass++){
   const pending=receive(d=>d.cmd==='compile');
   worker.postMessage({cmd:'compilelatex'});
   result=await pending;
   completedPass=pass+1;
   if(result.result!=='ok'||!result.pdf)break;
  }
  const output=String(result.log||'');
  const diskLog=String(result.leafFileLog||'');
  const needsBiber=/Please\s+\(re\)run\s+Biber|Please\s+run\s+Biber/i.test(output+'\n'+diskLog);
  const failed=result.result!=='ok'||!result.pdf||needsBiber;
  const header='Leaf compiler: '+(failed?'FAILED':'SUCCESS')+' | pass '+completedPass+'/3 | engine status '+String(result.status)+'\nMain: '+job.main+'\nEPS conversions: '+conversionNotes.length+'\n';
  const notes=conversionNotes.join('\n').slice(-20000);
  const outputTail=output.length>80000?'[Earlier compiler output omitted]\n'+output.slice(-80000):output;
  const log=header+(needsBiber?'This document requires Biber. Leaf currently supports BibTeX only; the bibliography is not complete. Use a matching pre-generated Biber .bbl if available, or a compatible BibTeX backend if your style permits. The previous PDF is retained.\n\n':'')+(notes?notes+'\n\n':'')+outputTail+(diskLog?'\n\n--- TeX .log file (tail) ---\n'+diskLog.slice(-40000):'');
  if(failed){LeafCompiler.finish(false,log);return;}
  const pdf=new Uint8Array(result.pdf);
  if(pdf.length>64*1024*1024)throw new Error('PDF exceeds 64 MB');
  for(let offset=0;offset<pdf.length;offset+=32768){
   const chunk=pdf.subarray(offset,offset+32768);
   let s='';for(const b of chunk)s+=String.fromCharCode(b);
   if(!LeafCompiler.append(btoa(s)))throw new Error('Cannot write PDF');
  }
  LeafCompiler.finish(true,log);
 }catch(e){LeafCompiler.finish(false,String(e).slice(-120000));}
 finally{if(worker)worker.terminate();}
})();
