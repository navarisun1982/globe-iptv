#!/usr/bin/env python3
"""Integration tests with mocked public APIs and a mocked Samsung AVPlay API.

These do not establish hardware compatibility. Real native playback and installation
must be tested on the TV. No real cloud account is read or changed by this test.
"""
import asyncio
import base64
import functools
import json
import threading
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from playwright.async_api import async_playwright

ROOT = Path(__file__).resolve().parents[1]
RESULTS = ROOT / 'test-results'
RESULTS.mkdir(exist_ok=True)

class QuietHandler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass

NATIVE = r"""
window.nativeTrace=[];
window.nativeMock={state:'NONE', delay:10,listener:null};
window.webapis={appcommon:{setScreenSaver(n){nativeTrace.push(['screensaver',n]);}},avplay:{
  getState(){return nativeMock.state;},
  open(url){nativeMock.state='IDLE';nativeMock.url=url;nativeTrace.push(['open',url]);},
  close(){nativeMock.state='NONE';nativeTrace.push(['close']);},
  setDisplayRect(...args){nativeTrace.push(['rect',...args]);},
  setDisplayMethod(mode){nativeTrace.push(['aspect',mode]);},
  setStreamingProperty(k,v){nativeTrace.push(['header',k,v]);},
  setListener(listener){nativeMock.listener=listener;},
  prepareAsync(ok,fail){const delay=nativeMock.delay;setTimeout(()=>{nativeMock.state='READY';ok();},delay);},
  play(){nativeMock.state='PLAYING';nativeTrace.push(['play',nativeMock.url]);},
  pause(){nativeMock.state='PAUSED';nativeTrace.push(['pause']);},
  stop(){nativeMock.state='IDLE';nativeTrace.push(['stop']);},
  getDuration(){return 120000;},
  seekTo(n,ok){nativeTrace.push(['seek',n]);if(ok)ok();},
  getTotalTrackInfo(){return [{type:'AUDIO',index:0,extra_info:'{"language":"English"}'},{type:'TEXT',index:1,extra_info:'{"language":"Arabic"}'}];},
  setSelectTrack(type,index){nativeTrace.push(['track',type,index]);},
  setSilentSubtitle(value){nativeTrace.push(['silent',value]);}
}};
window.tizen={tvinputdevice:{registerKey(key){nativeTrace.push(['key',key]);}},application:{getCurrentApplication(){return {exit(){window.didExit=true;}};}}};
"""

MOVIE={'id':101,'title':'Integration Movie','media_type':'movie','poster_path':'/test.png','release_date':'2026-06-01','vote_average':7.4,'overview':'A test catalog record.'}
SERIES={'id':202,'name':'Integration Series','media_type':'tv','poster_path':'/test.png','first_air_date':'2026-05-01','vote_average':8.1,'overview':'A test series record.'}
PROVIDERS={'providers':[{'id':'test','name':'Integration Source','enabled':True,'supports':['movie','series'],'baseUrl':'https://source.test','search':{'urlTemplate':'{baseUrl}/lookup?id={imdbId}&s={season}&e={episode}'},'extract':{'mode':'json_api','streamSelector':'streams'}}, {'id':'android','name':'Android-only fixture','enabled':True,'supports':['movie','series'],'baseUrl':'https://android.test','search':{},'extract':{'mode':'webview_sniffer'}}]}
PNG=base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jX1sAAAAASUVORK5CYII=')

async def main():
    handler=functools.partial(QuietHandler,directory=str(ROOT/'app'))
    server=ThreadingHTTPServer(('127.0.0.1',0),handler)
    threading.Thread(target=server.serve_forever,daemon=True).start()
    origin=f'http://127.0.0.1:{server.server_port}'
    checks=[]
    async with async_playwright() as pw:
        browser=await pw.chromium.launch(executable_path='/usr/bin/chromium',args=['--no-sandbox'])
        context=await browser.new_context(viewport={'width':1920,'height':1080})
        await context.add_init_script(NATIVE)
        requests=[]
        async def intercept(route):
            request=route.request; url=request.url; requests.append((request.method,url))
            if '$WEBAPIS' in url:
                await route.fulfill(body='',content_type='application/javascript');return
            if url.startswith(origin):
                await route.continue_();return
            if 'image.tmdb.org' in url:
                await route.fulfill(body=PNG,content_type='image/png');return
            payload={}
            if 'raw.githubusercontent.com' in url:payload=PROVIDERS
            elif '/trending/' in url or '/discover/' in url or '/search/multi' in url:payload={'results':[MOVIE,SERIES]}
            elif '/movie/101' in url:payload={**MOVIE,'imdb_id':'tt0101','genres':[{'name':'Drama'}],'credits':{'cast':[]}}
            elif '/tv/202/season/1' in url:payload={'episodes':[{'episode_number':1,'name':'Episode One','air_date':'2026-01-01','overview':'One'},{'episode_number':2,'name':'Episode Two','air_date':'2026-01-02','overview':'Two'}]}
            elif '/tv/202' in url:payload={**SERIES,'external_ids':{'imdb_id':'tt0202'},'seasons':[{'season_number':1,'name':'Season 1','episode_count':2}]}
            elif 'source.test/lookup' in url:payload={'streams':[{'url':'https://video.test/first.m3u8','name':'Source A','quality':'1080p'},{'url':'https://video.test/second.mp4','name':'Source B','quality':'720p'}]}
            elif '/auth/login' in url:payload={'token':'local-test-token','user':{'username':'fixture','displayName':'Fixture'}}
            elif '/api/sync/state' in url:
                assert request.method=='GET', 'Cloud favorites must not be overwritten'
                payload={'state':{'favorites':[{'favKey':'d:tmdb_movie_303','discoveryId':'tmdb_movie_303','isDiscovery':True,'title':'Cloud fixture','contentType':'MOVIE','addedAt':123}],'continueWatching':[],'watched':[]}}
            elif 'playlist.test/base' in url or 'iptv-org.github.io' in url:
                await route.fulfill(body='#EXTM3U\n#EXTINF:-1 group-title="Arabic",قناة الأخبار\nhttps://video.test/channel.m3u8\n#EXTINF:-1 group-title="Movies",A local movie\nhttps://video.test/film.mp4\n',content_type='audio/x-mpegurl');return
            elif 'playlist.test/bad-refresh' in url:
                text='#EXTM3U\n'+''.join(f'#EXTINF:-1,Changed {n}\nhttps://video.test/changed/{n}.m3u8\n' for n in range(450))+'#EXT-X-TARGETDURATION:10\n'
                await route.fulfill(body=text,content_type='text/plain');return
            else:
                await route.fulfill(status=404,body='Fixture not found');return
            await route.fulfill(body=json.dumps(payload),content_type='application/json',headers={'Access-Control-Allow-Origin':'*'})
        await context.route('**/*',intercept)
        page=await context.new_page()
        errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
        await page.goto(origin+'/index.html')
        await page.locator('.card').first.wait_for()
        assert await page.locator('html').get_attribute('dir')=='rtl'
        assert await page.locator('.card').count()==2
        checks.append('Arabic home loads real API-shaped metadata and source configurations')
        await page.screenshot(path=str(RESULTS/'home.png'))

        await page.locator('.card').first.click()
        await page.locator('[data-action="favorite"]').wait_for()
        await page.locator('[data-action="favorite"]').click()
        await page.locator('[data-action="play"]').click()
        await page.locator('[data-action="source"]').first.wait_for()
        assert await page.locator('[data-action="source"]').count()==2
        await page.locator('[data-action="source"]').first.click()
        await page.wait_for_function("nativeMock.state==='PLAYING'")
        assert await page.locator('body').evaluate("e=>e.classList.contains('playing')")
        await page.evaluate('nativeMock.listener.oncurrentplaytime(15000)')
        await page.locator('[data-action="pause"]').click()
        assert await page.evaluate('nativeMock.state')=='PAUSED'
        await page.locator('[data-action="pause"]').click()
        await page.locator('[data-action="seek-forward"]').click()
        await page.locator('[data-action="tracks"][data-type="TEXT"]').click()
        await page.locator('[data-action="track"][data-index="1"]').click()
        await page.locator('[data-action="stop"]').click()
        saved=await page.evaluate("JSON.parse(localStorage.getItem('globe.samsung.state'))")
        assert saved['resume']['tmdb_movie_101']['position']==25000
        assert 'tmdb_movie_101' in saved['favorites']
        trace=await page.evaluate('nativeTrace')
        assert ['rect',0,0,1920,1080] in trace
        assert ['track','TEXT',1] in trace
        checks.append('Native AVPlay adapter opens, pauses, seeks, switches subtitles and saves resume position (mock API)')

        await page.locator('nav [data-route="favorites"]').click()
        assert await page.locator('.card').count()==1
        await page.reload();await page.locator('.card').first.wait_for()
        await page.locator('nav [data-route="favorites"]').click()
        assert await page.locator('.card-title').first.inner_text()=='Integration Movie'
        checks.append('Favorites persist across application reloads')

        await page.locator('nav [data-route="library"]').click()
        await page.locator('[data-action="add-playlist"]').click()
        await page.locator('#playlist-name').fill('Fixture list')
        await page.locator('#playlist-url').fill('https://playlist.test/base')
        await page.locator('[data-form="add-playlist"] [type="submit"]').click()
        await page.locator('#library-query').wait_for()
        await page.wait_for_function("document.querySelectorAll('.card').length===2")
        await page.locator('#library-query').fill('الأخبار')
        await page.locator('[data-form="library"] [type="submit"]').click()
        await page.wait_for_function("document.querySelectorAll('.card').length===1")
        assert await page.locator('.card-title').inner_text()=='قناة الأخبار'
        counts=await page.evaluate("""async()=>{const old=(await GlobeDB.playlists())[0];let failed=false;try{await GlobeDB.importURL('https://playlist.test/bad-refresh','Changed',old);}catch(e){failed=e.message==='HLS_MANIFEST';}const list=(await GlobeDB.playlists())[0];const result=await GlobeDB.query({limit:1000});return {failed,count:list.count,name:list.name,items:result.items.map(x=>x.title)};}""")
        assert counts=={'failed':True,'count':2,'name':'Fixture list','items':['قناة الأخبار','A local movie']}
        checks.append('Playlist import/search works; a failed refresh after staged writes preserves the old list')

        await page.locator('nav [data-route="series"]').click();await page.locator('.card').nth(1).click()
        await page.locator('[data-action="seasons"]').click()
        await page.locator('[data-action="episodes"]').click()
        await page.locator('.episode').first.wait_for()
        assert await page.locator('.episode').count()==2
        await page.locator('.episode').first.click();await page.locator('[data-action="source"]').first.click()
        await page.wait_for_function("nativeMock.state==='PLAYING'")
        await page.evaluate('nativeMock.listener.onstreamcompleted()')
        await page.locator('[data-action="source"]').first.wait_for()
        assert '1/2' in await page.locator('.modal h2').inner_text()
        await page.locator('[data-action="close"]').click()
        checks.append('Season selection, episode queue and automatic next episode work with metadata fixtures')

        await page.locator('nav [data-route="settings"]').click()
        await page.locator('#account-name').fill('fixture')
        await page.locator('#account-password').fill('fixture-password')
        await page.locator('[data-form="login"] [type="submit"]').click()
        await page.locator('[data-action="cloud-import"]').click()
        await page.wait_for_function("document.querySelectorAll('.card').length===2")
        assert not any(method=='POST' and '/api/sync/' in url for method,url in requests)
        checks.append('Cloud favorite import preserves local favorites and performs no cloud state writes')
        await page.locator('nav [data-route="settings"]').click()
        await page.locator('[data-action="select-value"][data-select-target="pref-language"]').click()
        await page.locator('[data-action="select-option"][data-value="en"]').click()
        await page.locator('[data-form="preferences"] [type="submit"]').click()
        assert await page.locator('html').get_attribute('dir')=='ltr'
        assert await page.locator('nav [data-route="movie"]').inner_text()=='Movies'
        await page.screenshot(path=str(RESULTS/'settings.png'))
        checks.append('Language switching changes navigation, forms and direction')

        await page.evaluate("""()=>{nativeTrace.length=0;nativeMock.delay=100;GlobePlayer.open({id:'race-a',title:'A',type:'movie'},{url:'https://video.test/a.mp4'},0);GlobePlayer.stop(true);GlobePlayer.open({id:'race-b',title:'B',type:'movie'},{url:'https://video.test/b.mp4'},0);}""")
        await page.wait_for_timeout(200)
        plays=await page.evaluate("nativeTrace.filter(x=>x[0]==='play')")
        assert plays==[['play','https://video.test/b.mp4']]
        await page.evaluate('GlobePlayer.stop(true)')
        checks.append('A stale asynchronous player preparation cannot start a previous video')
        await page.locator('nav [data-route="movie"]').focus()
        await page.keyboard.press('ArrowDown')
        assert await page.evaluate("document.activeElement.dataset.route")=='series'
        assert not errors,errors
        checks.append('Remote arrow focus and runtime execute without uncaught JavaScript errors')
        await browser.close()
    server.shutdown()
    receipt={'passed':len(checks),'checks':checks,'hardware_tested':False,'network':'All external API responses were fixtures; no real user account was accessed.'}
    (RESULTS/'browser-checks.json').write_text(json.dumps(receipt,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps(receipt,ensure_ascii=False,indent=2))

if __name__=='__main__':asyncio.run(main())
