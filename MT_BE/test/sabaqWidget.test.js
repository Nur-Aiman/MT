const {test} = require('node:test')
const assert = require('node:assert/strict')
const {createSabaqWidgetHandler,selectAyahs}=require('../services/sabaqWidget')
const token='a'.repeat(64)
const page=Array.from({length:7},(_,i)=>({surah:{number:i<2?1:2,englishName:i<2?'Al-Fatihah':'Al-Baqarah'},numberInSurah:i<2?i+1:i-1,text:'بِسْمِ اللَّهِ'}))
const row={chapter_number:2,chapter_name:'Al-Baqarah',page:2,section:'3,5'}
function harness(rows=[row],env={SABAQ_WIDGET_TOKEN:token,SABAQ_WIDGET_USER_ID:'7'}){
  const state={queries:[],calls:[],status:200}
  const handler=createSabaqWidgetHandler({env,pool:{query:async (...args)=>{state.queries.push(args);return {rows}}},axios:{get:async(...args)=>{state.calls.push(args);return{data:{data:{ayahs:page}}}}}})
  const res={set:(k,v)=>{state[k]=v;return res},status:s=>{state.status=s;return res},json:j=>{state.body=j;return res}}
  return {state,run:(auth)=>handler({headers:{authorization:auth,'x-user-id':'999'},query:{user_id:999}},res)}
}
test('unauthenticated / wrong token never reads DB',async()=>{for(const auth of [undefined,'Bearer '+('b'.repeat(64))]){const h=harness();await h.run(auth);assert.equal(h.state.status,401);assert.equal(h.state.queries.length,0)}})
test('misconfigured endpoint disabled',async()=>{const h=harness([row],{});await h.run('Bearer '+token);assert.equal(h.state.status,503);assert.equal(h.state.queries.length,0)})
test('authenticated request is scoped to configured user, returns Arabic only for saved chapter',async()=>{const h=harness();await h.run('Bearer '+token);assert.equal(h.state.status,200);assert.deepEqual(h.state.queries[0][1],[7]);assert.match(h.state.queries[0][0],/^SELECT /);assert.equal(h.state['Cache-Control'],'no-store');assert.equal(h.state.body.sabaq.chapterNumber,2);assert.ok(h.state.body.sabaq.ayahs.every(a=>a.text==='بِسْمِ اللَّهِ'));assert.equal(h.state.calls[0][0],'https://api.alquran.cloud/v1/page/2/quran-uthmani')})
test('no row yields empty target without fetching Quran',async()=>{const h=harness([]);await h.run('Bearer '+token);assert.deepEqual(h.state.body,{sabaq:null});assert.equal(h.state.calls.length,0)})
test('invalid page is rejected before upstream fetch',async()=>{const h=harness([{...row,page:605}]);await h.run('Bearer '+token);assert.equal(h.state.status,422);assert.equal(h.state.calls.length,0)})
test('single ayah page and wrong chapter',()=>{assert.equal(selectAyahs({chapter_number:1,page:1,section:1},[page[0]]).ayahs.length,1);assert.throws(()=>selectAyahs({chapter_number:3,page:1,section:1},page))})

test('multi-section range follows React balanced page division',()=>{
  const full = Array.from({length:10},(_,i)=>({surah:{number:2,englishName:'Al-Baqarah'},numberInSurah:i+20,text:'الله'}))
  assert.deepEqual(selectAyahs({...row,section:'2,4'},full).ayahs.map(a=>a.number),[22,23,24,25,26,27])
  assert.deepEqual(selectAyahs({...row,section:'1'},full).ayahs.map(a=>a.number),[20,21])
})
test('upstream failure returns generic error without exposing token or details',async()=>{
 const h=harness([{...row,chapter_number:114}])
 await h.run('Bearer '+token)
 assert.equal(h.state.status,502)
 assert.deepEqual(h.state.body,{error:'Unable to load Sabaq'})
})
