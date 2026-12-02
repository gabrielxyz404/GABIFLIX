#!/usr/bin/env python3
"""Perfil do arranque: trace de carregamento até a Início aparecer. Uso: trace_start.py BASE [CPU=4] [perfil=telefone]"""
import sys, json, collections
base = sys.argv[1]; cpu = sys.argv[2] if len(sys.argv) > 2 else '4'; perfil = sys.argv[3] if len(sys.argv) > 3 else 'telefone'
sys.argv = [sys.argv[0], base, '/tmp/claude-0/trace-out', cpu]
exec(open(__file__.replace('trace_start.py', 'perf.py')).read().split("with sync_playwright() as p:")[0])
with sync_playwright() as p:
    b = p.chromium.launch(args=['--no-sandbox']); ctx = b.new_context(locale='pt-PT', **PERFIS[perfil]); setup(ctx); ctx.add_init_script(INIT)
    pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg); cdp.send('Emulation.setCPUThrottlingRate', {'rate': CPU})
    b.start_tracing(page=pg, path='/tmp/claude-0/trace_s.json', categories=['devtools.timeline', 'disabled-by-default-devtools.timeline', 'v8', 'v8.wasm', 'blink', 'loading'])
    pg.goto(base, wait_until='commit'); pg.wait_for_function('window.__seen && window.__seen.home', timeout=120000)
    print('inicio_ms', pg.evaluate('window.__seen.home')); pg.wait_for_timeout(1500)
    b.stop_tracing()
ev = json.load(open('/tmp/claude-0/trace_s.json')); ev = ev['traceEvents'] if isinstance(ev, dict) else ev
nav = min(e['ts'] for e in ev if e.get('name') == 'navigationStart' or e.get('name') == 'ResourceSendRequest')
rows = []
for e in ev:
    if e.get('ph') == 'X' and e.get('dur', 0) > 15000 and e.get('name') in ('EvaluateScript', 'v8.compile', 'v8.run', 'FunctionCall', 'ParseHTML', 'RunTask', 'v8.wasm.compileModule', 'v8.wasm.streamFromResponseCallback', 'v8.wasm.moduleCompile', 'CompileCode', 'MinorGC', 'MajorGC', 'Layout', 'UpdateLayoutTree', 'Paint', 'XHRReadyStateChange', 'TimerFire', 'FireAnimationFrame', 'v8.callFunction') and e.get('tid') == [x for x in ev if x.get('name') == 'thread_name' and x['args'].get('name') == 'CrRendererMain'][0]['tid'] if False else False:
        pass
main = [x for x in ev if x.get('name') == 'thread_name' and x['args'].get('name') == 'CrRendererMain']
tids = {(x['pid'], x['tid']) for x in main}
for e in ev:
    if e.get('ph') == 'X' and (e.get('pid'), e.get('tid')) in tids and e.get('dur', 0) > 12000 and e['name'] != 'RunTask':
        a = e.get('args', {}); d = a.get('data', {}) if isinstance(a, dict) else {}
        rows.append(((e['ts'] - nav) / 1000, e['dur'] / 1000, e['name'], (d.get('url') or d.get('fileName') or d.get('functionName') or '')[-60:]))
rows.sort()
for r in rows[:70]: print('%8.0f +%6.0f ms  %-26s %s' % r)
