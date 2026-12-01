'use strict';
(async () => {
 let worker;
 try {
  worker = new Worker('swiftlatexpdftex.js');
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
  const convertEps=(bytes)=>new Promise((resolve,reject)=>{
   const gs=new Worker('eps-worker.js');
   const stop=()=>{clearTimeout(timer);gs.terminate();};
   const timer=setTimeout(()=>{stop();reject(new Error('EPS conversion timed out'));},30000);
   gs.onmessage=e=>{stop();if(e.data.ok)resolve(new Uint8Array(e.data.pdf));else reject(new Error(e.data.error));};
   gs.onerror=e=>{stop();reject(new Error(e.message||'EPS converter failed'));};
   gs.postMessage(bytes);
  });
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
    const target=f.path.slice(0,-4)+'-eps-converted-to.pdf';
    if(!known.has(target)){
     try{
      const converted=await convertEps(bytes);
      generatedBytes+=converted.length;
      if(generatedBytes>64*1024*1024)throw new Error('Generated figures exceed 64 MB');
      await sendChecked({cmd:'writefile',url:target,src:converted},[converted.buffer]);
      conversionNotes.push('Converted '+f.path+' -> '+target);
     }catch(e){conversionNotes.push('EPS conversion failed for '+f.path+': '+String(e));}
    }
   }
   await sendChecked({cmd:'writefile',url:f.path,src:bytes},[bytes.buffer]);
  }
  worker.postMessage({cmd:'setmainfile',url:job.main});
  let result;
  for(let pass=0;pass<3;pass++){
   const pending=receive(d=>d.cmd==='compile');
   worker.postMessage({cmd:'compilelatex'});
   result=await pending;
   if(result.result!=='ok'||!result.pdf)break;
  }
  const log=(String(result.log||'')+'\n'+conversionNotes.join('\n')).slice(-120000);
  if(result.result!=='ok'||!result.pdf)throw new Error(log||'Compilation failed');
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
