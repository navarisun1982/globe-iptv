'use strict';
// Reproduces the TV focus trap, then exercises a D-pad-only path into playback.
// Rectangles are deterministic layout fixtures. Native TV APIs remain mocked.
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const {JSDOM,VirtualConsole}=require('jsdom');
const ROOT=path.resolve(__dirname,'..');
const source=fs.readFileSync(path.join(ROOT,'app/index.html'),'utf8').replace(/<script[^>]*src=[^>]*><\/script>/g,'');
const failures=[];
const vc=new VirtualConsole();
vc.on('jsdomError',e=>{if(!/HTMLMediaElement/.test(e.message))failures.push(e.message);});
const dom=new JSDOM(source,{url:'https://app.test',runScripts:'outside-only',pretendToBeVisual:true,virtualConsole:vc});
const w=dom.window,d=w.document;
const $=s=>d.querySelector(s),all=s=>Array.from(d.querySelectorAll(s));
const delay=ms=>new Promise(r=>setTimeout(r,ms));
const calls=[],checks=[];
async function until(fn,label){for(let i=0;i<400;i++){if(fn())return;await delay(5);}throw Error('Timed out: '+label);}
function key(code,name){const active=d.activeElement;const event=new w.KeyboardEvent('keydown',{key:name||'Unidentified',keyCode:code,which:code,bubbles:true,cancelable:true});active.dispatchEvent(event);return event;}
function activeCard(){return d.activeElement.closest('.card');}
function assertCard(message){assert.ok(activeCard(),message+'; active='+d.activeElement.tagName+'#'+d.activeElement.id);}
function rect(x,y,width,height){return {x,y,left:x,top:y,right:x+width,bottom:y+height,width,height,toJSON(){return {x,y,width,height};}};}
w.HTMLElement.prototype.getBoundingClientRect=function(){
  if(this.hidden||this.closest('[hidden]')||this.style.display==='none')return rect(0,0,0,0);
  const rtl=d.documentElement.dir==='rtl';
  if(this.closest('.remote-choices')){const list=Array.from(this.closest('.remote-choices').querySelectorAll('button'));return rect(500,220+list.indexOf(this)*75,900,55);}
  if(this.closest('.modal')){const list=Array.from(this.closest('.modal').querySelectorAll('button,input,select'));return rect(500,140+list.indexOf(this)*75,900,55);}
  if(this.closest('nav'))return rect(rtl?1700:20,180+all('nav button').indexOf(this)*50,190,40);
  if(this.matches('.card')){const list=Array.from(this.closest('.grid').querySelectorAll('.card')),i=list.indexOf(this),column=i%5;return rect(rtl?1330-column*255:300+column*255,340+Math.floor(i/5)*380,230,350);}
  if(this.closest('.filters')){const list=Array.from(this.closest('.filters').querySelectorAll('button,input,select')).filter(e=>!e.hidden),i=list.indexOf(this);return rect(rtl?160+i*50:300+i*50,240,1100,55);}
  return rect(rtl?300:350,100+all('main button,main input,main select').indexOf(this)*60,240,45);
};
w.HTMLElement.prototype.scrollIntoView=function(){};
w.HTMLMediaElement.prototype.load=function(){};
w.HTMLMediaElement.prototype.pause=function(){};
w.AbortController=AbortController;
w.GlobeDB={open:async()=>{},playlists:async()=>[],query:async()=>({items:[],more:false})};
w.eval(fs.readFileSync(path.join(__dirname,'browser_test.py'),'utf8').match(/NATIVE = r"""([\s\S]*?)"""/)[1]);
w.fetch=async(url,opts={})=>{url=String(url);calls.push(url);let data={};
  if(url.includes('raw.githubusercontent'))data={providers:[{id:'mock',name:'Mock source',enabled:true,supports:['movie','series'],baseUrl:'https://source.test',search:{urlTemplate:'{baseUrl}/video?id={imdbId}'},extract:{mode:'json_api'}}]};
  else if(/\/(discover|trending)\//.test(url)){const tv=url.includes('/discover/tv');data={results:Array.from({length:10},(_,i)=>({id:100+i,media_type:tv?'tv':'movie',title:tv?undefined:'Movie '+i,name:tv?'Show '+i:undefined,release_date:'2026-01-01',first_air_date:'2026-01-01',overview:'Navigation test fixture'}))};}
  else if(/\/movie\/\d+/.test(url)){const id=Number(url.match(/\/movie\/(\d+)/)[1]);data={id,title:'Movie '+(id-100),imdb_id:'tt'+id,genres:[],credits:{cast:[]}};}
  else if(url.includes('source.test'))data={streams:[{name:'Fixture stream',url:'https://video.test/movie.mp4'}]};
  return new Response(JSON.stringify(data),{headers:{'Content-Type':'application/json'}});
};
for(const file of ['core.js','player.js','app.js'])w.eval(fs.readFileSync(path.join(ROOT,'app',file),'utf8'));
(async()=>{
  await until(()=>all('.card').length>=10,'initial catalog');
  await w.GlobeApp.navigate('kids');
  const oldOrNewFilter=$('[data-select-target="catalog-type"]')||$('#catalog-type');
  oldOrNewFilter.focus();key(40,'ArrowDown');
  assertCard('Arrow Down must leave the category filter and reach a movie');
  checks.push('Reported trap: Down exits the category filter and reaches the first movie');

  for(const category of ['movie','series','arabic','korean','kids','turkish','indian']){
    await w.GlobeApp.navigate(category);assert.equal(d.activeElement,$('.card'),category+' opens with the first card focused');
    key(40);assert.equal(d.activeElement,all('.card')[5],category+' keyCode-only Down moves to the next row');
    key(38);assert.equal(d.activeElement,$('.card'),category+' Up returns to the first row');
  }
  checks.push('Seven categories start on a card and accept numeric-only Samsung arrow events');

  await w.GlobeApp.navigate('kids');
  key(38);assert.equal(d.activeElement,$('[data-select-target="catalog-type"]'));
  key(13);await until(()=>$('[data-action="select-option"]'),'remote choices');
  assert.equal(d.activeElement.dataset.value,'all');key(40);assert.equal(d.activeElement.dataset.value,'movie');
  key(13);await until(()=>!$('#modal-root').children.length&&activeCard(),'chosen filter');
  assert.equal($('#catalog-type').value,'movie');assertCard('Applying a category choice returns to movies');
  assert.equal($('#catalog-type').hidden,true);
  checks.push('Type selector opens with OK, changes with Down, applies with OK, and returns focus to movies');

  key(38);const trigger=d.activeElement;key(13);await until(()=>$('[data-action="select-option"]'),'choices for cancel');
  key(10009);assert.equal(d.activeElement,trigger);key(40);assertCard('Back from choices must not trap focus');
  checks.push('Samsung Back closes the selector and restores its trigger; Down still reaches movies');

  for(const lang of ['ar','en']){
    await w.GlobeApp.navigate('settings');$('#pref-language').value=lang;$('[data-form="preferences"]').dispatchEvent(new w.Event('submit',{bubbles:true,cancelable:true}));
    await until(()=>d.documentElement.lang===lang,'language '+lang);
    await w.GlobeApp.navigate('movie');
    const inward=lang==='ar'?37:39,outward=lang==='ar'?39:37;
    key(inward);assert.equal(d.activeElement,all('.card')[1]);
    key(outward);assert.equal(d.activeElement,$('.card'));
    key(outward);assert.equal(d.activeElement,$('nav [data-route="movie"]'));
    key(40);assert.equal(d.activeElement,$('nav [data-route="series"]'));
    key(inward);assert.equal(d.activeElement,$('.card'));
    all('.card')[4].focus();key(inward);assert.equal(d.activeElement,all('.card')[4],'row boundary must not jump diagonally');
  }
  checks.push('Physical left/right respect both language layouts, row boundaries and the side menu');

  await w.GlobeApp.navigate('movie');all('.card')[2].focus();const selected=d.activeElement;
  key(13);await until(()=>$('[data-action="play"]'),'movie opened by remote OK');
  assert.equal(d.activeElement,$('[data-action="play"]'),'Play is focused in movie details');
  key(10009);assert.equal(d.activeElement,selected,'closing details restores the selected movie');
  key(13);await until(()=>$('[data-action="play"]'),'movie reopened');key(13);
  await until(()=>$('[data-action="source"]'),'sources opened with remote');
  await until(()=>d.activeElement===$('[data-action="source"]'),'source focused');
  key(13);await until(()=>w.nativeMock.state==='PLAYING','remote-selected playback');
  assert.equal(w.nativeTrace.filter(x=>x[0]==='play').length,1,'one OK must start playback once');
  key(10009);assert.equal(w.GlobePlayer.playing(),false);
  checks.push('D-pad and OK alone open the selected film, its Play action, a source, and mocked playback');

  await w.GlobeApp.navigate('settings');
  assert.equal(all('main select').filter(e=>!e.hidden).length,0);
  const language=$('[data-select-target="pref-language"]');language.focus();key(13);await until(()=>$('[data-action="select-option"]'),'settings choices');key(10009);assert.equal(d.activeElement,language);key(40);assert.notEqual(d.activeElement,language);
  checks.push('Settings selectors use remote buttons and can be exited with Back and Down');
  assert.equal(failures.length,0,failures.join('\n'));
  const result={passed:checks.length,checks,environment:'DOM with deterministic screen rectangles and mocked Samsung AVPlay',tv_verified:false};
  fs.mkdirSync(path.join(ROOT,'test-results'),{recursive:true});fs.writeFileSync(path.join(ROOT,'test-results/remote-navigation.json'),JSON.stringify(result,null,2)+'\n');console.log(JSON.stringify(result,null,2));w.close();
})().catch(error=>{console.error(error);w.close();process.exitCode=1;});
