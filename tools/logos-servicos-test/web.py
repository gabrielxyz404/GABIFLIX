"""Provas dos logótipos dos serviços (web: telemóvel e Mac), com Chromium e WebKit.
Três versões servidas por HTTP:  BASE (nova, com privado/servicos/), BASE_SEM (a nova sem a pasta: prova do recurso para as letras/nomes) e BASE_OLD (a main de antes).
Para cada perfil (telemóvel 412 DPR3, Mac 1280 DPR2 e Mac 1440 DPR2) tira capturas do Início, do destaque (rótulo «EM ALTA NO ...»), do foco e das páginas de serviço,
mede CLS (Chromium: PerformanceObserver; WebKit não tem layout-shift, por isso nos dois motores também mede a geometria quadro a quadro: nada se mexe depois do primeiro quadro)
e conta erros da consola. Só usa dados inventados (mocks de ../ui-propria-test). Uso:
  ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 BASE_SEM=http://localhost:8097 BASE_OLD=http://localhost:8098 python3 web.py"""
import json, os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'ui-propria-test'))
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors

ENGINE = os.environ.get('ENGINE', 'chromium'); OUT = os.environ.get('OUT', '/tmp/logos-out'); os.makedirs(OUT, exist_ok=True)
VERSIONS = {'novo': os.environ.get('BASE', 'http://localhost:8099'), 'sem': os.environ.get('BASE_SEM', ''), 'antes': os.environ.get('BASE_OLD', '')}
PROFILES = dict(PROFILES)
PROFILES['telemovel'] = dict(PROFILES['phone'], device_scale_factor=3)
PROFILES['mac1440'] = dict(PROFILES['mac'], device_scale_factor=2)
PROFILES['mac1280'] = dict(PROFILES['mac'], viewport={'width': 1280, 'height': 800}, device_scale_factor=2)
APP = {'telemovel': True, 'mac1440': True, 'mac1280': True}
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
INIT = r"""
(function(){var si=window.setInterval;window.setInterval=function(f,t){return t===8000?0:si.apply(window,arguments)};
window.__cls=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}
// tamanho (largura e altura) quadro a quadro das caixas que recebem os logótipos (serviços, rótulo do destaque, cabeçalho do serviço): nada pode crescer nem encolher quando o logótipo entra. A posição pode mudar com a página (o Início já desce quando o Continuar a ver chega: está na main)
window.__geo={};window.__geoMax=0;window.__geoN=0;
function key(e,i){return e.className.toString().split(' ')[0]+'#'+i}
function tick(){
  var els=[].slice.call(document.querySelectorAll('.fp-nv-svc,.fp-nv-tag,.fp-svc-name,.fp-svc-head'));
  var cnt={};
  els.forEach(function(e){var k=e.className.toString().split(' ')[0];cnt[k]=(cnt[k]||0)+1;var r=e.getBoundingClientRect();if(!r.width||!r.height)return;if(k==='fp-nv-svc'){var sc=r.width/e.offsetWidth;r={left:r.left,top:r.top,width:r.width/sc,height:r.height/sc}}var id=k+'#'+cnt[k],v=[r.left,r.top,r.width,r.height].map(function(x){return Math.round(x*100)/100});
    var o=window.__geo[id];if(!o){window.__geo[id]=v;window.__geoN++}else{var d=Math.max(Math.abs(o[2]-v[2]),Math.abs(o[3]-v[3]));if(d>window.__geoMax){window.__geoMax=d;window.__geoWho=id+' '+o.join(',')+' -> '+v.join(',')}}});
  requestAnimationFrame(tick)}
requestAnimationFrame(tick);})();
"""
results = []
TOLS = {'telemovel': 0.0005}  # por perfil; o Mac tem o primeiro serviço focado ao abrir e o halo do foco (pintado fora da caixa) conta quando a secção desce por o Continuar a ver chegar (o salto já existe na main: 0,046)

def check(name, ok, info=''):
    results.append({'nome': name, 'ok': bool(ok), 'info': str(info)[:300]}); print(('OK   ' if ok else 'FALHA'), name, str(info)[:200], flush=True)

def open_ctx(b, prof):
    kw = dict(PROFILES[prof]); kw['locale'] = 'pt-PT'; kw['service_workers'] = 'block'
    ctx = b.new_context(**kw); ctx.add_init_script(NATIVE_JS)
    st = mocks.State(); mocks.install(ctx, st)
    ctx.add_init_script(AUTH); ctx.add_init_script(INIT)
    return ctx

def split_shadows(v):
    out, d, cur = [], 0, ''
    for ch in v:
        if ch == '(': d += 1
        if ch == ')': d -= 1
        if ch == ',' and d == 0: out.append(cur); cur = ''
        else: cur += ch
    return out + [cur]

def scale_of(m):
    try: return round(float(m.split('(')[1].split(',')[0]), 3)
    except Exception: return 1.0

def clip_row(pg):
    r = pg.evaluate("(function(){var r=document.querySelector('.fp-nv-svcs').getBoundingClientRect();return [r.left,r.top,r.width,r.height]})()")
    return {'x': max(r[0] - 30, 0), 'y': max(r[1] - 40, 0), 'width': min(r[2] + 60, pg.viewport_size['width'] - max(r[0] - 30, 0)), 'height': r[3] + 80}

def settle(pg, ms=1800): pg.wait_for_timeout(ms)

def run(b, ver, base, prof):
    tag = f'{ver}-{prof}-{ENGINE}'; errs = []; info = {}
    ctx = open_ctx(b, prof); pg = ctx.new_page(); collect_errors(pg, errs)
    pg.goto(base + '/ui/index.html#/', wait_until='load')
    pg.wait_for_selector('.fp-nv-svc', timeout=30000, state='attached')
    pg.wait_for_selector('.fp-nv-title', timeout=30000)
    pg.wait_for_function("(function(){var i=document.querySelector('.fp-nv-img img');return i&&i.complete&&i.naturalWidth>0})()", timeout=30000)
    settle(pg, 2500)
    n_svc = pg.evaluate("document.querySelectorAll('.fp-nv-svc').length")
    n_img = pg.evaluate("document.querySelectorAll('.fp-nv-svc img.fp-lg').length")
    n_ok = pg.evaluate("[].filter.call(document.querySelectorAll('.fp-nv-svc img.fp-lg'),function(i){return i.complete&&i.naturalWidth>0}).length")
    txt = pg.evaluate("[].map.call(document.querySelectorAll('.fp-nv-svc'),function(b){var d=b.querySelector('.fp-nv-dot');return (d?d.textContent:b.textContent).trim()})")
    info.update(servicos=n_svc, logos=n_img, logos_carregados=n_ok, textos=txt)
    pg.screenshot(path=f'{OUT}/{tag}-inicio.png')
    if prof != 'telemovel':
        # tamanho só com o rato em cima (ou com o teclado): ao abrir, com o rato fora, depois de abrir um serviço e voltar, e com Tab
        sc = "(function(){return [].map.call(document.querySelectorAll('.fp-nv-svc'),function(e){return +(e.getBoundingClientRect().width/e.offsetWidth).toFixed(3)})})()"
        info['esc_abrir'] = pg.evaluate(sc); info['foco_ao_abrir'] = pg.evaluate("document.activeElement&&document.activeElement.className||''")
        pg.mouse.move(2, 2); settle(pg, 300); info['esc_rato_fora'] = pg.evaluate(sc)
        c1 = pg.evaluate("(function(){var r=document.querySelectorAll('.fp-nv-svc')[1].getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()")
        pg.mouse.move(c1[0], c1[1]); settle(pg, 450); info['esc_hover_disney'] = pg.evaluate(sc)
        pg.mouse.move(2, 2); settle(pg, 450); info['esc_depois_hover'] = pg.evaluate(sc)
        pg.mouse.move(c1[0], c1[1]); pg.mouse.down(); pg.mouse.up(); settle(pg, 1200)
        pg.evaluate("history.back()"); pg.wait_for_selector('.fp-nv-svc', timeout=20000); pg.mouse.move(2, 2); settle(pg, 1500); info['esc_voltar_inicio'] = pg.evaluate(sc)
        pg.keyboard.press('Tab'); settle(pg, 450)
        info['tab_foco_em'] = pg.evaluate("document.activeElement.getAttribute('data-service')||document.activeElement.className")
        for _ in range(40):
            if pg.evaluate("document.activeElement.classList.contains('fp-nv-svc')"): break
            pg.keyboard.press('Tab'); settle(pg, 150)
        settle(pg, 450); info['esc_tab'] = pg.evaluate(sc)
        pg.mouse.move(60, 60); pg.mouse.move(80, 70); settle(pg, 450); info['esc_tab_depois_rato'] = pg.evaluate(sc)
        pg.evaluate("document.activeElement.blur()")
    # o destaque do Disney+ («EM ALTA NO ...»): segundo ponto do paginador
    try:
        info['geo_inicio'] = pg.evaluate('window.__geoMax'); pg.evaluate("document.querySelectorAll('.fp-nv-pg')[1].click()"); settle(pg, 1800)
        pg.screenshot(path=f'{OUT}/{tag}-destaque-disney.png')
        info['tag_disney'] = pg.evaluate("(function(){var t=document.querySelector('.fp-nv-tag');return {texto:t.textContent.trim(),logo:!!t.querySelector('img.fp-lg')}})()")
    except Exception as e: info['tag_disney'] = 'erro ' + str(e)[:100]
    # foco: no Mac as setas andam pelos serviços (o foco visível sai do teclado)
    if prof != 'telemovel':
        pg.evaluate("document.querySelector('.fp-nv-svc').focus()")
        pg.keyboard.press('ArrowRight'); settle(pg, 500)
        pg.screenshot(path=f'{OUT}/{tag}-foco-disney.png')
        info['foco_em'] = pg.evaluate("(document.activeElement.getAttribute('data-service'))")
        # foco por teclado: cresce 10 %, sem aro branco e sem sombra por fora (a cor fica por dentro do mosaico)
        fo = pg.evaluate("(function(){var a=document.activeElement,c=getComputedStyle(a);return {sombra:c.boxShadow,matriz:c.transform}})()")
        info['foco_sombra'] = fo['sombra']; info['foco_matriz'] = fo['matriz']
        info['foco_sem_sombra_por_fora'] = all('inset' in p or p.strip() == 'none' for p in split_shadows(fo['sombra'])) and 'rgb(255, 255, 255) 0px 0px 0px 3px' not in fo['sombra']
        info['foco_escala'] = scale_of(fo['matriz'])
        # rato: hover no Netflix (primeiro mosaico): 1.1, sem sombra por fora, o layout dos vizinhos e da fila não se mexe, CLS não sobe
        pg.evaluate("document.activeElement.blur()"); pg.mouse.move(5, 5); settle(pg, 400)
        lay = "(function(){return [].map.call(document.querySelectorAll('.fp-nv-svc,.fp-nv-row,.fp-nv-cw,.fp-nv-hero'),function(e){return [e.offsetLeft,e.offsetTop,e.offsetWidth,e.offsetHeight]})})()"
        lay0 = pg.evaluate(lay); cls0 = pg.evaluate('window.__cls')
        bx = pg.evaluate("(function(){var r=document.querySelector('.fp-nv-svc').getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2]})()")
        pg.screenshot(path=f'{OUT}/{tag}-repouso-netflix.png', clip=clip_row(pg))
        pg.mouse.move(bx[0], bx[1]); settle(pg, 500)
        ho = pg.evaluate("(function(){var a=document.querySelector('.fp-nv-svc'),c=getComputedStyle(a),r=a.getBoundingClientRect();return {sombra:c.boxShadow,matriz:c.transform,w:r.width,ow:a.offsetWidth}})()")
        pg.screenshot(path=f'{OUT}/{tag}-hover-netflix.png', clip=clip_row(pg))
        info['hover_escala'] = scale_of(ho['matriz']); info['hover_sombra'] = ho['sombra']
        info['hover_sem_sombra_por_fora'] = all('inset' in p or p.strip() == 'none' for p in split_shadows(ho['sombra']))
        info['hover_layout_igual'] = pg.evaluate(lay) == lay0
        info['hover_cls_delta'] = round(pg.evaluate('window.__cls') - cls0, 5)
        pg.mouse.move(5, 5); settle(pg, 300); pg.evaluate('window.__geo={};window.__geoMax=0')
    else:
        ps = pg.evaluate("[].map.call(document.querySelectorAll('.fp-nv-dot'),function(d){return getComputedStyle(d).boxShadow})")
        info['tel_sem_sombra_por_fora'] = all(all('inset' in q or q.strip() == 'none' for q in split_shadows(x)) for x in ps)
        pg.screenshot(path=f'{OUT}/{tag}-repouso-servicos.png', clip=clip_row(pg))
    # páginas de serviço
    for sid in ('disney', 'globoplay', 'cinemateca'):
        pg.evaluate('window.__geo={};window.__geoMax=0');
        pg.evaluate(f"location.hash='#/servico/{sid}'"); pg.wait_for_selector('.fp-svc-name', timeout=20000); settle(pg, 1500)
        pg.screenshot(path=f'{OUT}/{tag}-servico-{sid}.png', clip={'x': 0, 'y': 0, 'width': PROFILES[prof]['viewport']['width'], 'height': 260})
        info['geo_servico_' + sid] = pg.evaluate('window.__geoMax')
        info['servico_' + sid] = pg.evaluate("(function(){var n=document.querySelector('.fp-svc-name');return {logo:!!n.querySelector('img.fp-lg'),texto:n.textContent.trim()}})()")
    info['cls'] = pg.evaluate('window.__cls'); info['geo_max_px'] = max(info['geo_inicio'], info['geo_servico_disney'], info['geo_servico_globoplay'], info['geo_servico_cinemateca']); info['geo_quem'] = pg.evaluate('window.__geoWho || ""'); info['geo_n'] = pg.evaluate('window.__geoN')
    info['erros'] = errs
    ctx.close(); return info

def main():
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        allr = {}
        for prof in ('telemovel', 'mac1440', 'mac1280'):
            allr[prof] = {}
            for ver, base in VERSIONS.items():
                if not base: continue
                print('==', prof, ver, ENGINE, flush=True)
                try: allr[prof][ver] = run(b, ver, base, prof)
                except Exception as e:
                    import traceback; traceback.print_exc(); allr[prof][ver] = {'erro': str(e)[:300]}
            n = allr[prof].get('novo', {}); s = allr[prof].get('sem', {})
            if n and 'erro' not in n:
                check(f'{prof}: 9 logótipos carregados (versão nova)', n['servicos'] == 9 and n['logos'] == 9 and n['logos_carregados'] == 9, f"{n['servicos']} serviços, {n['logos']} logótipos, {n['logos_carregados']} carregados")
                ant = allr[prof].get('antes', {}).get('cls')
                check(f'{prof}: CLS sem acréscimo em relação à main (telemóvel: igual; Mac: até 0,012, o halo do foco inicial a descer com o Início)', ant is not None and n['cls'] <= ant + TOLS.get(prof, 0.012), f"novo={n['cls']:.4f} main={ant if ant is None else round(ant, 4)}")
                check(f'{prof}: tamanho das caixas quieto quadro a quadro', n['geo_max_px'] == 0, f"máx {n['geo_max_px']} px {n['geo_quem']} ({n['geo_n']} caixas)")
                check(f'{prof}: sem erros na consola', not n['erros'], n['erros'][:3])
                check(f'{prof}: rótulo EM ALTA NO com logótipo', isinstance(n['tag_disney'], dict) and n['tag_disney']['logo'], n['tag_disney'])
                check(f'{prof}: páginas de serviço com logótipo', all(n['servico_' + k]['logo'] for k in ('disney', 'globoplay', 'cinemateca')), [n['servico_' + k] for k in ('disney', 'globoplay', 'cinemateca')])
                if prof == 'telemovel': check('telemovel: sem sombra nem cor por fora dos mosaicos', n.get('tel_sem_sombra_por_fora'), '')
                if prof != 'telemovel':
                    um = lambda l: all(abs(v - 1) < 0.01 for v in l)
                    check(f'{prof}: ao abrir nenhum mosaico aumentado e sem foco automático', um(n['esc_abrir']) and um(n['esc_rato_fora']) and 'fp-nv-svc' not in n['foco_ao_abrir'], (n['esc_abrir'], n['foco_ao_abrir']))
                    check(f'{prof}: hover no Disney: só o Disney a 1.1; rato fora: todos a 1', abs(n['esc_hover_disney'][1] - 1.1) < 0.012 and sum(1 for v in n['esc_hover_disney'] if abs(v - 1) > 0.01) == 1 and um(n['esc_depois_hover']), (n['esc_hover_disney'], n['esc_depois_hover']))
                    check(f'{prof}: depois de abrir um serviço e voltar ao Início nenhum aumentado', um(n['esc_voltar_inicio']), n['esc_voltar_inicio'])
                    check(f'{prof}: com Tab o focado cresce 1.1; ao mexer o rato deixa de crescer', sum(1 for v in n['esc_tab'] if abs(v - 1.1) < 0.012) == 1 and um(n['esc_tab_depois_rato']), (n['esc_tab'], n['esc_tab_depois_rato']))
                    check(f'{prof}: foco por teclado no Disney+: escala 1.1, sem aro branco nem sombra por fora', n.get('foco_em') == 'disney' and n.get('foco_sem_sombra_por_fora') and n.get('foco_escala') == 1.1, (n.get('foco_em'), n.get('foco_escala'), n.get('foco_sombra')))
                    check(f'{prof}: hover no Netflix: escala 1.1, sem sombra por fora, layout igual, CLS 0', n.get('hover_escala') == 1.1 and n.get('hover_sem_sombra_por_fora') and n.get('hover_layout_igual') and n.get('hover_cls_delta') == 0, (n.get('hover_escala'), n.get('hover_layout_igual'), n.get('hover_cls_delta'), n.get('hover_sombra')))
            if s and 'erro' not in s:
                letras = s['textos']
                check(f'{prof}: sem a pasta, volta às letras/nomes (só fica o logótipo do CineTime, que é nosso)', s['logos'] == 1 and all(t for t in letras[:8]), f"logos={s['logos']} textos={letras}")
                check(f'{prof}: sem a pasta, rótulo EM ALTA NO só com texto', isinstance(s['tag_disney'], dict) and not s['tag_disney']['logo'] and 'DISNEY+' in s['tag_disney']['texto'], s['tag_disney'])
                ant = allr[prof].get('antes', {}).get('cls')
                check(f'{prof}: sem a pasta, CLS igual ao da main, caixas quietas e sem erros', ant is not None and s['cls'] <= ant + TOLS.get(prof, 0.012) and s['geo_max_px'] == 0 and not s['erros'], f"cls={s['cls']:.4f} main={ant if ant is None else round(ant, 4)} geo={s['geo_max_px']} erros={s['erros'][:2]}")
        b.close()
    json.dump({'motor': ENGINE, 'resultados': allr, 'verificacoes': results}, open(f'{OUT}/web-{ENGINE}.json', 'w'), indent=1, ensure_ascii=False)
    bad = [r for r in results if not r['ok']]
    print('RESUMO', len(results) - len(bad), 'ok,', len(bad), 'falhas')
    sys.exit(1 if bad else 0)

if __name__ == '__main__': main()
