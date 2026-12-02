#!/usr/bin/env python3
"""Perfil de rolagem: grava um trace do Chromium enquanto rola o catálogo e lista o que mais custa na thread principal.
Uso: trace.py BASE [CPU=4] [rota_hash]"""
import sys, json, re, collections
sys.argv = [sys.argv[0], sys.argv[1], '/tmp/claude-0/trace-out'] + sys.argv[2:]
exec(open(__file__.replace('trace.py', 'perf.py')).read().split("with sync_playwright() as p:")[0])
ROTA = sys.argv[4] if len(sys.argv) > 4 else None
with sync_playwright() as p:
    b = p.chromium.launch(args=['--no-sandbox']); ctx = b.new_context(locale='pt-PT', **PERFIS[os.environ.get('PERFIL','telefone')]); setup(ctx); ctx.add_init_script(INIT)
    pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg); cdp.send('Emulation.setCPUThrottlingRate', {'rate': CPU})
    pg.goto(BASE, wait_until='commit'); pg.wait_for_function('window.__seen && window.__seen.home', timeout=120000); pg.wait_for_timeout(2500)
    pg.evaluate("(()=>{const c=document.querySelector('.gf-nv-svc, .gf-card');c&&c.click()})()"); pg.wait_for_timeout(3500)
    b.start_tracing(page=pg, path='/tmp/claude-0/trace.json', categories=['devtools.timeline', 'disabled-by-default-devtools.timeline', 'v8', 'blink'])
    r = rolar(pg, cdp, os.environ.get('PERFIL','telefone'), 4000); print(r)
    b.stop_tracing()
ev = json.load(open('/tmp/claude-0/trace.json')); ev = ev['traceEvents'] if isinstance(ev, dict) else ev
agg = collections.Counter(); cnt = collections.Counter()
for e in ev:
    if e.get('ph') == 'X' and 'dur' in e and e.get('name') in ('UpdateLayoutTree', 'Layout', 'Paint', 'PrePaint', 'Layerize', 'Commit', 'FunctionCall', 'EvaluateScript', 'RunTask', 'ImageDecodeTask', 'Decode Image', 'Rasterize', 'RasterTask', 'ParseHTML', 'UpdateLayer', 'HitTest', 'EventDispatch', 'FireAnimationFrame', 'v8.run', 'ScheduleStyleRecalculation', 'StyleRecalc'):
        agg[e['name']] += e['dur']; cnt[e['name']] += 1
for k, v in agg.most_common(15): print(f'{k:28s} {v/1000:9.1f} ms  x{cnt[k]}')
