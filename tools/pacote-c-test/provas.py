"""Pacote C (UI web e ganchos do Mac): provas antes (main) x depois (este ramo), com servidores de mentira (nenhum addon real, nenhuma chave).

Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 OUT=/tmp/out python3 provas.py
BASE = o ramo (depois); BASE_OLD = a main de antes. Cada prova corre nos dois e o resultado vai para OUT/resultado.json e OUT/resultado.txt.
Sai com 1 se alguma verificação do "depois" falhar. As capturas (DPR 2) ficam em OUT/*.png.
"""
import json, os, sys, time, re
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'ui-propria-test'))
from playwright.sync_api import sync_playwright
import mocks
from common import UA_MAC, UA_AND, NATIVE_JS

ENGINE = os.environ.get('ENGINE', 'chromium')
BASE_NEW = os.environ.get('BASE', 'http://localhost:8099')
BASE_OLD = os.environ.get('BASE_OLD', 'http://localhost:8098')
OUT = os.environ.get('OUT', '/tmp/out-pacote-c')
ONLY = [x for x in os.environ.get('ONLY', '').split(',') if x]
SLOW = os.environ.get('SLOW', '1') == '1'    # provas de 25-30 s (pedidos pendurados)
os.makedirs(OUT, exist_ok=True)

AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
PROFILES = {
    'tel412': dict(viewport={'width': 412, 'height': 915}, user_agent=UA_AND, device_scale_factor=2, is_mobile=True, has_touch=True),
    'mac1280': dict(viewport={'width': 1280, 'height': 800}, user_agent=UA_MAC, device_scale_factor=2),
    'mac1440': dict(viewport={'width': 1440, 'height': 900}, user_agent=UA_MAC, device_scale_factor=2),
}
R = {'antes': {}, 'depois': {}}
CHECKS = []   # (prova, descrição, ok)


def mk(browser, prof, auth=True, native=True):
    kw = dict(PROFILES[prof]); kw['locale'] = 'pt-PT'; kw['service_workers'] = 'block'
    ctx = browser.new_context(**kw)
    if native: ctx.add_init_script(NATIVE_JS)
    if auth: ctx.add_init_script(AUTH)
    st = mocks.State(); mocks.install(ctx, st)
    return ctx, st


def rec(tag, k, v):
    R[tag][k] = v
    print('  [%s] %s => %s' % (tag, k, json.dumps(v, ensure_ascii=False)[:300]), flush=True)


def check(tag, name, ok):
    if tag == 'depois': CHECKS.append((name, bool(ok)))


def shot(pg, tag, name):
    try: pg.screenshot(path=os.path.join(OUT, '%s-%s-%s.png' % (ENGINE, name, tag)))
    except Exception as e: print('captura falhou', name, str(e)[:80])


def home(pg, base, prof_wait='.fp-nv-svc'):
    pg.goto(base + '/ui/index.html#/'); pg.wait_for_selector(prof_wait); pg.wait_for_timeout(700)


# ---------------------------------------------------------------- 8
def t8(b, base, tag):
    ctx, st = mk(b, 'mac1280'); pg = ctx.new_page(); home(pg, base)
    r = pg.evaluate("""async () => {
      const meta = await FP.addons.meta('series', 'tt0944947');
      const v = meta.videos.filter(x => x.season === 1).sort((a,b)=>a.episode-b.episode);
      const ok = FP.player.play(meta, v[0].id, {url:'https://mock-streams.test/a.mkv', name:'x', description:'', behaviorHints:{}});
      return {ok, e1: v[0].id, e2: v[1].id, e3: v[2].id};
    }""")
    def deliver(t, ln, ended, url, vid): pg.evaluate("([t,l,e,u,v]) => window.gfNativeProgress(t, l, e, u, v)", [t, ln, ended, url, vid]); pg.wait_for_timeout(1200)
    n0 = len(st.puts)
    deliver(2700000, 2700000, True, 'https://mock-streams.test/a.mkv', r['e1']); n1 = len(st.puts)
    deliver(1200000, 2700000, False, 'https://mock-streams.test/b.mkv', r['e2']); n2 = len(st.puts)
    s2 = pg.evaluate("(function(){var s=FP.store.item('tt0944947').state;return {video_id:s.video_id,timeOffset:s.timeOffset}})()")
    deliver(1200000, 2700000, False, 'https://mock-streams.test/b.mkv', r['e2']); n3 = len(st.puts)   # a mesma entrega outra vez
    deliver(300000, 2700000, False, 'https://mock-streams.test/c.mkv', r['e3']); n4 = len(st.puts)
    s3 = pg.evaluate("(function(){var s=FP.store.item('tt0944947').state;return {video_id:s.video_id,timeOffset:s.timeOffset}})()")
    rec(tag, 'p8.gravacoes', {'ep1_acabou': n1 - n0, 'ep2_parcial': n2 - n1, 'ep2_repetida': n3 - n2, 'ep3_parcial': n4 - n3})
    rec(tag, 'p8.estado_ep2', s2); rec(tag, 'p8.estado_ep3', s3)
    rec(tag, 'p8.sessao_depois', pg.evaluate("!!localStorage.getItem('gf-vlc-session')"))
    check(tag, '8: o 2.º episódio grava (1 gravação) com o minuto certo', n2 - n1 == 1 and s2['timeOffset'] == 1200000 and s2['video_id'] == r['e2'])
    check(tag, '8: a entrega repetida não grava outra vez', n3 - n2 == 0)
    check(tag, '8: o 3.º episódio também grava', n4 - n3 == 1 and s3['timeOffset'] == 300000 and s3['video_id'] == r['e3'])
    ctx.close()


# ---------------------------------------------------------------- 9
def t9(b, base, tag):
    for prof in ('mac1280', 'mac1440'):
        ctx, st = mk(b, prof); pg = ctx.new_page(); errs = []
        pg.on('pageerror', lambda e: errs.append(str(e)[:150]))
        home(pg, base)
        pg.evaluate("window.__v = document.querySelector('#view > *')")
        r_home = pg.evaluate("window.gfBack()")
        mesma = pg.evaluate("window.__v === document.querySelector('#view > *')")
        pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_timeout(1000)
        pg.evaluate("location.hash='#/detail/movie/tt0816692'"); pg.wait_for_timeout(1500)
        r_det = pg.evaluate("window.gfBack()"); pg.wait_for_timeout(900)
        h1 = pg.evaluate("location.hash")
        if prof == 'mac1440': shot(pg, tag, 'mac1440-voltar-da-ficha')
        r_srv = pg.evaluate("window.gfBack()"); pg.wait_for_timeout(900)
        h2 = pg.evaluate("location.hash")
        rec(tag, 'p9.%s.inicio' % prof, {'ret': r_home, 'vista_intacta': mesma})
        rec(tag, 'p9.%s.ficha_para_servico' % prof, {'ret': r_det, 'hash': h1})
        rec(tag, 'p9.%s.servico_para_inicio' % prof, {'ret': r_srv, 'hash': h2})
        check(tag, '9 (%s): Voltar na ficha volta ao serviço' % prof, r_det is True and h1 == '#/servico/netflix')
        check(tag, '9 (%s): Voltar no serviço volta ao Início' % prof, r_srv is True and h2 in ('#/', ''))
        check(tag, '9 (%s): no Início não faz nada (vista intacta)' % prof, r_home is True and mesma)
        # menu de opções da Biblioteca: o Esc fecha o menu e fica na página
        pg.evaluate("location.hash='#/library'"); pg.wait_for_timeout(900)
        btn = pg.locator('.fp-lib-select-btn').first
        if btn.count():
            btn.click(); pg.wait_for_timeout(250)
            abertos = pg.locator('.fp-lib-dd:not([hidden])').count()
            if prof == 'mac1280': shot(pg, tag, 'mac1280-menu-aberto')
            r_menu = pg.evaluate("window.gfBack()"); pg.wait_for_timeout(250)
            depois = pg.locator('.fp-lib-dd:not([hidden])').count()
            if prof == 'mac1280': shot(pg, tag, 'mac1280-menu-fechado-por-voltar')
            rec(tag, 'p9.%s.menu_biblioteca' % prof, {'abertos_antes': abertos, 'abertos_depois': depois, 'ret': r_menu, 'hash': pg.evaluate('location.hash')})
            check(tag, '9 (%s): Voltar fecha o menu da Biblioteca e não sai da página' % prof, abertos == 1 and depois == 0 and pg.evaluate('location.hash') == '#/library')
        else:
            rec(tag, 'p9.%s.menu_biblioteca' % prof, 'sem seletor'); check(tag, '9 (%s): menu da Biblioteca encontrado' % prof, False)
        # Descobrir: seletor aberto
        pg.evaluate("location.hash='#/discover'"); pg.wait_for_timeout(1500)
        btn = pg.locator('.fp-lib-select-btn').first
        if btn.count():
            btn.click(); pg.wait_for_timeout(250)
            abertos = pg.locator('.fp-lib-dd:not([hidden])').count()
            pg.evaluate("window.gfBack()"); pg.wait_for_timeout(250)
            depois = pg.locator('.fp-lib-dd:not([hidden])').count()
            rec(tag, 'p9.%s.menu_descobrir' % prof, {'abertos_antes': abertos, 'abertos_depois': depois, 'hash': pg.evaluate('location.hash')})
            check(tag, '9 (%s): Voltar fecha o seletor do Descobrir' % prof, abertos == 1 and depois == 0 and pg.evaluate('location.hash') == '#/discover')
        # janela de um addon (Addons: abrir a janela "Adicionar addon")
        pg.evaluate("location.hash='#/addons'"); pg.wait_for_timeout(1200)
        add = pg.locator('.fp-ad-add, [data-fp=addon-add], .fp-addons-add').first
        rec(tag, 'p9.%s.erros' % prof, errs)
        check(tag, '9 (%s): sem erros na página' % prof, not errs)
        ctx.close()
    # telemóvel: parecido ao de sempre (nada aberto = 'none', a app Android faz o Voltar normal)
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page(); home(pg, base)
    pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_timeout(900)
    r = pg.evaluate("window.gfBack()"); h = pg.evaluate('location.hash')
    rec(tag, 'p9.tel412.nada_aberto', {'ret': r, 'hash': h}); check(tag, "9 (telemóvel): sem nada aberto responde 'none' e não mexe na página", r == 'none' and h == '#/servico/netflix')
    ctx.close()


# ---------------------------------------------------------------- 10 e 23
READY_JS = "window.__ready={t:null,tipo:null};(function p(){try{if(typeof window.gfMacReady==='function'){window.__ready.tipo='function';if(window.gfMacReady()){window.__ready.t=Math.round(performance.now());return}}else window.__ready.tipo=typeof window.gfMacReady}catch(e){}setTimeout(p,25)})()"


def t10(b, base, tag):
    for prof in ('mac1280', 'mac1440'):
        for cpu in ((1, 4) if ENGINE == 'chromium' else (1,)):
            ctx, st = mk(b, prof); ctx.add_init_script(READY_JS); pg = ctx.new_page()
            if cpu > 1:
                cdp = ctx.new_cdp_session(pg); cdp.send('Emulation.setCPUThrottlingRate', {'rate': cpu})
            pg.goto(base + '/ui/index.html#/'); pg.wait_for_selector('.fp-nv-svc'); pg.wait_for_timeout(1500 if cpu == 1 else 3000)
            rd = pg.evaluate('window.__ready')
            # o Swift espera pelo gancho até 40 x 0,2 s = 8 s; sem gancho a tela de abertura sai ao fim desse tempo
            ms = rd['t'] if rd['t'] is not None else 8000
            rec(tag, 'p10.%s.cpu%dx' % (prof, cpu), {'gfMacReady': rd['tipo'], 'pronto_ms': rd['t'], 'tela_de_abertura_ms': ms})
            check(tag, '10 (%s, CPU %dx): gfMacReady existe e fica pronto em < 1500 ms' % (prof, cpu), rd['t'] is not None and rd['t'] < 1500)
            ctx.close()


def t23(b, base, tag):
    ctx, st = mk(b, 'mac1440'); pg = ctx.new_page(); home(pg, base)
    pl = lambda: pg.evaluate("(function(){var t=document.querySelector('.fp-top');return t?parseFloat(getComputedStyle(t).paddingLeft):null})()")
    tipos = pg.evaluate("({fs: typeof window.gfMacFullscreen, up: typeof window.gfUpdateApp})")
    p0 = pl(); shot(pg, tag, 'mac1440-cabecalho-janela')
    pg.evaluate("window.gfMacFullscreen && window.gfMacFullscreen(true)"); pg.wait_for_timeout(200)
    p1 = pl(); shot(pg, tag, 'mac1440-cabecalho-ecra-inteiro')
    pg.evaluate("window.gfMacFullscreen && window.gfMacFullscreen(false)"); pg.wait_for_timeout(200)
    p2 = pl()
    rec(tag, 'p23.ecra_inteiro', {'gfMacFullscreen': tipos['fs'], 'padding_esq_janela': p0, 'padding_esq_ecra_inteiro': p1, 'padding_esq_depois_de_sair': p2})
    check(tag, '23: em ecrã inteiro o cabeçalho deixa de reservar 73,5 px e volta ao sair', tipos['fs'] == 'function' and p0 == 73.5 and p1 < 20 and p2 == 73.5)
    # ⌘R / Atualizar: gfUpdateApp existe e corre o caminho do menu (aparece "A atualizar o FramePlay…")
    rec(tag, 'p23.gfUpdateApp', tipos['up'])
    if tipos['up'] == 'function':
        pg.evaluate("window.gfUpdateApp()")
        ov = pg.evaluate("!!document.querySelector('.fp-updating') || !!window.__fpUpdating")
        rec(tag, 'p23.atualizar_mostra_aviso', ov); check(tag, '23: gfUpdateApp corre o Atualizar do site', ov)
    else:
        check(tag, '23: gfUpdateApp existe', False)
    ctx.close()
    # Calendário (só existe na app anterior): a ida vale uma abertura; qualquer outra rota volta à UI própria
    ctx, st = mk(b, 'mac1280', auth=False); ctx.add_init_script("try{sessionStorage.setItem('fp-ui-skip','1')}catch(e){}"); pg = ctx.new_page()
    try:
        pg.goto(base + '/index.html#/calendar', wait_until='domcontentloaded'); pg.wait_for_timeout(1200)
        a = {'caminho': pg.evaluate('location.pathname'), 'skip_guardado': pg.evaluate("sessionStorage.getItem('fp-ui-skip')")}
        pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(2000)
        a['depois_de_ir_ao_inicio'] = pg.evaluate('location.pathname')
    except Exception as e:
        a = {'erro': str(e)[:120]}
    rec(tag, 'p23.calendario_e_volta', a)
    volta = a.get('depois_de_ir_ao_inicio', '').rstrip('/').endswith('/ui') or a.get('depois_de_ir_ao_inicio', '').endswith('/ui/index.html')
    check(tag, '23: no Calendário fica na app anterior, a chave expira e o Início volta à UI própria', a.get('skip_guardado', 'x') is None and volta and not a.get('caminho', '').startswith('/ui'))
    ctx.close()


# ---------------------------------------------------------------- 15
def t15(b, base, tag):
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page()
    hits = {'n': 0, 'fail': True}
    def idx(route):
        hits['n'] += 1
        if hits['fail']: return route.abort()
        return route.fallback()
    ctx.route('**/data/search-index.json*', idx)
    names = "[].slice.call(document.querySelectorAll('.fp-s-name')).slice(0,4).map(e=>e.textContent)"
    pg.goto(base + '/ui/index.html#/search?search=gigantes'); pg.wait_for_timeout(3500)
    n1 = hits['n']; nomes1 = pg.evaluate(names)
    hits['fail'] = False
    pg.evaluate("location.hash='#/search?search=gigantes de aco'")
    t0 = time.time(); ms = None
    while time.time() - t0 < 8:
        pg.wait_for_timeout(100)
        if 'Gigantes de Aço' in pg.evaluate("[].slice.call(document.querySelectorAll('.fp-s-name')).map(e=>e.textContent)"): ms = int((time.time() - t0) * 1000); break
    shot(pg, tag, 'tel412-pesquisa-depois-da-falha')
    rec(tag, 'p15.indice', {'pedidos_na_1a_pesquisa(falha)': n1, 'pedidos_no_fim': hits['n'], 'nomes_1a_pesquisa': nomes1, 'titulo_pt_aparece_ms': ms})
    check(tag, '15: depois de uma falha, a pesquisa seguinte volta a pedir o índice e mostra "Gigantes de Aço"', hits['n'] > n1 and ms is not None)
    ctx.close()


# ---------------------------------------------------------------- 13
def t13(b, base, tag):
    if not SLOW: return
    # a) o catálogo de um serviço nunca responde: mensagem com "Tentar de novo" em vez de "A carregar…" para sempre; o botão volta a pedir e enche
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page(); estado = {'ok': False}
    def hbo(route):
        if estado['ok']: return route.fallback()
        return None
    ctx.route('**/data/hbo-home.json*', hbo)
    pg.goto(base + '/ui/index.html#/servico/hbo'); t0 = time.time(); ms = None; msg = []
    while time.time() - t0 < 30:
        pg.wait_for_timeout(250)
        msg = pg.evaluate("[].slice.call(document.querySelectorAll('.fp-row-msg')).map(e=>e.textContent)")
        if any('Não foi possível carregar' in m for m in msg): ms = int((time.time() - t0) * 1000); break
    botoes = pg.locator('.fp-row-msg .fp-link').count()
    shot(pg, tag, 'tel412-catalogo-pendurado')
    refeito = None
    if botoes:
        estado['ok'] = True; pg.locator('.fp-row-msg .fp-link').first.click(); t1 = time.time()
        while time.time() - t1 < 8:
            pg.wait_for_timeout(200)
            if pg.locator('.fp-top10-item .fp-poster.is-filled').count() > 2: refeito = int((time.time() - t1) * 1000); break
        shot(pg, tag, 'tel412-catalogo-depois-de-tentar-de-novo')
    rec(tag, 'p13.catalogo_pendurado', {'mensagem_ao_fim_de_ms': ms, 'botoes_tentar_de_novo': botoes, 'capas_apos_clicar_ms': refeito, 'limite_observado_s': 30})
    check(tag, '13: catálogo pendurado mostra erro com "Tentar de novo" em < 20 s e o botão recupera', ms is not None and ms < 20000 and botoes > 0 and refeito is not None)
    ctx.close()
    # b) a 1.ª tentativa fica pendurada e a 2.ª responde: recupera sozinho
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page(); c = {'n': 0}
    def meio(route):
        c['n'] += 1
        if c['n'] == 1: return None
        return route.fallback()
    ctx.route('**/data/disney-home.json*', meio)
    # o instante em que o Top 10 enche é medido dentro da página (o relógio do teste pára quando a máquina está ocupada a desenhar)
    pg.add_init_script("window.__fill=0;document.addEventListener('DOMContentLoaded',function(){new MutationObserver(function(){if(!window.__fill&&document.querySelectorAll('.fp-top10-item .fp-poster.is-filled').length>2)window.__fill=Math.round(performance.now())}).observe(document.body,{subtree:true,childList:true,attributes:true,attributeFilter:['class']})})")
    pg.goto(base + '/ui/index.html#/servico/disney'); t0 = time.time(); ms = None
    while time.time() - t0 < 30:
        pg.wait_for_timeout(250)
        ms = pg.evaluate('window.__fill') or None
        if ms: break
    rec(tag, 'p13.recupera_na_2a_tentativa', {'pedidos': c['n'], 'capas_ao_fim_de_ms': ms})
    check(tag, '13: 1.ª tentativa pendurada, 2.ª responde: o serviço enche sozinho em < 12 s', ms is not None and ms < 12000)
    ctx.close()
    # c) ficha (Cinemeta) e conta (api) penduradas rejeitam em vez de ficar pendentes
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page(); home(pg, base)
    ctx.route('**/meta/movie/tt0816692.json', lambda route: None)
    ctx.route('https://api.strem.io/api/getUser', lambda route: None)
    r = pg.evaluate("""async () => {
      const lim = ms => new Promise(r => setTimeout(() => r('pendente'), ms));
      const out = {};
      let t = performance.now();
      out.ficha = await Promise.race([FP.addons.meta('movie', 'tt0816692').then(() => 'ok', e => 'erro'), lim(40000)]); out.ficha_ms = Math.round(performance.now() - t);
      t = performance.now();
      out.conta = await Promise.race([FP.api.getUser().then(() => 'ok', e => 'erro'), lim(40000)]); out.conta_ms = Math.round(performance.now() - t);
      return out;
    }""")
    rec(tag, 'p13.ficha_e_conta_penduradas', r)
    check(tag, '13: ficha pendurada rejeita em < 20 s', r['ficha'] == 'erro' and r['ficha_ms'] < 20000)
    check(tag, '13: conta pendurada rejeita em < 30 s', r['conta'] == 'erro' and r['conta_ms'] < 30000)
    ctx.close()


# ---------------------------------------------------------------- 22
def t22(b, base, tag):
    # Continuar a ver: os cartões ficam, só a barra se põe em dia
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page(); home(pg, base)
    pg.wait_for_selector('.fp-nv-wide'); pg.wait_for_timeout(1200)
    r = pg.evaluate("""() => {
      const a = [].slice.call(document.querySelectorAll('.fp-nv-wide')), imgs = a.map(x => x.querySelector('img')), w0 = a.map(x => x.querySelector('.fp-nv-bar i').style.width);
      const it = FP.store.continueItems()[0]; it.state.timeOffset = it.state.duration * 0.9;
      FP.emit('library');
      const b = [].slice.call(document.querySelectorAll('.fp-nv-wide')), w1 = b.map(x => x.querySelector('.fp-nv-bar i').style.width);
      return {cartoes: a.length, cartoes_mantidos: b.filter(x => a.indexOf(x) >= 0).length, imagens_mantidas: b.filter(x => imgs.indexOf(x.querySelector('img')) >= 0).length, imagens_prontas_depois: b.filter(x => x.querySelector('img.is-ready')).length, barra_antes: w0, barra_depois: w1};
    }""")
    shot(pg, tag, 'tel412-inicio-continuar')
    rec(tag, 'p22.continuar_a_ver', r)
    check(tag, '22: o evento "library" mantém os cartões e imagens do Continuar a ver e atualiza a barra', r['cartoes'] >= 2 and r['cartoes_mantidos'] == r['cartoes'] and r['imagens_mantidas'] == r['cartoes'] and r['barra_antes'] != r['barra_depois'])
    ctx.close()
    # Pesquisa: a grelha cresce sem refazer os cartões
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page()
    pg.add_init_script("window.__cards=0;window.__moved=0;window.__grids=0;function cnt(n){if(n.__s)window.__moved++;else{n.__s=1;window.__cards++}}new MutationObserver(function(ms){ms.forEach(function(m){m.addedNodes.forEach(function(n){if(n.nodeType!==1)return;if(n.classList.contains('fp-s-item'))cnt(n);else if(n.querySelectorAll){n.querySelectorAll('.fp-s-item').forEach(cnt);if(n.classList.contains('fp-s-grid')&&!n.querySelector('.fp-s-skel'))window.__grids++}})})}).observe(document,{childList:true,subtree:true});")
    pg.goto(base + '/ui/index.html#/search?search=inter'); pg.wait_for_timeout(4000)
    r = pg.evaluate("({cartoes_criados: window.__cards, cartoes_movidos_de_sitio: window.__moved, grelhas_criadas: window.__grids, cartoes_no_fim: document.querySelectorAll('.fp-s-item').length})")
    shot(pg, tag, 'tel412-pesquisa-resultados')
    rec(tag, 'p22.pesquisa', r)
    check(tag, '22: a pesquisa cria cada cartão uma só vez e uma só grelha', r['cartoes_criados'] <= r['cartoes_no_fim'] + 2 and r['grelhas_criadas'] == 1 and r['cartoes_no_fim'] > 0)
    ctx.close()
    # voltar à app horas depois: atualiza biblioteca e addons (no máximo de 5 em 5 minutos)
    ctx, st = mk(b, 'tel412'); pg = ctx.new_page(); reqs = []
    pg.on('request', lambda r: reqs.append(r.url.split('/api/')[1]) if '/api/' in r.url and r.url.startswith('https://api.strem.io') else None)
    pg.add_init_script("window.__skew=0;(function(){var N=Date.now;Date.now=function(){return N.call(Date)+window.__skew}})();")
    home(pg, base)
    n0 = len(reqs)
    ev = "(function(skew){window.__skew+=skew;Object.defineProperty(document,'hidden',{configurable:true,get:function(){return false}});document.dispatchEvent(new Event('visibilitychange'))})"
    pg.evaluate(ev + "(60000)"); pg.wait_for_timeout(800); n1 = len(reqs)       # só 1 minuto: não atualiza
    pg.evaluate(ev + "(360000)"); pg.wait_for_timeout(1200); n2 = len(reqs)     # 6 minutos depois: atualiza
    pg.evaluate(ev + "(1000)"); pg.wait_for_timeout(800); n3 = len(reqs)        # logo a seguir: não repete
    rec(tag, 'p22.voltar_a_vista', {'pedidos_apos_1min': n1 - n0, 'pedidos_apos_6min': n2 - n1, 'pedidos_logo_a_seguir': n3 - n2})
    check(tag, '22: ao voltar à vista depois de 6 min atualiza biblioteca e addons; antes disso e logo a seguir não', n1 - n0 == 0 and n2 - n1 >= 2 and n3 - n2 == 0)
    ctx.close()


# ---------------------------------------------------------------- arranque (fluidez, sem regressões)
def _arranque_uma_vez(b, prof, base):
    ctx, st = mk(b, prof); pg = ctx.new_page(); reqs = []
    pg.on('request', lambda r: reqs.append(r.url))
    cdp = ctx.new_cdp_session(pg); cdp.send('Emulation.setCPUThrottlingRate', {'rate': 4})
    pg.add_init_script("window.__lt=[];try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt.push(Math.round(e.duration))})}).observe({entryTypes:['longtask']})}catch(e){}")
    pg.goto(base + '/ui/index.html#/'); pg.wait_for_selector('.fp-nv-svc'); pg.wait_for_timeout(2500)
    m = pg.evaluate("({interativo_ms: Math.round(performance.getEntriesByName('fp-interactive')[0].startTime), tarefas_longas_ms: window.__lt.reduce(function(a,b){return a+b},0), maior_tarefa_ms: Math.max.apply(null,[0].concat(window.__lt))})")
    m['pedidos_do_site'] = len([u for u in reqs if 'localhost' in u]); ctx.close()
    return m


_ARR = {}
def tstart(b, base, tag):
    """arranque a CPU 4x, antes e depois INTERCALADOS (a mesma máquina, o mesmo momento) e a mediana de ROUNDS voltas"""
    if ENGINE != 'chromium': return
    rounds = int(os.environ.get('ROUNDS', '5'))
    if tag == 'antes':
        for prof in ('tel412', 'mac1440'):
            vals = {'antes': [], 'depois': []}
            for i in range(rounds):
                for t, bs in (('antes', BASE_OLD), ('depois', BASE_NEW)): vals[t].append(_arranque_uma_vez(b, prof, bs))
            for t in ('antes', 'depois'): _ARR[(prof, t)] = {k: sorted(v[k] for v in vals[t])[rounds // 2] for k in vals[t][0]}
    for prof in ('tel412', 'mac1440'):
        med = _ARR[(prof, tag)]
        rec(tag, 'arranque.%s.CPU4x(mediana de %d, intercaladas)' % (prof, rounds), med)
        if tag == 'depois':
            base_ = _ARR[(prof, 'antes')]
            check(tag, 'arranque (%s): interativo < 1500 ms a CPU 4x e sem piorar mais de 15%% face à main' % prof, med['interativo_ms'] < 1500 and med['interativo_ms'] <= base_['interativo_ms'] * 1.15 + 20)


TESTS = [('8', t8), ('9', t9), ('10', t10), ('23', t23), ('15', t15), ('13', t13), ('22', t22), ('arranque', tstart)]

if __name__ == '__main__':
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        for name, fn in TESTS:
            if ONLY and name not in ONLY: continue
            print('== prova %s (%s)' % (name, ENGINE), flush=True)
            for tag, base in (('antes', BASE_OLD), ('depois', BASE_NEW)):
                try: fn(b, base, tag)
                except Exception as e:
                    rec(tag, 'ERRO.' + name, str(e)[:300]); check(tag, name + ': a prova correu sem exceção', False)
        b.close()
    json.dump({'motor': ENGINE, 'resultados': R, 'verificacoes': [{'nome': n, 'ok': o} for n, o in CHECKS]}, open(os.path.join(OUT, 'resultado.json'), 'w'), ensure_ascii=False, indent=1)
    falhas = [n for n, o in CHECKS if not o]
    with open(os.path.join(OUT, 'resultado.txt'), 'w', encoding='utf-8') as f:
        f.write('Verificações do "depois" (%s): %d de %d passam\n' % (ENGINE, len(CHECKS) - len(falhas), len(CHECKS)))
        for n, o in CHECKS: f.write(('  OK    ' if o else '  FALHA ') + n + '\n')
        f.write('\nMedições (antes = main, depois = este ramo)\n')
        for k in sorted(set(R['antes']) | set(R['depois'])):
            f.write('%s\n    antes : %s\n    depois: %s\n' % (k, json.dumps(R['antes'].get(k), ensure_ascii=False), json.dumps(R['depois'].get(k), ensure_ascii=False)))
    print(open(os.path.join(OUT, 'resultado.txt'), encoding='utf-8').read())
    sys.exit(1 if falhas else 0)
