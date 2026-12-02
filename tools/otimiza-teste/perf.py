#!/usr/bin/env python3
"""Medições do site (sem publicar nada): arranque até a Início aparecer, tamanhos, tarefas longas, fluidez a rolar, memória e fotos.
Rede simulada (sem internet): api.strem.io, Cinemeta e imagens são respondidos aqui, para os números serem repetíveis.
Uso: perf.py BASE OUT [CPU=4] [REPS=3]   (BASE = http://127.0.0.1:8201/index.html)"""
import sys, json, time, os, statistics, re
from playwright.sync_api import sync_playwright
BASE = sys.argv[1]; OUT = sys.argv[2]; CPU = float(sys.argv[3]) if len(sys.argv) > 3 else 4; REPS = int(sys.argv[4]) if len(sys.argv) > 4 else 3
ENGINE = os.environ.get('ENGINE', 'chromium')   # chromium ou webkit (no WebKit não há CDP: sem limite de CPU/rede nem tarefas longas)
CDP = ENGINE == 'chromium'
os.makedirs(OUT, exist_ok=True)
GIF = bytes.fromhex('47494638396101000100800000000000ffffff21f90401000000002c00000000010001000002024401003b')
CORS = {'access-control-allow-origin': '*', 'access-control-allow-headers': '*', 'access-control-allow-methods': 'POST,GET,OPTIONS'}
def meta(i, t):
    return {'id': i, 'type': t, 'name': 'Título ' + i, 'poster': 'https://images.metahub.space/poster/medium/%s/img' % i, 'background': 'https://images.metahub.space/background/medium/%s/img' % i,
            'description': 'Descrição de teste.', 'releaseInfo': '2014', 'imdbRating': '8.7', 'runtime': '169 min', 'genres': ['Sci-Fi'], 'cast': ['A', 'B'], 'director': ['R'],
            'videos': [{'id': i + ':1:1', 'season': 1, 'episode': 1, 'title': 'Ep 1', 'released': '2011-04-17T00:00:00.000Z'}] if t == 'series' else []}
def mock_api(route):
    r = route.request
    if r.method == 'OPTIONS': return route.fulfill(status=204, headers=CORS)
    n = r.url.split('/api/')[1].split('?')[0]
    res = {'addons': [], 'lastModified': '2026-01-01T00:00:00Z'} if n == 'addonCollectionGet' else (None if n == 'getUser' else ([] if n.startswith('datastore') else {'success': True}))
    route.fulfill(status=200, headers=dict(CORS, **{'content-type': 'application/json'}), body=json.dumps({'result': res}))
def mock_cine(route):
    u = route.request.url; h = dict(CORS, **{'content-type': 'application/json'})
    if route.request.method == 'OPTIONS': return route.fulfill(status=204, headers=h)
    if 'manifest.json' in u:
        return route.fulfill(status=200, headers=h, body=json.dumps({'id': 'com.linvo.cinemeta', 'version': '3.0.0', 'name': 'Cinemeta', 'description': 'x', 'resources': ['catalog', 'meta'], 'types': ['movie', 'series'], 'idPrefixes': ['tt'],
            'catalogs': [{'type': 'movie', 'id': 'top', 'name': 'Populares', 'extra': [{'name': 'skip'}, {'name': 'search'}]}]}))
    m = re.search(r'/meta/(movie|series)/([^/.]+)', u)
    if m: return route.fulfill(status=200, headers=h, body=json.dumps({'meta': meta(m.group(2), m.group(1))}))
    m = re.search(r'/catalog/(movie|series)/', u)
    if m: return route.fulfill(status=200, headers=h, body=json.dumps({'metas': [meta('tt%07d' % k, m.group(1)) for k in range(30)]}))
    route.fulfill(status=200, headers=h, body='{}')
MAN = {'id': 'mock.streams', 'version': '1.0.0', 'name': 'Mock Fontes', 'description': 'x', 'resources': ['stream'], 'types': ['movie', 'series'], 'idPrefixes': ['tt'], 'catalogs': []}
def mock_addon(route):
    u = route.request.url; h = dict(CORS, **{'content-type': 'application/json'})
    if 'manifest.json' in u: return route.fulfill(status=200, headers=h, body=json.dumps(MAN))
    if '/stream/' in u:
        return route.fulfill(status=200, headers=h, body=json.dumps({'streams': [
            {'name': 'Mock\n4K', 'title': 'Filme.2160p.HDR.mkv\n💾 38.2 GB ⚙️ mock', 'url': 'https://mock-addon.test/v1.mkv', 'behaviorHints': {'videoSize': 38200000000, 'filename': 'Filme.2160p.HDR.mkv'}},
            {'name': 'Mock\n1080p', 'title': 'Filme.1080p.mkv\n💾 9.1 GB ⚙️ mock', 'url': 'https://mock-addon.test/v2.mkv', 'behaviorHints': {'videoSize': 9100000000, 'filename': 'Filme.1080p.mkv'}}]}))
    route.fulfill(status=404, headers=h, body='{}')
def setup(ctx):
    ctx.route(re.compile(r'^https?://(?!127\.0\.0\.1|localhost)'), lambda r: r.abort())
    ctx.route('https://mock-addon.test/**', mock_addon)
    ctx.route('https://api.strem.io/api/**', mock_api)
    ctx.route('https://v3-cinemeta.strem.io/**', mock_cine)
    ctx.route(re.compile(r'https://images\.(metahub\.space|justwatch\.com)/.*'), lambda r: r.fulfill(status=200, headers={'content-type': 'image/gif', 'access-control-allow-origin': '*', 'cache-control': 'max-age=3600'}, body=GIF))
INIT = """
window.__calls=[];window.GabiFlixNative={playSession:function(){window.__calls.push(performance.now())},playSessionX:function(){window.__calls.push(performance.now())},version:function(){return 5}};
window.__lt=[];try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt.push([e.startTime,e.duration])})}).observe({type:'longtask',buffered:true})}catch(e){}
window.__t0=performance.now();
window.__seen={};
new MutationObserver(function(){
  if(!window.__seen.home){var c=document.querySelector('#gf-home .gf-nv-svc, #gf-home .gf-card, .gf-nova .gf-nv-svc');if(c&&c.getBoundingClientRect().height>0){window.__seen.home=performance.now();}}
}).observe(document,{childList:true,subtree:true});
"""
UA_AND = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 GabiFlixApp/android/1.0'
UA_MAC = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15 GabiFlixApp/mac/1.0'
PERFIS = {'telefone': dict(viewport={'width': 390, 'height': 844}, user_agent=UA_AND, device_scale_factor=2, is_mobile=True, has_touch=True),
          'mac': dict(viewport={'width': 1440, 'height': 900}, user_agent=UA_MAC, device_scale_factor=1)}
def med(xs): return round(statistics.median(xs), 1) if xs else None
REC = """()=>{window.__fr=[];window.__stop=false;window.__lt0=(window.__lt||[]).length;let last=performance.now();(function f(t){window.__fr.push(t-last);last=t;if(!window.__stop)requestAnimationFrame(f)})(last);requestAnimationFrame(function f(t){})}"""
FIM = """()=>{window.__stop=true;const ts=window.__fr.slice(1);const lt=(window.__lt||[]).slice(window.__lt0);return {frames:ts.length,over25:ts.filter(x=>x>25).length,over50:ts.filter(x=>x>50).length,max:Math.round(Math.max(...ts)),p95:Math.round(ts.slice().sort((a,b)=>a-b)[Math.floor(ts.length*.95)]),longtasks:lt.length,longtask_ms:Math.round(lt.reduce((a,x)=>a+x[1],0))}}"""
def rolar(pg, cdp, perfil, dist=3000, vel=1800):
    """rolagem real (gesto de toque no telemóvel, roda do rato no Mac), sem mexer em scrollTop por script"""
    pg.evaluate(REC)
    vp = pg.viewport_size
    if perfil == 'telefone':
        cdp.send('Input.synthesizeScrollGesture', {'x': vp['width'] // 2, 'y': int(vp['height'] * .75), 'yDistance': -dist, 'speed': vel, 'gestureSourceType': 'touch', 'preventFling': False})
    else:
        cdp.send('Input.synthesizeScrollGesture', {'x': vp['width'] // 2, 'y': int(vp['height'] * .6), 'yDistance': -dist, 'speed': vel, 'gestureSourceType': 'mouse'})
    pg.wait_for_timeout(300)
    return pg.evaluate(FIM)
FREEZE = "*{animation:none!important;transition:none!important;caret-color:transparent!important}"
def foto(pg, caminho):
    """foto sem animações (a mesma regra nos dois lados da comparação)"""
    pg.add_style_tag(content=FREEZE); pg.wait_for_timeout(400)
    pg.screenshot(path=caminho)
def volta(p, nome, perfil, cold=True):
    b = (p.chromium if CDP else p.webkit).launch(**({'args': ['--no-sandbox', '--enable-precise-memory-info']} if CDP else {}))
    ctx = b.new_context(locale='pt-PT', **PERFIS[perfil]); setup(ctx); ctx.add_init_script(INIT)
    pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg) if CDP else None
    if CDP: cdp.send('Emulation.setCPUThrottlingRate', {'rate': CPU})
    if CDP and os.environ.get('NETLAT'):  # rede limitada (ms de latência, KB/s de descarga): ex. NETLAT=40 NETKB=2500 (~20 Mbps)
        cdp.send('Network.enable'); cdp.send('Network.emulateNetworkConditions', {'offline': False, 'latency': float(os.environ['NETLAT']), 'downloadThroughput': float(os.environ['NETKB']) * 1024, 'uploadThroughput': float(os.environ['NETKB']) * 512})
    res = {'bytes': {}, 'reqs': 0, 'erros': []}
    pg.on('console', lambda m: res['erros'].append(m.text[:160]) if m.type == 'error' and 'Failed to load resource' not in m.text and 'Unable to post message' not in m.text else None)
    pg.on('pageerror', lambda e: res['erros'].append('pageerror ' + str(e)[:160]))
    def resp(r):
        try:
            if r.url.startswith('http://127.0.0.1'):
                res['reqs'] += 1
                k = re.sub(r'.*\.', '', r.url.split('?')[0].split('/')[-1]) or 'html'
                sz = int(r.headers.get('content-length') or 0) if r.status == 200 else 0
                res['bytes'][k] = res['bytes'].get(k, 0) + sz
        except Exception: pass
    pg.on('response', resp)
    res['externos'] = []
    pg.on('request', lambda r: res['externos'].append(re.sub(r'^https?://([^/]+).*', r'\1', r.url)) if not r.url.startswith(('http://127.0.0.1', 'data:', 'blob:')) else None)
    t0 = time.time(); pg.goto(BASE, wait_until='commit')
    pg.wait_for_function('window.__seen && window.__seen.home', timeout=120000)
    res['inicio_ms'] = round(pg.evaluate('window.__seen.home'))
    res['ate_inicio_wall_ms'] = round((time.time() - t0) * 1000)
    res.update(pg.evaluate('(()=>{const n=performance.getEntriesByType("navigation")[0];return {dcl:Math.round(n.domContentLoadedEventEnd),load:Math.round(n.loadEventEnd||0)}})()'))
    pg.wait_for_timeout(2500)
    res['longtasks_ate_2_5s'] = pg.evaluate('window.__lt.length'); res['longtask_total_ms'] = pg.evaluate('Math.round(window.__lt.reduce((a,x)=>a+x[1],0))')
    if CDP:
        res['heap_mb'] = round(pg.evaluate('performance.memory.usedJSHeapSize')/1048576, 1)
        cdp.send('Performance.enable'); m = {x['name']: x['value'] for x in cdp.send('Performance.getMetrics')['metrics']}
        res['dom_nos'] = int(m.get('Nodes', 0)); res['listeners'] = int(m.get('JSEventListeners', 0))
    foto(pg, f'{OUT}/{perfil}-1-inicio.png')
    pg.evaluate(f"()=>{{ {''} }}") if False else None
    if CDP: res['jank_inicio'] = rolar(pg, cdp, perfil, 1500)
    pg.evaluate("window.scrollTo(0,0)")
    ok = pg.evaluate("(()=>{const c=document.querySelector('.gf-nv-svc, .gf-card');if(c){c.click();return true}return false})()")
    pg.wait_for_timeout(3500)
    res['linhas_catalogo'] = pg.evaluate("document.querySelectorAll('.gf-row').length")
    foto(pg, f'{OUT}/{perfil}-2-catalogo.png')
    if CDP: res['jank_catalogo'] = rolar(pg, cdp, perfil, 4000)
    # addon de fontes simulado + página do filme + janela de fontes + série
    pg.evaluate("""async()=>{const c=window.core.transport||window.core;
      await c.dispatch({action:'Ctx',args:{action:'InstallAddon',args:{transportUrl:'https://mock-addon.test/manifest.json',manifest:%s,flags:{official:false,protected:false}}}});}""" % json.dumps(MAN))
    pg.wait_for_timeout(800)
    pg.evaluate("location.hash='#/library'"); pg.wait_for_timeout(1500)
    pg.evaluate("location.hash='#/detail/movie/tt0816692'"); pg.wait_for_timeout(4500)
    foto(pg, f'{OUT}/{perfil}-3-filme.png')
    pg.evaluate("[...document.querySelectorAll('#gf-detail button')].find(b=>b.textContent.includes('▶'))?.click()"); pg.wait_for_timeout(2500)
    try: pg.wait_for_selector('#gf-sheet .gf-src-row', timeout=6000)   # espera a lista aparecer (a mesma regra nos dois lados) e deixa assentar
    except Exception: pass
    pg.wait_for_timeout(800)
    res['fontes_dom'] = (pg.evaluate("(document.querySelector('#gf-sheet')||{}).innerText||''") or '')[:160].replace('\n', ' | ')
    foto(pg, f'{OUT}/{perfil}-4-fontes.png')
    # toque numa fonte -> chamada ao player nativo (parte do site do tempo entre tocar e o filme abrir)
    pg.evaluate("()=>{window.__t=performance.now();window.__calls=[];const r=document.querySelector('#gf-sheet .gf-src-row');r&&r.click()}"); pg.wait_for_timeout(1500)
    calls = pg.evaluate("window.__calls.map(c=>Math.round(c-window.__t))"); res['toque_ate_player_ms'] = calls[0] if calls else None
    pg.evaluate("location.hash='#/library'"); pg.wait_for_timeout(1200)
    pg.evaluate("location.hash='#/detail/series/tt0944947'"); pg.wait_for_timeout(4000)
    foto(pg, f'{OUT}/{perfil}-5-serie.png')
    pg.evaluate("location.hash='#/search?search=matrix'"); pg.wait_for_timeout(4500)
    foto(pg, f'{OUT}/{perfil}-6-busca.png')
    if CDP: res['heap_final_mb'] = round(pg.evaluate('performance.memory.usedJSHeapSize')/1048576, 1)
    pg2 = ctx.new_page(); cdp2 = ctx.new_cdp_session(pg2) if CDP else None
    if CDP: cdp2.send('Emulation.setCPUThrottlingRate', {'rate': CPU})
    pg2.goto(BASE, wait_until='commit'); pg2.wait_for_function('window.__seen && window.__seen.home', timeout=120000)
    res['inicio_quente_ms'] = round(pg2.evaluate('window.__seen.home'))
    b.close(); return res
with sync_playwright() as p:
    todos = {}
    for perfil in ('telefone', 'mac'):
        runs = [volta(p, 'x', perfil) for _ in range(REPS)]
        agg = {}
        for k in runs[0]:
            if isinstance(runs[0][k], (int, float)): agg[k] = med([r[k] for r in runs])
        agg['fontes_dom'] = [r['fontes_dom'] for r in runs]; agg['externos'] = sorted(set(sum([r['externos'] for r in runs], [])))[:20]; agg['bytes'] = runs[0]['bytes']; agg['reqs'] = runs[0]['reqs']; agg['erros'] = sorted(set(sum([r['erros'] for r in runs], [])))[:10]
        if CDP: agg['jank_inicio'] = runs[len(runs)//2]['jank_inicio']; agg['jank_catalogo'] = runs[len(runs)//2]['jank_catalogo']
        agg['amostras_inicio_ms'] = [r['inicio_ms'] for r in runs]; agg['amostras_quente_ms'] = [r['inicio_quente_ms'] for r in runs]
        todos[perfil] = agg
    json.dump(todos, open(f'{OUT}/perf.json', 'w'), indent=1, ensure_ascii=False)
    print(json.dumps(todos, indent=1, ensure_ascii=False))
