// Test the pinned WASM engine against a newer LaTeX format without shipping it.
// Run in Node, emulating only the worker message and local package requests.
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const [enginePath, runtimePath, siamPath, outPath] = process.argv.slice(2).map(p => path.resolve(p));
if (!enginePath || !runtimePath || !outPath) throw new Error('Missing experiment paths');
const suffixes = {3:['.tfm'],4:['.afm'],6:['.bib'],7:['.bst'],10:['.fmt'],11:['.map'],26:['.tex','.sty','.cls'],32:['.pfb','.pfa'],33:['.vf'],36:['.ttf'],44:['.enc'],47:['.otf']};
const missing = new Set();
const formatOnly = process.env.LEAF_FORMAT_ONLY === '1';
class LocalXHR {
 open(method, url) {this.url = url; this.method = method;}
 send() {
  this.status = 404;
  const match = /\/pdftex\/(\d+)\/([^/]+)$/.exec(this.url);
  if (!match || this.method !== 'GET') return;
  const name = decodeURIComponent(match[2]);
  if (!/^[A-Za-z0-9_.+ -]{1,200}$/.test(name) || name === '.' || name === '..') return;
  const candidates = [name, ...(suffixes[match[1]] || []).filter(s=>!name.endsWith(s)).map(s=>name+s)];
  for (const candidate of candidates) {
   const file = path.join(runtimePath, candidate);
   if (!fs.existsSync(file) || !fs.statSync(file).isFile()) continue;
   const bytes = fs.readFileSync(file);
   this.response = bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
   this.fileid = candidate; this.status = 200; return;
  }
  missing.add(match[1]+'/'+name);
 }
 getResponseHeader(key) {return key.toLowerCase() === 'fileid' ? this.fileid : null;}
}
let waiter;
const sandbox = {require, process, Buffer, __dirname: path.dirname(enginePath), __filename: enginePath,
 console:{log(){},warn:console.warn,error:console.error}, setTimeout, clearTimeout, setInterval, clearInterval,
 WebAssembly, Uint8Array, ArrayBuffer, XMLHttpRequest:LocalXHR,
 module:{exports:{}}, exports:{}, postMessage(message){if(waiter)waiter(message);}};
sandbox.self = sandbox; sandbox.global = sandbox;
const ctx = vm.createContext(sandbox);
function waitFor(predicate, send) {
 return new Promise((resolve,reject)=>{
  const timer=setTimeout(()=>{waiter=null;reject(new Error('Worker timeout'));},120000);
  waiter=m=>{if(predicate(m)){clearTimeout(timer);waiter=null;resolve(m);}};
  try{send();}catch(e){clearTimeout(timer);waiter=null;reject(e);}
 });
}
function send(cmd, args={}) {ctx.onmessage({data:{cmd,...args}});}
async function checked(cmd,args) {
 const result=await waitFor(m=>m.cmd===cmd,()=>send(cmd,args));
 assert.equal(result.result,'ok',cmd+' '+JSON.stringify(args));
}
async function write(name, data) {await checked('writefile',{url:name,src:new Uint8Array(data)});}
async function compile(name,passes=3) {
 send('setmainfile',{url:name});
 let result;
 for(let i=0;i<passes;i++){
  result=await waitFor(m=>m.cmd==='compile',()=>send('compilelatex'));
  fs.writeFileSync(path.join(outPath,name+'.pass'+(i+1)+'.log'),String(result.log||''));
  if(result.result!=='ok')throw new Error('Compilation of '+name+' failed:\n'+String(result.log).slice(-12000));
 }
 assert.ok(result.pdf);fs.writeFileSync(path.join(outPath,name+'.pdf'),Buffer.from(result.pdf));return result;
}
(async()=>{
 fs.mkdirSync(outPath,{recursive:true});
 const ready=await waitFor(m=>m.result==='ok',()=>vm.runInContext(fs.readFileSync(enginePath,'utf8'),ctx,{filename:enginePath}));
 assert.equal(ready.result,'ok');
 send('settexliveurl',{url:'https://local.invalid/'});
 const fmt=await waitFor(m=>m.cmd==='compile',()=>send('compileformat'));
 fs.writeFileSync(path.join(outPath,'format.log'),String(fmt.log||''));
 if(fmt.result!=='ok')throw new Error('New format generation failed:\n'+String(fmt.log).slice(-12000));
 // The upstream compileformat message returns the dumped pdflatex.fmt bytes.
 const bytes=Buffer.from(fmt.pdf);assert.ok(bytes.length>100000,'Format too short');
 fs.writeFileSync(path.join(outPath,'swiftlatexpdftex.fmt'),bytes);
 await write('swiftlatexpdftex.fmt',bytes);
 await write('hook.tex',Buffer.from('\\documentclass{article}\n\\usepackage{amsmath,ntheorem,hyperref}\n\\AddToHook{begindocument}{\\typeout{LEAF-HOOK-OK}}\n\\begin{document}Hook test. $x^2$.\\end{document}\n'));
 const hook=await compile('hook.tex');
 assert.ok(String(hook.log).includes('LEAF-HOOK-OK'),'Hook did not execute');
 console.log('PASS: regenerated kernel supports AddToHook');
 if(formatOnly)return;
 if(!fs.existsSync(siamPath))throw new Error('Official 2025 SIAM fixture unavailable; hook passed, SIAM not verified');
 const cls=fs.readFileSync(siamPath);await write('siamart250211.cls',cls);
 await write('siam-test.tex',Buffer.from('\\documentclass[review]{siamart250211}\n\\title{Leaf compatibility test}\\author{Test Author}\n\\begin{document}\\maketitle\\begin{abstract}A synthetic test.\\end{abstract}\\section{Test}\\begin{equation}\\label{eq:one}x^2=1\\end{equation}\\begin{lemma}\\label{lem:one}A test lemma.\\end{lemma}See \\cref{lem:one} and \\cref{eq:one}.\\end{document}\n'));
 const siam=await compile('siam-test.tex');
 assert.ok(!/There were undefined references|Reference .* undefined|Undefined control sequence/.test(siam.log),'Unresolved SIAM references');
 console.log('PASS: exact SIAM 2025 class compiled');
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>{fs.mkdirSync(outPath,{recursive:true});fs.writeFileSync(path.join(outPath,'missing-lookups.txt'),[...missing].sort().join('\n'));});
