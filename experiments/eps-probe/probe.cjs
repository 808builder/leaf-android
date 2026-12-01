// Runs the exact production EPS worker with a real browser and pinned WASM.
const {chromium}=require('playwright');
const fs=require('node:fs');
const path=require('node:path');
const http=require('node:http');
const assert=require('node:assert/strict');
const root=path.resolve('app/src/main/assets/compiler');
const allowed=new Set(['eps-worker.js','gs-core.js','gs-core.wasm']);
const server=http.createServer((req,res)=>{
 const name=req.url.slice(1);
 res.setHeader('Content-Security-Policy',"default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; worker-src 'self'; connect-src 'self'");
 if(name===''){res.setHeader('Content-Type','text/html');res.end('<!doctype html><title>Leaf EPS probe</title>');return;}
 if(!allowed.has(name)){res.writeHead(403);res.end();return;}
 res.setHeader('Content-Type',name.endsWith('.wasm')?'application/wasm':'application/javascript');
 fs.createReadStream(path.join(root,name)).pipe(res);
});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true});
 try{
  const page=await browser.newPage();
  const base='http://127.0.0.1:'+server.address().port;
  await page.route('**/*',route=>route.request().url().startsWith(base+'/')?route.continue():route.abort());
  await page.goto(base);
  const eps='%!PS-Adobe-3.0 EPSF-3.0\n%%BoundingBox: 10 20 110 100\n%%EndComments\n0 0 1 setrgbcolor 10 20 100 80 rectfill\nshowpage\n%%EOF\n';
  const result=await page.evaluate(async(eps)=>{
   const response=await fetch('/gs-core.wasm');
   if(!response.ok)throw new Error('WASM fetch failed');
   const wasm=await response.arrayBuffer();
   const worker=new Worker('/eps-worker.js');
   return new Promise((resolve,reject)=>{
    const stop=()=>{clearTimeout(timer);worker.terminate();};
    const timer=setTimeout(()=>{stop();reject(new Error('Worker timeout'));},30000);
    worker.onerror=e=>{stop();reject(new Error(e.message));};
    worker.onmessage=e=>{stop();if(!e.data.ok)reject(new Error(e.data.error));else resolve(Array.from(new Uint8Array(e.data.pdf)));};
    worker.postMessage({eps:new TextEncoder().encode(eps),wasm});
   });
  },eps);
  const pdf=Buffer.from(result);
  assert.equal(pdf.subarray(0,5).toString(),'%PDF-');
  assert.ok(pdf.length>500);
  fs.mkdirSync('/tmp/leaf-eps-probe',{recursive:true});
  fs.writeFileSync('/tmp/leaf-eps-probe/converted.pdf',pdf);
  console.log('PASS: actual production worker converts EPS with explicit WASM bytes');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>server.close());
