import { readFileSync } from "node:fs"
import { chromium } from "playwright"
const read = f => JSON.parse(readFileSync("../docs/"+f+".json","utf8"))
const median = a => a.sort((x,y)=>x-y)[1]
const load = read("verification7/sustained").slice(0,2)
const scan = [8,9].map(v=>read("evidence/release"+v+"/result").measurements.find(m=>m.label==="reconcile").median_ms)
const probe = n => ["on","off"].map(flag=>median(read("verification7/"+n).filter(r=>r[0]===flag).map(r=>r[1])))
function chart(title, labels, data, unit){
  const rows = data.map((value,i)=>`<div><span>${labels[i]}</span><b style="width:${value/Math.max(...data)*52}%;background:${i?"#16988a":"#5266ab"}"></b><strong>${value.toFixed(2)}</strong></div>`)
  return `<article><h2>${title}</h2><small>${unit}</small>${rows.join("")}</article>`
}
const pageHtml=`<style>
body{background:#f0f4fa;padding:34px 44px;color:#112f48;font:17px system-ui}
main{display:grid;grid-template-columns:1fr 1fr;gap:18px}
h1{font-size:38px;margin:10px 0 28px;letter-spacing:-1px}
h2{font-size:22px;margin:0 0 4px}
article{background:white;padding:22px 26px 28px;border:1px solid #dce3ec;border-radius:16px}
div{margin-top:22px;display:flex;align-items:center;gap:12px;font-variant-numeric:tabular-nums}
b{height:18px;border-radius:3px}span{width:116px}small{font-size:16px;color:#475d74}header{font-weight:700;letter-spacing:2px;color:#096957}
</style><header>SENDLY CORE &nbsp; / &nbsp; LOCAL SIMULATION &nbsp; / &nbsp; 07</header>
<h1>Reconciliation cost depends on the query plan</h1>
<main>${chart("Full scan · 2,516 journals",["V8","V9"],scan,"Median ms · ten scans per version")}
${chart("Four clients · mixed workload",["Shared pair","Separate pairs"],load.map(r=>r.ms.flat().length/r.seconds),"Operations per second · 8,000 requests per stage")}
${[2516,10000].map(n=>chart("Analyzed fixture · "+n.toLocaleString("en-US")+" journals",["JIT enabled","JIT disabled"],probe(n),"Median query ms · three trials per setting")).join("")}</main>
<p>Each panel uses its own scale. PostgreSQL 17.12 · Synthetic data · No production capacity claim.</p>`
const browser=await chromium.launch({executablePath:process.env.CHROMIUM})
try{
 const page=await browser.newPage({viewport:{width:1250,height:675}})
 await page.setContent(pageHtml)
 await page.screenshot({path:"../docs/verification7/comparison.png",fullPage:true})
}finally{await browser.close()}
