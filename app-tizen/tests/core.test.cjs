'use strict';
const assert=require('node:assert/strict');
const {test}=require('node:test');
const C=require('../app/core.js');
test('Only HTTP video and image URLs are accepted, and missing URLs stay missing',()=>{
  assert.equal(C.httpURL('', 'https://example.com/list.m3u'),null);
  assert.equal(C.httpURL(undefined, 'https://example.com/list.m3u'),null);
  assert.equal(C.httpURL('javascript:alert(1)'),null);
  assert.equal(C.httpURL('file:///etc/passwd'),null);
  assert.equal(C.httpURL('../video.m3u8','https://example.com/a/list.m3u'),'https://example.com/video.m3u8');
});
test('Playlist parsing preserves quoted commas, Arabic titles, custom headers and episode numbers',()=>{
  const text=`\uFEFF#EXTM3U\n#EXTINF:-1 tvg-id="A" tvg-logo="/logo.png" group-title="News, Arabic",قناة الأخبار\n#EXTVLCOPT:http-user-agent=Globe Test\nhttps://example.com/live/1.m3u8|Referer=https%3A%2F%2Fexample.com%2F\n#EXTINF:-1 group-title="Movies",Movie title\nhttps://example.com/movie/1.mp4\n#EXTINF:-1 group-title="Series",My Show S02E03\nhttps://example.com/series/1.m3u8\n`;
  const rows=C.parseM3U(text,'https://example.com/list.m3u','p1');
  assert.equal(rows.length,3);assert.equal(rows[0].title,'قناة الأخبار');assert.equal(rows[0].group,'News, Arabic');assert.equal(rows[0].poster,'https://example.com/logo.png');assert.equal(rows[0].headers['User-Agent'],'Globe Test');assert.equal(rows[0].headers.Referer,'https://example.com/');assert.equal(rows[0].type,'live');assert.equal(rows[1].type,'movie');assert.equal(rows[1].poster,null);assert.equal(rows[2].type,'series');assert.equal(rows[2].season,2);assert.equal(rows[2].episode,3);
});
test('HLS manifests cannot be imported as channel lists, and invalid URLs cannot become channels',()=>{
  assert.throws(()=>C.parseM3U('#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\nsegment.ts','https://example.com/v.m3u8','p'),/HLS_MANIFEST/);
  assert.throws(()=>C.parseM3U('#EXTM3U\n#EXTINF:-1,X\njavascript:alert(1)','https://example.com/list','p'),/EMPTY_PLAYLIST/);
});
test('Arabic search ignores diacritics and common letter variants',()=>{
  assert.equal(C.normalize('الأَخْبَار'),'الاخبار');assert.equal(C.normalize('إمارات العربية'),'امارات العربية');
});
test('Source configuration supports the original array, wrapper, and single-object formats',()=>{
  const p={id:'demo',name:'Demo',baseUrl:'https://provider.test',extract:{mode:'stremio_addon'}};
  for(const input of [[p],{providers:[p]},p,{providers:p}])assert.equal(C.parseProviders(input)[0].id,'demo');
  assert.equal(C.getPath({data:{sources:[{url:'x'}]}},'data.sources[0].url'),'x');
});
test('Stremio series lookups use the series IMDb ID and episode, and discard magnets',async()=>{
  const p=C.parseProviders([{id:'a',name:'Demo',baseUrl:'https://addon.test/manifest.json',extract:{mode:'stremio_addon'}}])[0];
  let seen;const sources=await C.resolveOne(p,{type:'series',imdbId:'tt123',season:2,episode:3},async(url)=>{seen=url;return {streams:[{name:'HD',url:'https://cdn.test/v.m3u8'},{name:'Torrent',url:'magnet:?xt=test'}]};});
  assert.equal(decodeURIComponent(seen),'https://addon.test/stream/series/tt123:2:3.json');assert.equal(sources.length,1);assert.equal(sources[0].url,'https://cdn.test/v.m3u8');
});
test('JSON providers use source paths and retain playback headers',async()=>{
  const p=C.parseProviders([{id:'j',name:'JSON',baseUrl:'https://api.test',search:{urlTemplate:'{baseUrl}/find?q={titleEncoded}&s={season}'},extract:{mode:'json_api',streamSelector:'data.sources',streamAttr:'link'}}])[0];
  let seen;const list=await C.resolveOne(p,{title:'Show · 1/2',seriesTitle:'My Show',type:'series',season:1},async(url)=>{seen=url;return {data:{sources:[{link:'https://cdn.test/v.mp4',quality:'1080p'}]}};});
  assert.equal(seen,'https://api.test/find?q=My%20Show&s=1');assert.equal(list[0].quality,'1080p');
});
test('Provider errors do not lose successful results, disabled sources do not run, concurrency is bounded',async()=>{
  const ps=Array.from({length:11},(_,i)=>({id:'p'+i,name:'Provider '+i,enabled:i!==10,priority:i,supports:['movie'],baseUrl:'https://p'+i+'.test',search:{urlTemplate:'{baseUrl}/source'},extract:{mode:'json_api'}}));
  let active=0,max=0,calls=0;const get=async(url)=>{active++;calls++;max=Math.max(max,active);await new Promise(r=>setTimeout(r,3));active--;if(url.includes('p2.'))throw Error('blocked');return {streams:[{url:'https://cdn.test/'+new URL(url).hostname+'.mp4'}]};};
  const result=await C.resolve(ps,{type:'movie',title:'A'},null,get);assert.equal(calls,10);assert.equal(max,4);assert.equal(result.sources.length,9);assert.equal(result.reports.filter(r=>r.error).length,1);
});
test('A canceled source search starts no more providers',async()=>{
  let canceled=false,calls=0;const ps=Array.from({length:20},(_,i)=>({id:String(i),name:'Demo',enabled:true,supports:['movie'],baseUrl:'https://test.example',search:{urlTemplate:'{baseUrl}'},extract:{mode:'json_api'}}));
  await C.resolve(ps,{type:'movie'},null,async()=>{calls++;canceled=true;return {streams:[]};},()=>canceled);assert.ok(calls<=4);
});
test('Imported Android cloud favorites preserve their metadata and original identifiers',()=>{
  const f={favKey:'d:tmdb_movie_12',discoveryId:'tmdb_movie_12',isDiscovery:true,title:'A',contentType:'MOVIE',imdbId:'tt123',addedAt:7};const item=C.fromCloudFavorite(f);assert.equal(item.id,'tmdb_movie_12');assert.equal(item.tmdbId,12);assert.equal(item.type,'movie');assert.equal(item.imdbId,'tt123');assert.deepEqual(item.cloudRecord,f);
});
test('Video timestamps stay valid with missing or negative durations',()=>{
  assert.equal(C.seconds(0),'0:00');assert.equal(C.seconds(-1),'0:00');assert.equal(C.seconds(65000),'1:05');assert.equal(C.seconds(3661000),'1:01:01');
});
