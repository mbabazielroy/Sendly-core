// Offline rendering only. Read benchmark results without a service credential.
import { chromium } from "playwright"
import { readFileSync } from "node:fs"
const dir = "../docs/evidence/"
const read = path => JSON.parse(readFileSync(dir + path + ".json","utf8"))
const colors = ["#f5bd69","#56e1bf"]
function panel(name,unit,series,ceiling) {
  return '<article><h2>'+name+'</h2><small>'+unit+'</small>'+series.map(([title,value,c]) =>
    '<div><span>'+title+'</span><i style="width:'+value/ceiling*65+'%;background:'+colors[c]+'"></i>'+value.toFixed(1)+'</div>').join('')+'</article>'
}
const cohorts = ["base1","base2","base3","after1","after2","after3"]
function rows(label,field) {
  return cohorts.map((k,i)=>[(i<3?'V8':'V9')+' · '+(i%3+1),read(k+'/result').measurements.find(r=>r.label===label)[field],+(i>=3)])
}
const runs=read("load")
const html=`<style>
*{box-sizing:border-box}body{background:#091629;color:#eef6ff;font:16px system-ui;padding:32px 46px}
h1{font-size:36px;margin:8px 0 28px;letter-spacing:-1px}h2{margin:0 0 5px;font-size:22px}
main{display:grid;grid-template-columns:1fr 1fr;gap:16px}article{border:1px solid #34455d;border-radius:14px;background:#12223a;padding:20px 24px}
div{display:flex;align-items:center;gap:10px;margin-top:12px;font-variant-numeric:tabular-nums}
span{width:90px;color:#bfcee0}small{color:#afc2da;font-size:15px}i{height:11px;border-radius:4px}
b{letter-spacing:2px;color:#56e1bf}p{color:#bfcee0}</style>
<b>SENDLY CORE &nbsp; / &nbsp; SIMULATION ONLY &nbsp; / &nbsp; OFFLINE SNAPSHOT</b>
<h1>Faster reconciliation. Transfer contention remains.</h1><main>`+
panel("Full reconciliation","Median milliseconds · 2,516 journals",rows("reconcile","median_ms"),210)+
panel("Concurrent transfers","Writes per second · four clients, one wallet pair",rows("concurrent transfers","per_second"),115)+
panel("Transfer tail latency","p95 milliseconds · four clients, one wallet pair",rows("concurrent transfers","p95_ms"),80)+
panel("Separate burst probe","Mixed operations per second · amber shared, teal independent",runs.slice(0,6).map(r=>[r.clients+' clients',r.clients*25/r.seconds,+!r.hot]),250)+
'</main><p>PostgreSQL 17.12 &nbsp; / &nbsp; 2 CPU quota &nbsp; / &nbsp; 8 GiB limit &nbsp; / &nbsp; Short laboratory runs. No capacity guarantee.</p>'
const browser=await chromium.launch({executablePath:process.env.CHROMIUM})
try{
 const page=await browser.newPage({viewport:{width:1250,height:850}})
 await page.setContent(html)
 await page.screenshot({path:dir+"dashboard.png",fullPage:true})
}finally{await browser.close()}
