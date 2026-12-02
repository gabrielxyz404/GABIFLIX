#!/usr/bin/env python3
"""Experimentos de CSS/JS na rolagem do catálogo: exp.py BASE 'css1' 'css2' ... (cada um é injetado e medido)"""
import sys
base = sys.argv[1]; exps = sys.argv[2:]
sys.argv = [sys.argv[0], base, '/tmp/claude-0/exp-out']
exec(open(__file__.replace('exp.py', 'perf.py')).read().split("with sync_playwright() as p:")[0])
with sync_playwright() as p:
    for e in [''] + exps:
        rs = []
        for _ in range(2):
            b = p.chromium.launch(args=['--no-sandbox']); ctx = b.new_context(locale='pt-PT', **PERFIS[os.environ.get('PERFIL','telefone')]); setup(ctx); ctx.add_init_script(INIT)
            pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg); cdp.send('Emulation.setCPUThrottlingRate', {'rate': CPU})
            pg.goto(base, wait_until='commit'); pg.wait_for_function('window.__seen && window.__seen.home', timeout=120000); pg.wait_for_timeout(2000)
            pg.evaluate("(()=>{const c=document.querySelector('.gf-nv-svc, .gf-card');c&&c.click()})()"); pg.wait_for_timeout(3500)
            if e: pg.add_style_tag(content=e); pg.wait_for_timeout(300)
            r = rolar(pg, cdp, os.environ.get('PERFIL','telefone'), 4000); rs.append(r); b.close()
        print((e or 'BASE')[:90].ljust(90), [(r['frames'], r['over25'], r['p95']) for r in rs])
