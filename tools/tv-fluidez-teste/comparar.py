#!/usr/bin/env python3
"""Compara as medições da versão BASE com as da NOVA (resultado-base.json / resultado-novo.json) e as capturas (fotos-base / fotos-novo):
tabela de métricas em comparacao.md e diferenças de pixéis (diff/*.png). Uso: comparar.py PASTA [limiar=24]"""
import json, os, sys
from PIL import Image
import numpy as np
D = sys.argv[1]
LIM = int(sys.argv[2]) if len(sys.argv) > 2 else 24
b = json.load(open(f'{D}/resultado-base.json')); n = json.load(open(f'{D}/resultado-novo.json'))
L = []
def g(d, *k):
    for x in k:
        if not isinstance(d, dict) or x not in d: return None
        d = d[x]
    return d
def seta(a, c, menor_e_melhor=True):
    if a is None or c is None or a == 0: return ''
    r = (c - a) / a * 100
    return f'{r:+.0f}%'
def linha(nome, ka, unidade='', menor=True):
    a, c = g(b, *ka), g(n, *ka)
    L.append(f'| {nome} | {a if a is not None else "—"} | {c if c is not None else "—"} | {seta(a, c) if isinstance(a, (int, float)) and isinstance(c, (int, float)) else ""} | {unidade} |')
L.append('## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)\n')
L.append(f"Sistema: {b.get('sistema')}\n")
L.append('| Medida | Antes | Depois | Variação | Unidade |\n|---|---|---|---|---|')
for nome, k, u in [
    ('Arranque frio (am start -W)', ('inicio', 'frio_mediana'), 'ms'), ('Arranque frio até ao Início utilizável', ('inicio', 'frio_pronto_mediana'), 'ms'),
    ('Arranque quente (Activity nova, processo vivo)', ('inicio', 'quente_mediana'), 'ms'), ('Arranque quente até ao Início utilizável', ('inicio', 'quente_pronto_mediana'), 'ms'),
    ('Abrir a página de serviço (Displayed)', ('abrir', 'servico_exibido_mediana'), 'ms'), ('Página de serviço: 1ª imagem do destaque', ('abrir', 'servico_imagem_mediana'), 'ms'),
    ('Abrir a ficha (Displayed)', ('abrir', 'ficha_exibida_mediana'), 'ms'), ('Ficha: meta pronta', ('abrir', 'ficha_meta_mediana'), 'ms'),
]: linha(nome, k, u)
for chave, nome, u in (('quadros', 'quadros desenhados', ''), ('lentos', 'quadros lentos', ''), ('lentos_pct', 'quadros lentos', '%'), ('p90', 'p90', 'ms'), ('p95', 'p95', 'ms'), ('p99', 'p99', 'ms')):
    linha(f'Arranque frio, primeiros 3,5 s: {nome}', ('quadros', 'arranque', chave), u)
if g(n, 'abertura'): L.append(f"\nAbertura animada (versão nova): {json.dumps(g(n, 'abertura'), ensure_ascii=False)}\n")
for tela, rot in (('inicio_servicos', 'Início, tecla segurada nos serviços'), ('inicio_continuar', 'Início, tecla segurada em Continuar a ver'), ('inicio_vertical', 'Início, movimentos verticais'), ('inicio_destaque', 'Início nova, tecla segurada no destaque'), ('servico', 'Página do serviço, filas com tecla segurada'), ('troca_titulo', 'Página do serviço, 20 trocas de título'), ('ficha_descer', 'Ficha, 20 descidas à segunda página')):
    for chave, nome, u in (('quadros', 'quadros desenhados', ''), ('lentos_pct', 'quadros lentos', '%'), ('p50', 'tempo de quadro p50', 'ms'), ('p90', 'p90', 'ms'), ('p95', 'p95', 'ms'), ('p99', 'p99', 'ms'),
                           ('vsync_perdidos', 'vsyncs perdidos', ''), ('thread_ui_lenta', 'thread da tela lenta', ''), ('bitmaps_lentos', 'envios de bitmap lentos', ''), ('desenho_lento', 'comandos de desenho lentos', '')):
        linha(f'{rot}: {nome}', ('quadros', tela, chave), u)
for k, nome, u in (('pss_kb', 'PSS total', 'KB'), ('java_kb', 'heap Java', 'KB'), ('nativo_kb', 'heap nativo', 'KB'), ('graficos_kb', 'gráficos', 'KB'), ('views', 'Views vivas', ''), ('viewroots', 'ViewRootImpl', ''), ('activities', 'Activities vivas', ''), ('contextos', 'AppContexts', '')):
    linha(f'Memória depois de {g(n, "memoria", "fichas") or 50} fichas: {nome}', ('memoria', 'depois', k), u)
for k, nome in (('pedidos', 'pedidos de rede (catálogos/Cinemeta)'), ('distintos', 'endereços distintos'), ('repetidos', 'pedidos repetidos')):
    linha(f'Rede nas fichas: {nome}', ('rede', k))
linha('StrictMode: violações na thread da tela', ('strict', 'violacoes'))
for tela in ('inicio', 'servico', 'ficha'):
    for k, nome in (('azul_1x', 'overdraw 1x'), ('verde_2x', '2x'), ('rosa_3x', '3x'), ('vermelho_4x', '4x+')):
        linha(f'Overdraw {tela}: {nome}', ('overdraw', tela, k), '% do ecrã')
L.append('\n### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)\n')
L.append('| Tipo | Antes (média / máx.) | Depois (média / máx.) |\n|---|---|---|')
for k in sorted(set((b.get('imagens') or {}) ) | set((n.get('imagens') or {}))):
    a, c = (b.get('imagens') or {}).get(k), (n.get('imagens') or {}).get(k)
    f = lambda x: f"{x['razao_media']} / {x['razao_max']} ({x['n']} img, {','.join(x['configs'])})" if x else '—'
    L.append(f'| {k} | {f(a)} | {f(c)} |')
L.append('\n### StrictMode: de onde vêm as violações\n')
L.append(f"- antes: {g(b,'strict','onde')}\n- depois: {g(n,'strict','onde')}\n- tipos antes: {g(b,'strict','tipos')}; depois: {g(n,'strict','tipos')}\n- fugas de Activity antes: {g(b,'strict','fugas_activity')}; depois: {g(n,'strict','fugas_activity')}")
L.append('\n### Pedidos repetidos (antes / depois)\n')
L.append(f"- antes: {g(b,'rede','mais_repetidos')}\n- depois: {g(n,'rede','mais_repetidos')}")
L.append(f"\nErros do próprio teste: antes {b.get('erros')}; depois {n.get('erros')}\nFatais: antes {len(b.get('fatais', []))}; depois {len(n.get('fatais', []))}")

# ---- pixéis ----
L.append(f'\n## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de {LIM}/255)\n')
L.append('| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |\n|---|---|---|---|')
os.makedirs(f'{D}/diff', exist_ok=True)
nomes = sorted(f[:-4] for f in os.listdir(f'{D}/fotos-base') if f.endswith('.png')) if os.path.isdir(f'{D}/fotos-base') else []
for nm in nomes:
    pa, pb = f'{D}/fotos-base/{nm}.png', f'{D}/fotos-novo/{nm}.png'
    if not os.path.exists(pb): L.append(f'| {nm} | só existe no antes | | |'); continue
    A = np.asarray(Image.open(pa).convert('RGB')).astype(int); B = np.asarray(Image.open(pb).convert('RGB')).astype(int)
    if A.shape != B.shape: L.append(f'| {nm} | tamanhos diferentes {A.shape} {B.shape} | | |'); continue
    d = np.abs(A - B).max(axis=2)
    ch = d > LIM
    pct = 100 * ch.sum() / ch.size
    box = ''
    if ch.any():
        ys, xs = np.where(ch); box = f'x {xs.min()}–{xs.max()}, y {ys.min()}–{ys.max()}'
    L.append(f'| {nm} | {pct:.3f}% | {np.abs(A - B).mean():.3f} | {box} |')
    out = (B * 0.35).astype(np.uint8); out[ch] = (255, 0, 0)
    Image.fromarray(out).save(f'{D}/diff/{nm}.png')
open(f'{D}/comparacao.md', 'w').write('\n'.join(L) + '\n')
print('\n'.join(L))
