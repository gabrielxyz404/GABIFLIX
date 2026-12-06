#!/usr/bin/env python3
"""Junta as medições antes/depois numa tabela e faz as capturas lado a lado (antes | depois). Uso: comparar.py PASTA"""
import sys, os, json, glob
pasta = sys.argv[1]
def carrega(n):
    try: return json.load(open(f'{pasta}/metricas-{n}.json'))
    except Exception: return None
a, d = carrega('antes'), carrega('depois')
L = []
if a and d:
    L += ['| medida | antes | depois | variação |', '|---|---|---|---|']
    def lin(nome, x, y, un='ms'):
        if x is None or y is None: L.append(f'| {nome} | {x} | {y} | |'); return None
        v = y - x; pct = f'{100 * v / x:+.0f} %' if x else ''
        L.append(f'| {nome} | {x} {un} | {y} {un} | {v:+} {un} ({pct}) |'); return v
    v1 = lin('ficha exibida, arranque frio (mediana)', a['frio'].get('exibida_mediana'), d['frio'].get('exibida_mediana'))
    v2 = lin('ficha exibida, já com a app aberta (mediana)', a['quente'].get('exibida_mediana'), d['quente'].get('exibida_mediana'))
    v3 = lin('dados prontos, já com a app aberta (mediana)', a['quente'].get('dados_mediana'), d['quente'].get('dados_mediana'))
    for k in ('botoes', 'paginas'):
        qa, qd = a['quadros'].get(k), d['quadros'].get(k)
        if qd: lin(f'quadros lentos ao navegar ({k})', (qa or {}).get('pct_lentos'), qd.get('pct_lentos'), '%')
    fa, fd = a.get('fontes') or {}, d.get('fontes') or {}
    if fd:
        lin('janela das fontes abre (mediana, do OK à janela)', fa.get('janela_mediana'), fd.get('janela_mediana'))
        lin('lista de fontes visível (mediana, do OK à 1a lista)', fa.get('lista_mediana'), fd.get('lista_mediana'))
        for k in ('fontes-vertical', 'fontes-horizontal'):
            qa, qd = a['quadros'].get(k), d['quadros'].get(k)
            if qd: lin(f'quadros lentos na janela das fontes ({k})', (qa or {}).get('pct_lentos'), qd.get('pct_lentos'), '%')
    sa, sd = a.get('semelhantes') or {}, d.get('semelhantes') or {}
    for k, rot in (('primeira', '1.a vez, sem cache'), ('repetida', 'repetida')):
        qa, qd = sa.get(k) or {}, sd.get(k) or {}
        if qd:
            lin(f'Semelhantes ({rot}): fila montada, do toque (mediana)', qa.get('fila_mediana'), qd.get('fila_mediana'))
            lin(f'Semelhantes ({rot}): fila montada, depois da ficha completa (mediana)', qa.get('fila_apos_meta_mediana'), qd.get('fila_apos_meta_mediana'))
    lin('memória (PSS total)', a['memoria'].get('TOTAL PSS'), d['memoria'].get('TOTAL PSS'), 'KB')
    ok = all(v is None or v <= max(60, 0.15 * (a['quente'].get('exibida_mediana') or 400)) for v in (v2,)) and (v3 is None or v3 <= 120)
    L += ['', 'Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): ' + ('PASSOU' if ok else 'ATENÇÃO, mais lenta')]
    L += ['', f"amostras antes: frio {a['frio'].get('exibida_ms')} quente {a['quente'].get('exibida_ms')}", f"amostras depois: frio {d['frio'].get('exibida_ms')} quente {d['quente'].get('exibida_ms')}"]
else:
    L.append('faltam medições: ' + str(bool(a)) + ' ' + str(bool(d)))
try:
    L += ['', '### A quente, ABAB (mesmo emulador, rondas alternadas)', open(f'{pasta}/abab.md').read()]
    ab = json.load(open(f'{pasta}/abab.json')); import statistics as _s
    ma, md = _s.median(ab['antes']['exibida']), _s.median(ab['depois']['exibida'])
    L += [f'Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): ' + ('PASSOU' if md <= ma * 1.10 else f'NÃO PASSOU ({100 * (md - ma) / ma:+.1f} %)')]
except Exception as e: L.append(f'(sem ABAB: {e})')
open(f'{pasta}/metricas.md', 'w').write('\n'.join(L) + '\n'); print('\n'.join(L))
try:
    from PIL import Image, ImageDraw
    nomes = ['filme-progresso', 'filme-sem-progresso', 'serie', 'sem-trailer', 'sem-elenco', 'titulo-longo']
    pares = [(n, f'{pasta}/antes-{n}.png', f'{pasta}/depois-{n}-1-inicial.png') for n in nomes] + [('serie-episodios', f'{pasta}/antes-serie-episodios.png', f'{pasta}/depois-serie-2-episodios.png')]
    for n, pa, pd in pares:
        if not (os.path.exists(pa) and os.path.exists(pd)): continue
        A, D = Image.open(pa).convert('RGB'), Image.open(pd).convert('RGB')
        w = 960; A = A.resize((w, int(A.height * w / A.width))); D = D.resize((w, int(D.height * w / D.width)))
        im = Image.new('RGB', (w * 2 + 30, A.height + 50), (20, 20, 24)); dr = ImageDraw.Draw(im)
        dr.text((10, 8), 'ANTES (ficha atual)', fill=(255, 255, 255)); dr.text((w + 40, 8), 'DEPOIS (faixa inferior)', fill=(255, 255, 255))
        im.paste(A, (0, 40)); im.paste(D, (w + 30, 40)); im.save(f'{pasta}/lado-a-lado-{n}.png')
except Exception as e: print('lado a lado:', e)
