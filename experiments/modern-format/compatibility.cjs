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
const hits = new Set();
const packIndex = process.env.LEAF_PACK_INDEX ? JSON.parse(fs.readFileSync(process.env.LEAF_PACK_INDEX,'utf8')) : null;
function resource(candidate) {
 if(packIndex){
  const entry=packIndex.files[candidate];
  if(!entry)return null;
  const file=path.join(path.dirname(process.env.LEAF_PACK_INDEX), 'blobs', entry.sha256);
  if(!fs.existsSync(file))return null;
  const bytes=fs.readFileSync(file);
  if(bytes.length!==entry.size)throw new Error('Wrong resource size: '+candidate);
  return bytes;
 }
 const file=path.join(runtimePath,candidate);
 return fs.existsSync(file)&&fs.statSync(file).isFile()?fs.readFileSync(file):null;
}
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
   const bytes = resource(candidate);
   if (!bytes) continue;
   hits.add(candidate);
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

const cases = [
 ['article-math', '\\documentclass{article}\\usepackage{amsmath,amssymb,mathtools,bm}\\begin{document}\\section{Mathematics}\\[\\boldsymbol{x}\\in\\mathbb{R}^n,\\quad\\lVert x\\rVert^2=\\sum_i x_i^2.\\]\\end{document}'],
 ['report-chapters','\\documentclass{report}\\usepackage{hyperref}\\begin{document}\\tableofcontents\\chapter{Introduction}\\label{ch:intro}See Chapter~\\ref{ch:intro}.\\end{document}'],
 ['amsart-theorems','\\documentclass{amsart}\\usepackage{amsmath,amsthm}\\newtheorem{theorem}{Theorem}\\begin{document}\\title{Example}\\author{A. Author}\\maketitle\\begin{theorem}A test.\\end{theorem}\\end{document}'],
 ['koma-letter','\\documentclass{scrlttr2}\\begin{document}\\begin{letter}{Example Recipient}\\opening{Dear Reader,}Hello.\\closing{Sincerely}\\end{letter}\\end{document}'],
 ['memoir-book','\\documentclass{memoir}\\begin{document}\\chapter{A chapter}\\section{A section}A paragraph.\\end{document}'],
 ['beamer-slides','\\documentclass{beamer}\\usetheme{Madrid}\\begin{document}\\begin{frame}{Test slide}\\begin{itemize}\\item Mathematics $x^2$\\item Text\\end{itemize}\\end{frame}\\end{document}'],
 ['science-tables','\\documentclass{article}\\usepackage{booktabs,array,siunitx,subcaption}\\begin{document}\\begin{tabular}{lS}\\toprule Name&{Value}\\\\\\midrule A&1.25\\\\\\bottomrule\\end{tabular}\\end{document}'],
 ['tikz-pgfplots','\\documentclass{article}\\usepackage{tikz,pgfplots}\\pgfplotsset{compat=1.18}\\begin{document}\\begin{tikzpicture}\\begin{axis}\\addplot coordinates {(0,0) (1,1) (2,4)};\\end{axis}\\end{tikzpicture}\\end{document}'],
 ['text-fonts','\\documentclass{article}\\usepackage[T1]{fontenc}\\usepackage{textcomp}\\begin{document}Text: \\textdegree, \\textmu, \\textcopyright, \\textperthousand. {\\font\\leaf=tcrm1000 at 10pt\\leaf\\char176}\\end{document}'],
 ['multilingual','\\documentclass{article}\\usepackage[T1]{fontenc}\\usepackage[english,french,ngerman]{babel}\\begin{document}\\selectlanguage{french}Bonjour, caf\\\'{e}.\\selectlanguage{ngerman}Gr\\\"{u}\\ss{}e.\\end{document}'],
 ['bibliography','\\documentclass{article}\\usepackage{natbib}\\begin{document}A citation \\citep{leaf}.\\bibliographystyle{plainnat}\\bibliography{leafrefs}\\end{document}'],
 ['algorithms','\\documentclass{article}\\usepackage{algorithm,algorithmic}\\begin{document}\\begin{algorithm}\\caption{Example}\\begin{algorithmic}\\STATE $x\\gets1$\\end{algorithmic}\\end{algorithm}\\end{document}']
];
(async()=>{
 fs.mkdirSync(outPath,{recursive:true});
 const ready=await waitFor(m=>m.result==='ok',()=>vm.runInContext(fs.readFileSync(enginePath,'utf8'),ctx,{filename:enginePath}));
 assert.equal(ready.result,'ok');
 send('settexliveurl',{url:'https://local.invalid/'});
 await write('swiftlatexpdftex.fmt',fs.readFileSync(siamPath));
 await write('leafrefs.bib',Buffer.from('@article{leaf,author={Author, A.},title={Example},journal={Journal},year={2020}}'));
 const report=[];
 for(const [name,source] of cases.filter(c=>!process.env.LEAF_ONLY_CASE||c[0]===process.env.LEAF_ONLY_CASE)){
  missing.clear();hits.clear();
  try{
   await write(name+'.tex',Buffer.from(source));
   const result=await compile(name+'.tex');
   assert.ok(!/There were undefined references|There were undefined citations|Undefined control sequence/.test(result.log));
   if(name==='text-fonts')assert.ok(result.log.replace(/\r?\n/g,'').includes('sfrm1000.pfb'),'Scalable TS1 font not embedded');
   report.push({name,status:'pass',pdfBytes:result.pdf.byteLength,resources:[...hits].sort(),unresolvedLookups:[...missing].sort()});
   console.log('PASS: '+name);
  }catch(e){
   report.push({name,status:'fail',error:String(e).slice(-4000),resources:[...hits].sort(),unresolvedLookups:[...missing].sort()});
   console.error('FAIL: '+name+' '+String(e).slice(-1500));
  }
 }
 fs.writeFileSync(path.join(outPath,'compatibility.json'),JSON.stringify(report,null,2));
 const passed=report.filter(r=>r.status==='pass').length;
 console.log('Compatibility matrix: '+passed+'/'+report.length+' passed');
 if(!report.length||passed!==report.length)process.exitCode=1;
})().catch(e=>{console.error(e);process.exitCode=1;});
