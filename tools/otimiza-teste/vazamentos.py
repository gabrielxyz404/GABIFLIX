#!/usr/bin/env python3
"""Procura vazamentos: repete N vezes (Início -> serviço -> abas -> título -> voltar) e compara nós do DOM, ouvintes de eventos e heap do JS (depois de forçar o GC)
entre a 1.ª rodada (já aquecida) e a última. Falha se crescerem além do limite. Uso: vazamentos.py BASE [N=25] [perfil=telefone]"""
import sys, json
base = sys.argv[1]; n = int(sys.argv[2]) if len(sys.argv) > 2 else 25; perfil = sys.argv[3] if len(sys.argv) > 3 else 'telefone'
sys.argv = [sys.argv[0], base, '/tmp/claude-0/vaz', '1']
exec(open(__file__.replace('vazamentos.py', 'perf.py')).read().split("with sync_playwright() as p:")[0])
def medir(pg, cdp):
    cdp.send('HeapProfiler.collectGarbage'); pg.wait_for_timeout(300); cdp.send('HeapProfiler.collectGarbage')
    m = {x['name']: x['value'] for x in cdp.send('Performance.getMetrics')['metrics']}
    return {'nos': int(m['Nodes']), 'ouvintes': int(m['JSEventListeners']), 'heap_kb': round(m['JSHeapUsedSize'] / 1024)}
with sync_playwright() as p:
    b = p.chromium.launch(args=['--no-sandbox']); ctx = b.new_context(locale='pt-PT', **PERFIS[perfil]); setup(ctx); ctx.add_init_script(INIT)
    pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg); cdp.send('Performance.enable'); erros = []
    pg.on('pageerror', lambda e: erros.append(str(e)[:160]))
    pg.on('console', lambda m: erros.append(m.text[:160]) if m.type == 'error' and 'Failed to load resource' not in m.text and 'Unable to post' not in m.text else None)
    pg.goto(base); pg.wait_for_function('window.__seen && window.__seen.home', timeout=60000); pg.wait_for_timeout(1500)
    amostras = []
    for i in range(n):
        pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(500)
        pg.evaluate("(()=>{const c=document.querySelectorAll('.gf-nv-svc, .gf-card')[i%%3];c&&c.click()})()".replace('i%%3', str(i % 3))); pg.wait_for_timeout(900)
        for t in ('Filmes', 'Séries', 'Início'):
            pg.evaluate("t=>{const b=[...document.querySelectorAll('#gf-home .gf-tabs button, #gf-home [role=tab]')].find(x=>x.textContent.trim()===t);b&&b.click()}", t); pg.wait_for_timeout(500)
        pg.evaluate("location.hash='#/detail/movie/tt0816692'"); pg.wait_for_timeout(1200)
        pg.evaluate("location.hash='#/search?search=ma'"); pg.wait_for_timeout(900)
        pg.evaluate("history.back()"); pg.wait_for_timeout(300)
        if i in (2, n - 1): amostras.append((i, medir(pg, cdp)))
    a, z = amostras[0][1], amostras[-1][1]
    print(json.dumps({'rodada_%d' % amostras[0][0]: a, 'rodada_%d' % amostras[-1][0]: z}, indent=1))
    cresc = {k: z[k] - a[k] for k in a}; print('crescimento', cresc, 'erros', erros[:5])
    ok = cresc['nos'] < 400 and cresc['ouvintes'] < 400 and cresc['heap_kb'] < 6000
    print('VAZAMENTO' if not ok else 'sem vazamento'); sys.exit(0 if ok and not erros else 1)
