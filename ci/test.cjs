'use strict'
const {studioCore,seekAgent,phonePage,buildUI}=require('../studio.cjs')
const assert=require('node:assert/strict')
const C=studioCore()
const fs=require('node:fs')
fs.mkdirSync('build/assets',{recursive:true})
const mobile=phonePage()
fs.writeFileSync('build/assets/index.html',mobile)
for(const doc of [mobile,buildUI('test',false)]){
 const m=doc.match(/<script[^>]*>([\s\S]+)<\/script>/)
 assert.ok(m)
 new Function(m[1])
 const ids=Array.from(doc.matchAll(/ id="([\w-]+)"/g),v=>v[1])
 for(const [,id] of m[1].matchAll(/(?:\$|val|action)\('([a-zA-Z0-9]+)'/g))assert.ok(ids.includes(id),'Missing UI '+id)
 assert.equal(new Set(ids).size,ids.length)
}
C.chain(C.contract)
assert.throws(()=>C.chain(C.contract.slice(1)))
for(const lang of Object.keys(C.markets)){
 for(const tone of ['compare','question']){
  const t=C.draft(lang,C.markets[lang][5],tone).text
  assert.equal(C.clean(t,lang),t)
  const n=C.estimate(t,lang)*48000,cs=C.cues(t.split('\n'),null,lang,n)
  assert.equal(cs.at(-1).end,n/48000)
  assert.equal(cs.map(x=>x.text).join('').replace(/\s/g,''),t.replace(/\s/g,''))
  assert.ok(C.captions(cs,lang,'android').srt.includes('-->'))
 }
}
for(const s of ['[Shot] Test.','Scene three.','00:09 Hello.','https://demo.test','Name #tag.','Voiceover.','Read this slowly.','This is 5.','Hi\u200b.'])assert.throws(()=>C.clean(s,'en'))
for(const s of ['字幕。','第一镜。','【画面】你好。','标题：蛋炒饭。'])assert.throws(()=>C.clean(s,'zh'))
for(let samples=24000;samples<=5760000;samples+=997){
 const n=C.duration(samples)
 assert.equal(n.frames*1600,samples+n.pad)
 assert.ok(n.pad>=0&&n.pad<1600)
}
const pix=new Uint8Array(384*48)
for(let i=0;i<48;i++)pix.fill(i*4,i*384,(i+1)*384)
const shots=C.analyse(pix,0)
assert.equal(C.plan(shots.concat(shots),100).rejected,4)
assert.throws(()=>C.plan(shots,500))
assert.equal(C.plan(shots,156).cuts.reduce((s,c)=>s+c.frames,0),156)
const testService=async(a,b)=>{
 if(a==='connect')return {data:[{id:'deepseek-flash'}]}
 if(b.op==='search')return {results:[{url:'https://www.bilibili.com/video/BV1abc',title:'Test',snippet:'ok'},{url:'https://bilibili.com.evil.com/a',title:'Wrong'},{url:'javascript:test',title:'Wrong'}]}
 assert.equal(b.payload.model,'deepseek-flash')
 return {choices:[{message:{content:JSON.stringify({lines:['Freshly cooked rice.'],title:'Title',shots:['米饭']})}}]}
}
async function run(){
 const api=seekAgent(C,testService)
 await api.connect('test-only')
 const rows=await api.search('food','bilibili.com',0)
 assert.equal(rows.length,1)
 const result=await api.draft({lang:'en',topic:'rice',facts:'test',seconds:10})
 assert.equal(result.text,'Freshly cooked rice.')
 console.log('PASS · mobile and desktop JS, 18 markets, captions, contract, duplicates, timing and mocked DeepSeek')
}
run().catch(e=>{console.error(e);process.exitCode=1})
