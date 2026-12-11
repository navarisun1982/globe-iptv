'use strict';
// Run after: npm install --no-save jsdom fake-indexeddb
// These are DOM/IndexedDB integration checks, not Samsung hardware tests.
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const {JSDOM,VirtualConsole}=require('jsdom');
const {indexedDB,IDBKeyRange}=require('fake-indexeddb');
const ROOT=path.resolve(__dirname,'..');
const html=fs.readFileSync(path.join(ROOT,'app/index.html'),'utf8').replace(/<script[^>]*src=[^>]*><\/script>/g,'');
const virtualConsole=new VirtualConsole();
const errors=[];
virtualConsole.on('jsdomError',error=>{if(!/HTMLMediaElement/.test(error.message))errors.push(error.message);});
const dom=new JSDOM(html,{url:'https://app.test/index.html',runScripts:'outside-only',pretendToBeVisual:true,virtualConsole});
const w=dom.window;
const $=s=>w.document.querySelector(s);
const all=s=>Array.from(w.document.querySelectorAll(s));
const click=s=>{const b=$(s);assert.ok(b,'Missing clickable element: '+s);b.click();};
const fill=(s,value)=>{$(s).value=value;};
const submit=s=>$(s).dispatchEvent(new w.Event('submit',{bubbles:true,cancelable:true}));
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function until(fn,label){for(let i=0;i<400;i++){if(fn())return;await delay(10);}throw Error('Timed out: '+label);}
w.indexedDB=indexedDB;w.IDBKeyRange=IDBKeyRange;w.AbortController=AbortController;w.TextDecoder=TextDecoder;
w.HTMLElement.prototype.scrollIntoView=function(){};
w.HTMLMediaElement.prototype.load=function(){};
w.HTMLMediaElement.prototype.pause=function(){};
const nativeFixture=fs.readFileSync(path.join(__dirname,'browser_test.py'),'utf8').match(/NATIVE = r"""([\s\S]*?)"""/)[1];
w.eval(nativeFixture);
const movie={id:101,title:'Integration Movie',media_type:'movie',release_date:'2026-06-01',vote_average:7.4,overview:'Integration fixture'};
const series={id:202,name:'Integration Series',media_type:'tv',first_air_date:'2026-05-01',vote_average:8.1};
const providers={providers:[{id:'fixture',name:'Fixture source',enabled:true,supports:['movie','series'],baseUrl:'https://source.test',search:{urlTemplate:'{baseUrl}/lookup?id={imdbId}'},extract:{mode:'json_api',streamSelector:'streams'}},{id:'android',name:'Android fixture',enabled:true,supports:['movie','series'],baseUrl:'https://android.test',search:{},extract:{mode:'webview_sniffer'}}]};
const requestLog=[];
w.fetch=async function(url,options={}){url=String(url);requestLog.push({method:options.method||'GET',url});let result={};
  if(url.includes('raw.githubusercontent.com'))result=providers;
  else if(/\/(trending|discover|search)\//.test(url))result={results:[movie,series]};
  else if(url.includes('/movie/101'))result={...movie,imdb_id:'tt0101',credits:{cast:[]},genres:[]};
  else if(url.includes('/tv/202/season/1'))result={episodes:[{episode_number:1,name:'Episode One',air_date:'2026-01-01'},{episode_number:2,name:'Episode Two',air_date:'2026-01-02'}]};
  else if(url.includes('/tv/202'))result={...series,external_ids:{imdb_id:'tt0202'},seasons:[{season_number:1,name:'Season 1',episode_count:2}]};
  else if(url.includes('source.test'))result={streams:[{name:'Source A',url:'https://video.test/a.m3u8'},{name:'Source B',url:'https://video.test/b.mp4'}]};
  else if(url.includes('/auth/login'))result={token:'fixture-token',user:{username:'fixture',displayName:'Fixture'}};
  else if(url.includes('/api/sync/state')){assert.equal(options.method||'GET','GET');result={state:{favorites:[{favKey:'d:tmdb_movie_303',discoveryId:'tmdb_movie_303',isDiscovery:true,title:'Cloud fixture',contentType:'MOVIE',addedAt:123}]}};}
  else if(url.includes('playlist.test/base'))return new Response('#EXTM3U\n#EXTINF:-1 group-title="Arabic",قناة الأخبار\nhttps://video.test/channel.m3u8\n#EXTINF:-1 group-title="Movies",A local movie\nhttps://video.test/film.mp4\n');
  else if(url.includes('playlist.test/fail'))return new Response('#EXTM3U\n'+Array.from({length:450},(_,i)=>'#EXTINF:-1,Changed '+i+'\nhttps://video.test/changed/'+i+'.m3u8\n').join('')+'#EXT-X-TARGETDURATION:10\n');
  else return new Response('Missing fixture',{status:404});
  return new Response(JSON.stringify(result),{headers:{'Content-Type':'application/json'}});
};
for(const file of ['core.js','database.js','player.js','app.js'])w.eval(fs.readFileSync(path.join(ROOT,'app',file),'utf8'));

(async()=>{
  const checks=[];
  await until(()=>all('.card').length===2,'home catalog');
  assert.equal(w.document.documentElement.dir,'rtl');
  assert.equal(w.GlobeApp.getState().providers,2);
  checks.push('Arabic home, API-shaped catalog and provider initialization');

  click('.card');await until(()=>$('[data-action="favorite"]'),'movie details');
  click('[data-action="favorite"]');click('[data-action="play"]');
  await until(()=>all('[data-action="source"]').length===2,'source search');
  assert.match($('#source-notes').textContent,/Android WebView/);
  click('[data-action="source"]');await until(()=>w.nativeMock.state==='PLAYING','native prepare');
  assert.ok(w.document.body.classList.contains('playing'));
  w.nativeMock.listener.oncurrentplaytime(15000);
  click('[data-action="pause"]');assert.equal(w.nativeMock.state,'PAUSED');
  click('[data-action="pause"]');click('[data-action="seek-forward"]');
  click('[data-action="tracks"][data-type="TEXT"]');click('[data-action="track"][data-index="1"]');
  click('[data-action="stop"]');
  let saved=JSON.parse(w.localStorage.getItem('globe.samsung.state'));
  assert.equal(saved.resume.tmdb_movie_101.position,25000);
  assert.ok(saved.favorites.tmdb_movie_101);
  assert.ok(w.nativeTrace.some(x=>x[0]==='track'&&x[1]==='TEXT'&&x[2]===1));
  assert.ok(w.nativeTrace.some(x=>x[0]==='rect'&&x[3]===1920&&x[4]===1080));
  checks.push('Source search, explicit Android-only failure and native playback lifecycle (mock API)');
  checks.push('Favorite and resume data saved; seek and subtitle commands sent');

  await w.GlobeApp.navigate('library');click('[data-action="add-playlist"]');fill('#playlist-name','Fixture list');fill('#playlist-url','https://playlist.test/base');submit('[data-form="add-playlist"]');
  await until(()=>$('[data-form="library"]')&&all('.card').length===2,'playlist import');
  fill('#library-query','الأخبار');submit('[data-form="library"]');
  await until(()=>all('.card').length===1,'Arabic playlist search');assert.equal($('.card-title').textContent,'قناة الأخبار');
  const old=(await w.GlobeDB.playlists())[0];let failed=false;
  try{await w.GlobeDB.importURL('https://playlist.test/fail','Changed',old);}catch(e){failed=e.message==='HLS_MANIFEST';}
  assert.ok(failed);const lists=await w.GlobeDB.playlists();assert.equal(lists[0].name,'Fixture list');assert.equal(lists[0].count,2);const after=await w.GlobeDB.query({limit:1000});assert.equal(after.items.length,2);assert.ok(after.items.some(i=>i.title==='قناة الأخبار'));
  checks.push('M3U import, Arabic library search and rollback after 450 staged refresh records');

  await w.GlobeApp.navigate('series');all('.card')[1].click();
  await until(()=>$('[data-action="seasons"]'),'series detail');click('[data-action="seasons"]');click('[data-action="episodes"]');
  await until(()=>all('.episode').length===2,'episodes');click('.episode');await until(()=>$('[data-action="source"]'),'episode sources');click('[data-action="source"]');
  await until(()=>w.nativeMock.state==='PLAYING','episode prepare');w.nativeMock.listener.onstreamcompleted();
  await until(()=>$('[data-action="source"]'),'next episode sources');assert.match($('.modal h2').textContent,/1\/2/);click('[data-action="close"]');
  checks.push('Season and episode selection; completed episode opens the next episode');

  await w.GlobeApp.navigate('settings');fill('#account-name','fixture');fill('#account-password','fixture-password');submit('[data-form="login"]');
  await until(()=>$('[data-action="cloud-import"]'),'login');click('[data-action="cloud-import"]');await until(()=>w.GlobeApp.getState().route==='favorites'&&all('.card').length===2,'cloud import');
  assert.ok(!requestLog.some(r=>r.method==='POST'&&r.url.includes('/api/sync/')));
  saved=JSON.parse(w.localStorage.getItem('globe.samsung.state'));assert.ok(saved.favorites.tmdb_movie_101&&saved.favorites.tmdb_movie_303);
  checks.push('Cloud favorite import merges locally and sends no remote library state writes');
  await w.GlobeApp.navigate('settings');fill('#pref-language','en');submit('[data-form="preferences"]');await until(()=>w.document.documentElement.dir==='ltr','language switch');assert.equal($('nav [data-route="movie"]').textContent,'Movies');
  checks.push('Language, menu labels and page direction switch to English');

  w.nativeTrace.length=0;w.nativeMock.delay=50;
  w.GlobePlayer.open({id:'race-a',title:'A',type:'movie'},{url:'https://video.test/a.mp4'},0);w.GlobePlayer.stop(true);w.GlobePlayer.open({id:'race-b',title:'B',type:'movie'},{url:'https://video.test/b.mp4'},0);
  await delay(100);const plays=w.nativeTrace.filter(x=>x[0]==='play');assert.equal(plays.length,1);assert.equal(plays[0][1],'https://video.test/b.mp4');w.GlobePlayer.stop(true);
  checks.push('Late asynchronous preparation cannot start a canceled video');
  assert.equal(errors.length,0,errors.join('\n'));
  const results={passed:checks.length,checks,environment:'JSDOM + fake-indexeddb; mock public APIs and Samsung AVPlay',visual_layout_verified:false,hardware_verified:false};
  fs.mkdirSync(path.join(ROOT,'test-results'),{recursive:true});fs.writeFileSync(path.join(ROOT,'test-results/dom-checks.json'),JSON.stringify(results,null,2)+'\n');console.log(JSON.stringify(results,null,2));w.close();
})().catch(error=>{console.error(error);w.close();process.exitCode=1;});
