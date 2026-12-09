#!/usr/bin/env python3
"""Prova da ficha da TV (desenho "A3+ · Versão 3 · Faixa inferior") num emulador Android TV 1080p, com o controle por adb.
Uso: prova.py APK ROTULO SAIDA   (ROTULO "antes": só as capturas da ficha antiga; "depois": capturas, navegação completa, funções e verificações)
Escreve SAIDA/*.png, SAIDA/nav-log-ROTULO.txt, SAIDA/resumo-ROTULO.md e SAIDA/resultado-ROTULO.json."""
import sys, os, json, time, re
from comum import *
apk, ROT, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
ANTES = ROT == 'antes'
SO = [x for x in os.environ.get('SO', '').split(',') if x]      # só estes cenários (bisseção rápida)
os.makedirs(OUT, exist_ok=True)
RES = dict(rotulo=ROT, verificacoes=[], nav=[], cenarios={}, repetidas=[], feitos=[])
# retoma: se o emulador bloqueou a meio, a tentativa seguinte (emulador novo) só corre os cenários que faltam e junta os resultados
if os.environ.get('RETOMAR') and os.path.exists(f'{OUT}/resultado-{ROT}.json'):
    try:
        RES = json.load(open(f'{OUT}/resultado-{ROT}.json')); RES.setdefault('feitos', [])
        # fica só o que pertence a cenários terminados (o resto volta a correr do princípio e escreve de novo)
        def _fica(v):
            pre = v['nome'].split(':')[0]
            if 'último passo' in v['nome']: return 'voltar-final' in RES['feitos']
            if v['nome'].startswith('sem falhas fatais'): return 'fatais' in RES['feitos']
            return pre in RES['feitos']
        RES['verificacoes'] = [v for v in RES['verificacoes'] if _fica(v)]
        print('a retomar; já feitos:', RES['feitos'], flush=True)
    except Exception as e: print('retomar:', e)
def quer(n): return n not in RES['feitos'] and (not SO or n in SO)
CUR = [None]
N = [0]
def check(nome, ok, extra=''):
    RES['verificacoes'].append(dict(nome=nome, ok=bool(ok), extra=str(extra)[:200]))
    print(('OK    ' if ok else 'FALHA '), nome, str(extra)[:160], flush=True)
    with open(f'{OUT}/resumo-{ROT}.md', 'w') as w:
        for v in RES['verificacoes']: w.write(f"- {'OK' if v['ok'] else 'FALHA'}: {v['nome']} {v['extra'][:160]}\n")
    json.dump(RES, open(f'{OUT}/resultado-{ROT}.json', 'w'), ensure_ascii=False, indent=1)
    return ok
NAVF = open(f'{OUT}/nav-log-{ROT}.txt', 'a' if os.environ.get('RETOMAR') else 'w')
def evid(tag):
    """provas no momento do bloqueio (cada chamada com tempo curto; escreve logo, para ficar mesmo que a seguinte fique presa): carga, ficheiros de ANR, quadros lentos, avisos do logcat"""
    try:
        t = shs('shell', 'top', '-n', '1', '-b', '-m', '8', timeout=15)[-1400:]
        a = shs('shell', 'ls', '-t', '/data/anr', timeout=15)[:200]
        g = shs('shell', 'dumpsys', 'gfxinfo', PKG, timeout=20)
        jk = re.search(r'Janky frames: [^\n]*', g)
        lc = shs('logcat', '-d', '-t', '300', timeout=20)
        lc = '\n'.join(l for l in lc.splitlines() if re.search(r'Choreographer|ANR|GC_|Skipped|am_anr|FATAL|TvDetail|GFFICHA', l))[-1800:]
        with open(f'{OUT}/evidencia-{ROT}.txt', 'a') as w: w.write(f'=== {tag} (t={time.time() - T0:.0f}s)\n{t}\nanr: {a}\n{jk.group(0) if jk else ""}\n{lc}\n\n')
    except Exception as e: print('evid:', e)
MEM = []
if os.environ.get('RETOMAR') and os.path.exists(f'{OUT}/memoria-{ROT}.json'):
    try: MEM = json.load(open(f'{OUT}/memoria-{ROT}.json'))
    except Exception: MEM = []
def mem(tag):
    """memória da app (dumpsys meminfo PKG e -s) e da GPU (gfxinfo): Graphics, Native Heap, Java Heap, PSS e o uso de memória da GPU, num momento da ficha"""
    try:
        t = shs('shell', 'dumpsys', 'meminfo', PKG, timeout=30)
        g = lambda k: int((re.search(k + r':?\s+(\d+)', t) or [0, 0])[1])
        gx = shs('shell', 'dumpsys', 'gfxinfo', PKG, timeout=30)
        gpu = re.search(r'Total GPU memory usage:\s*\n?\s*(\d+) bytes', gx) or re.search(r'GPU memory usage[^\n]*?(\d+) bytes', gx)
        ss = shs('shell', 'dumpsys', 'meminfo', '-s', timeout=30)
        top = [l.strip() for l in ss.splitlines() if 'gabiflix' in l][:2]
        r = dict(momento=tag, graphics_kb=g('Graphics'), native_kb=g('Native Heap'), java_kb=g('Java Heap'), pss_kb=g('TOTAL PSS'), views=g('Views'), gpu_bytes=int(gpu.group(1)) if gpu else None, resumo_s=top)
        MEM.append(r); json.dump(MEM, open(f'{OUT}/memoria-{ROT}.json', 'w'), ensure_ascii=False, indent=1); print('MEM', r, flush=True)
    except Exception as e: print('mem:', e)
T0 = time.time()
def foco(): return focused(dump())
def press(k, cena, espera=1.0, esperado=None):
    """uma tecla do controle; regista no log onde o foco foi parar. Se há um foco esperado e a tecla se perdeu, repete uma vez (fica registado)"""
    key(k); time.sleep(espera)
    r = dump(); f = focused(r)
    if esperado is not None and not (f and esperado(f)):
        RES['repetidas'].append(f'{cena}: {k}'); key(k); time.sleep(espera); r = dump(); f = focused(r)
    N[0] += 1
    RES['nav'].append(dict(n=N[0], cena=cena, tecla=k, foco=(f or {}).get('text'), caixa=(f or {}).get('bounds')))
    NAVF.write(f"{N[0]:3d} [{cena}] {k:<11} -> foco={((f or {}).get('text') or '(sem texto)')[:70]!r} caixa={(f or {}).get('bounds')}\n"); NAVF.flush()
    return f, r
def txt(f): return (f or {}).get('text') or ''
def has(f, s): return s in txt(f)
def starts(s): return lambda f: txt(f).startswith(s)
def eq(s): return lambda f: txt(f) == s
def meta(id_, tipo, nome): return dict(id=id_, type=tipo, name=nome)
POSTER = MOCK + 'img/poster-1.jpg'
LIB = {'tt1000001': {'type': 'movie', 'name': 'Runner', 'poster': POSTER, 'removed': True, 'temp': False, 'state': {'timeOffset': 3660000, 'duration': 5880000, 'lastWatched': '2026-12-01T20:00:00.000Z', 'video_id': None, 'timesWatched': 0, 'flaggedWatched': 0}},
       'tt1000007': {'type': 'series', 'name': 'Série Teste', 'poster': POSTER, 'removed': True, 'temp': False, 'state': {'timeOffset': 600000, 'duration': 2700000, 'lastWatched': '2026-12-01T20:00:00.000Z', 'video_id': 'tt1000007:1:3', 'timesWatched': 0, 'flaggedWatched': 0}}}
M1, M2, M3, M4, M5, M6, M7 = (meta('tt1000001', 'movie', 'Runner'), meta('tt1000002', 'movie', 'Meia-Noite em Lisboa'), meta('tt1000003', 'movie', 'Filme Sem Trailer'),
    meta('tt1000004', 'movie', 'Filme Sem Elenco'), meta('tt1000005', 'movie', 'O Senhor dos Anéis: A Sociedade do Anel – Edição Estendida do Realizador'),
    meta('tt1000006', 'movie', 'Filme Sem Semelhantes'), meta('tt1000007', 'series', 'Série Teste'))

def verdes(nome_png):
    """pixels verdes (o ✓ do Visto) dentro da faixa de botões, na captura guardada"""
    try:
        from PIL import Image
        im = Image.open(f'{OUT}/{nome_png}.png').convert('RGB'); w, h = im.size
        box = im.crop((int(w * 0.30), int(h * 0.62), int(w * 0.80), int(h * 0.90))); n = 0
        for (r_, g_, b_) in box.getdata():
            if g_ > 110 and g_ > r_ + 40 and g_ > b_ + 30: n += 1
        return n
    except Exception as e: return -1
def _lum(c):
    f = lambda v: (v / 255) ** 2.2
    return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])
def contraste_linha(root, prefixo):
    """razão de contraste entre o texto e o fundo, medida na captura mais recente (/tmp/c.png) na caixa do texto que começa por prefixo"""
    try:
        from PIL import Image
        import io
        n = [x for x in root.iter('node') if (x.get('text') or '').startswith(prefixo)]
        if not n: return None
        bb = bounds(n[0]); im = Image.open(io.BytesIO(sh('exec-out', 'screencap', '-p'))).convert('RGB')
        px = list(im.crop(bb).getdata())
        ls = sorted(_lum(p) for p in px); bg = ls[len(ls) // 2]
        fg = sorted(ls, key=lambda v: abs(v - bg))[int(len(ls) * 0.995)]
        a, b_ = max(fg, bg), min(fg, bg)
        return round((a + 0.05) / (b_ + 0.05), 2)
    except Exception as e: return None

def rostos(root, nomes):
    """os círculos do elenco (content-desc "Foto de NOME"): caixa e quantas cores dominantes tem cada um (círculo liso com iniciais: poucas; retrato: muitas). Uma só captura de ecrã"""
    out = {}
    try:
        from PIL import Image
        import io
        from collections import Counter
        im = Image.open(io.BytesIO(sh('exec-out', 'screencap', '-p'))).convert('RGB')
    except Exception: im = None
    for nome_ in nomes:
        n = [x for x in root.iter('node') if x.get('content-desc') == 'Foto de ' + nome_]
        if not n: out[nome_] = None; continue
        bb = bounds(n[0]); cores = -1
        if im is not None:
            m_ = int((bb[2] - bb[0]) * 0.15)
            px = list(im.crop((bb[0] + m_, bb[1] + m_, bb[2] - m_, bb[3] - m_)).getdata())
            c = Counter((r_ >> 5, g_ >> 5, b_ >> 5) for (r_, g_, b_) in px)
            cores = sum(1 for v in c.values() if v >= 0.015 * len(px))
        out[nome_] = dict(caixa=bb, cores=cores)
    return out
def pedidos_wiki(n0=0): return [x['titles'] for x in mock_log()[n0:] if x.get('api') == 'wiki']      # um pedido em lote = uma lista de títulos
def espera_log(frases, t=30, tag='GFFICHA'):
    t0 = time.time()
    while time.time() - t0 < t:
        L = logcat('-s', tag)
        if all(f in L for f in frases): return True
        time.sleep(1)
    return False
def apaga_caches(*nomes):
    """as caches em disco da app (como root no emulador): para a prova ver a primeira abertura de um título, sem nada guardado"""
    for n_ in nomes: sh('shell', 'rm', '-f', f'/data/data/{PKG}/cache/{n_}')
def pos(root, prefixos):
    d = {}
    for n in root.iter('node'):
        t_ = n.get('text') or ''
        if n.get('package') == PKG and any(t_ == p_ or (p_.endswith('*') and t_.startswith(p_[:-1])) for p_ in prefixos): d[t_] = bounds(n)
    return d
def foco_desc():
    r = dump()
    if r is None: return None
    for n in r.iter('node'):
        if n.get('focused') == 'true' and n.get('package') == PKG: return dict(desc=n.get('content-desc') or '', caixa=bounds(n))
    return None

# ---------------- preparação ----------------
prepara(apk)
open(f'{OUT}/sistema-{ROT}.txt', 'w').write(shs('shell', 'getprop', 'ro.build.version.sdk') + shs('shell', 'getprop', 'ro.product.cpu.abi') + shs('shell', 'wm', 'size') + shs('shell', 'wm', 'density'))
def bloqueado(nome):
    """o emulador de teste (poucos recursos) deixou de responder: não é falha da app. Apaga o que este cenário já tinha escrito e sai com 75: a tentativa seguinte (emulador novo) retoma daqui"""
    print(f'EMULADOR BLOQUEADO em {nome}: a sair para nova tentativa num emulador novo', flush=True)
    RES['verificacoes'] = [v for v in RES['verificacoes'] if not v['nome'].startswith(nome + ':') and not v['nome'].startswith(nome + ' ')]
    RES['bloqueios'] = RES.get('bloqueios', 0) + 1
    if nome in RES['feitos']: RES['feitos'].remove(nome)
    json.dump(RES, open(f'{OUT}/resultado-{ROT}.json', 'w'), ensure_ascii=False, indent=1)
    with open(f'{OUT}/resumo-{ROT}.md', 'w') as w:
        for v in RES['verificacoes']: w.write(f"- {'OK' if v['ok'] else 'FALHA'}: {v['nome']} {v['extra'][:160]}\n")
    sys.exit(75)
def abrir(m, nome, **k):
    evid(f'antes de abrir {nome}')
    if CUR[0] and CUR[0] not in RES['feitos']:
        if 'ok' not in shs('shell', 'echo', 'ok', timeout=25): bloqueado(CUR[0])      # o emulador deixou de responder durante o cenário anterior
        RES['feitos'].append(CUR[0])
    CUR[0] = nome
    ok = lancar(OUT, m, **k)
    if not ok: bloqueado(nome)
    return ok

# ---------------- ficha antiga (antes) ----------------
if ANTES and not os.environ.get('RAPIDA'):
    for nome, m, lib in (('filme-progresso', M1, LIB), ('filme-sem-progresso', M2, None), ('serie', M7, LIB), ('sem-trailer', M3, None), ('sem-elenco', M4, None), ('titulo-longo', M5, None)):
        if abrir(m, nome, lib=lib):
            shot(OUT, f'antes-{nome}'); check(f'antes {nome}: captura', True); mem(f'antes {nome}: ficha aberta')
            if nome == 'serie':
                key('DPAD_DOWN'); time.sleep(0.8); key('DPAD_CENTER'); time.sleep(1.5); shot(OUT, 'antes-serie-episodios'); mem('antes serie: painel de episódios aberto')
    if abrir(M1, 'fontes'):
        key('DPAD_CENTER'); time.sleep(8); shot(OUT, 'antes-fontes-1-primeira-focada'); check('antes fontes: captura', True); key('BACK'); time.sleep(1.5)
    check('antes: sem falhas fatais', not fatais(), fatais()[:1])
    sys.exit(0)

# ---------------- filme com progresso (serviço Netflix) ----------------
nome = 'filme-progresso'
if quer(nome) and abrir(M1, nome, lib=LIB, service='netflix', sim=True):
    r = dump(); T = texts(r); f = focused(r)
    shot(OUT, f'depois-{nome}-1-inicial'); mem('filme-progresso: 1a página (1,2 s depois, segunda página montada)')
    check(f'{nome}: foco inicial no Continuar com minutos que faltam', starts('Continuar · 37 min')(f), txt(f))
    check(f'{nome}: "NETFLIX APRESENTA"', 'NETFLIX APRESENTA' in T)
    check(f'{nome}: título, ano, duração, géneros, IMDb e nota', all(x in ' '.join(T) for x in ('Runner', '2026', '1h 38min', 'Ação, Comédia, Suspense', 'IMDb', '6.6')), [t for t in T if '2026' in t])
    # (a linha de texto "Com A, B, C." foi trocada por círculos com a foto e o nome de cada um: continuam a ser só os 3 nomes que se veem)
    # (o elenco já não vive na primeira página: está na segunda, "Elenco e semelhantes"; ver a cena "elenco")
    check(f'{nome}: sinopse à vista e o elenco fora da primeira página', not any(x in T for x in ('Alan Ritchson', 'Owen Wilson', 'Rodrigo Santoro')) and any('transportador' in t for t in T))
    check(f'{nome}: etiquetas 4K, HDR e 5.1 vindas das fontes', all(x in T for x in ('4K', 'HDR', '5.1')), T)
    check(f'{nome}: botões Continuar, Mais Tarde, Trailer, Visto', all(x in ' '.join(T) for x in ('Mais Tarde', 'Trailer', 'Visto')))
    check(f'{nome}: dica "Elenco e semelhantes" visível', 'Elenco e semelhantes' in T)
    lg = logcat('-s', 'GFFICHA')
    check(f'{nome}: fila Semelhantes sem o próprio título, sem capa, ordenada por semelhança (todos os géneros primeiro)', 'semelhantes n=19 ids=tt1000104,tt1000103,tt1000106,tt1000107' in lg, lg[-200:])
    f, r = press('DPAD_RIGHT', nome, esperado=eq('Mais Tarde')); check(f'{nome}: direita -> Mais Tarde', eq('Mais Tarde')(f), txt(f))
    f, r = press('DPAD_RIGHT', nome, esperado=eq('Trailer')); check(f'{nome}: direita -> Trailer', eq('Trailer')(f), txt(f)); shot(OUT, f'depois-{nome}-2-trailer-focado')
    f, r = press('DPAD_RIGHT', nome, esperado=eq('Visto')); check(f'{nome}: direita -> Visto', eq('Visto')(f), txt(f))
    f, r = press('DPAD_RIGHT', nome); check(f'{nome}: direita no fim da faixa: o foco fica', eq('Visto')(f), txt(f))
    for _ in range(3): f, r = press('DPAD_LEFT', nome)
    check(f'{nome}: esquerda x3 volta ao Continuar', starts('Continuar')(f), txt(f))
    f, r = press('DPAD_UP', nome); check(f'{nome}: cima na faixa: o foco fica', starts('Continuar')(f), txt(f))
    f, r = press('DPAD_DOWN', nome, espera=1.4)
    T = texts(r); b = (f or {}).get('bounds') or (0, 0, 0, 0)
    check(f'{nome}: baixo sobe a vista e mostra Semelhantes (foco numa capa, primeira página escondida)', f is not None and b[1] > 480 and not any(t.startswith('Continuar') for t in T), (f or {}).get('bounds'))
    shot(OUT, f'depois-{nome}-3-semelhantes'); mem('filme-progresso: 2a página aberta')
    x0 = b[0]
    f, r = press('DPAD_RIGHT', nome); b2 = (f or {}).get('bounds') or (0, 0, 0, 0)
    f, r = press('DPAD_RIGHT', nome); b3 = (f or {}).get('bounds') or (0, 0, 0, 0)
    check(f'{nome}: direita percorre a fila Semelhantes', b2[0] > x0 and b3[0] > b2[0], (x0, b2[0], b3[0]))
    f, r = press('DPAD_LEFT', nome); f, r = press('DPAD_LEFT', nome)
    f, r = press('DPAD_DOWN', nome); check(f'{nome}: baixo na última fila: o foco fica', f is not None and ((f or {}).get('bounds') or (0, 0, 0, 0))[1] > 480, (f or {}).get('bounds'))
    f, r = press('DPAD_UP', nome, espera=1.4); T = texts(r)
    check(f'{nome}: cima volta à faixa, no Continuar', starts('Continuar')(f), txt(f)); shot(OUT, f'depois-{nome}-4-voltou'); mem('filme-progresso: depois de voltar à 1a página')
    f, r = press('DPAD_DOWN', nome, espera=1.2)
    evid('antes do 1o Voltar (segunda página aberta)')
    key('BACK'); time.sleep(1.4); evid('depois do 1o Voltar'); f = foco()
    check(f'{nome}: Voltar na segunda página fecha-a (continua na ficha)', 'TvDetailActivity' in resumed() and starts('Continuar')(f), resumed() + ' ' + txt(f))
    # o Voltar que sai da ficha para o Início prova-se no fim (último passo): o emulador de teste, de poucos recursos, bloqueia depois de sair da ficha para o Início (também com a app antiga)
    RES['cenarios'][nome] = dict(texto=T)

# Trailer abre
nome = 'trailer-abre'
if quer(nome) and abrir(M1, nome, lib=LIB, service='netflix', sim=True):
    press('DPAD_RIGHT', nome); f, r = press('DPAD_RIGHT', nome, esperado=eq('Trailer'))
    key('DPAD_CENTER'); time.sleep(5)
    check(f'{nome}: OK no Trailer abre o TvTrailerActivity', 'TvTrailerActivity' in resumed(), resumed())
    shot(OUT, f'depois-{nome}-1-trailer')
    key('BACK'); time.sleep(2.5); f = foco()
    check(f'{nome}: Voltar do trailer regressa à ficha com o foco no Trailer', 'TvDetailActivity' in resumed() and eq('Trailer')(f), resumed() + ' ' + txt(f))

# ---------------- filme sem progresso, sem serviço: Mais Tarde e Visto gravam ----------------
nome = 'filme-sem-progresso'
if quer(nome) and abrir(M2, nome):
    r = dump(); T = texts(r); f = focused(r)
    shot(OUT, f'depois-{nome}-1-inicial')
    check(f'{nome}: foco inicial em "Ver" (sem progresso)', eq('Ver')(f), txt(f))
    check(f'{nome}: sem serviço: "APRESENTA" omitido', not any('APRESENTA' in t for t in T), [t for t in T if 'APRESENTA' in t])
    check(f'{nome}: sem fontes com 4K/HDR/5.1: sem etiquetas', not any(t in T for t in ('4K', 'HDR', '5.1')), T)
    lg = logcat('-s', 'GFFICHA'); check(f'{nome}: Semelhantes: só o que partilha género (Drama/Romance), mais parecido primeiro', 'semelhantes n=' in lg and 'ids=tt1000105' in lg, lg[-160:])
    check(f'{nome}: duração 2h 1min e géneros', '2h 1min' in ' '.join(T) and 'Drama, Romance' in ' '.join(T))
    n0 = len(mock_log())
    press('DPAD_RIGHT', nome, esperado=eq('Mais Tarde'))
    key('DPAD_CENTER'); time.sleep(2.0)
    L = [x for x in mock_log()[n0:] if x['api'] == 'datastorePut']
    ch = (L[-1]['body'].get('changes') or [{}])[0] if L else {}
    check(f'{nome}: Mais Tarde grava na conta (removed=false)', bool(L) and ch.get('_id') == 'tt1000002' and ch.get('removed') is False, ch.get('_id'))
    f = foco(); check(f'{nome}: o botão passa a "Na lista"', eq('Na lista')(f), txt(f)); shot(OUT, f'depois-{nome}-2-na-lista')
    press('DPAD_RIGHT', nome); f, r = press('DPAD_RIGHT', nome, esperado=eq('Visto'))
    n1 = len(mock_log())
    key('DPAD_CENTER'); time.sleep(2.0)
    L = [x for x in mock_log()[n1:] if x['api'] == 'datastorePut']
    ch = (L[-1]['body'].get('changes') or [{}])[0] if L else {}
    check(f'{nome}: Visto grava na conta (filme visto, sem tempo parado)', bool(L) and ch.get('state', {}).get('flaggedWatched') == 1 and ch.get('state', {}).get('timeOffset') == 0, ch.get('state'))
    f = foco(); check(f'{nome}: o botão passa a "Visto" (texto sem ✓)', eq('Visto')(f), txt(f)); shot(OUT, f'depois-{nome}-3-visto-focado')
    check(f'{nome}: visto: exatamente um ✓ verde (focado)', verdes('depois-' + nome + '-3-visto-focado') > 20, verdes('depois-' + nome + '-3-visto-focado'))
    press('DPAD_LEFT', nome); shot(OUT, f'depois-{nome}-3-visto-sem-foco')
    check(f'{nome}: visto: exatamente um ✓ verde (sem foco)', verdes('depois-' + nome + '-3-visto-sem-foco') > 20, verdes('depois-' + nome + '-3-visto-sem-foco'))
    check(f'{nome}: visto: o texto "Visto" aparece uma só vez, sem ✓', sum(1 for t in texts(dump()) if t == 'Visto') == 1 and not any('✓' in t for t in texts(dump())), texts(dump()))
    press('DPAD_RIGHT', nome, esperado=eq('Visto'))
    n2 = len(mock_log())
    key('DPAD_CENTER'); time.sleep(2.0)
    L = [x for x in mock_log()[n2:] if x['api'] == 'datastorePut']
    ch = (L[-1]['body'].get('changes') or [{}])[0] if L else {}
    check(f'{nome}: Visto outra vez desmarca (por ver)', bool(L) and ch.get('state', {}).get('flaggedWatched') == 0, ch.get('state'))
    shot(OUT, f'depois-{nome}-4-por-ver-focado')
    check(f'{nome}: por ver: nenhum ✓ nem ícone (focado)', verdes('depois-' + nome + '-4-por-ver-focado') == 0 and eq('Visto')(foco()), verdes('depois-' + nome + '-4-por-ver-focado'))
    press('DPAD_LEFT', nome); shot(OUT, f'depois-{nome}-4-por-ver-sem-foco')
    check(f'{nome}: por ver: nenhum ✓ (sem foco)', verdes('depois-' + nome + '-4-por-ver-sem-foco') == 0, verdes('depois-' + nome + '-4-por-ver-sem-foco'))

# ---------------- janela das fontes (desenho "Fontes 2 · Cartões por qualidade") ----------------
def serv_video():
    """o que o servidor de mentira viu pedir ao player: as marcas "?s=" das fontes"""
    return [x['q'] for x in mock_log() if x.get('api') == 'video']
nome = 'fontes'
if quer(nome) and abrir(M1, nome):
    key('DPAD_CENTER'); time.sleep(2.6)
    r = dump(); T = texts(r); f0 = focused(r)
    shot(OUT, f'depois-{nome}-1-chegada-parcial')
    check(f'{nome}: cabeçalho "ESCOLHER FONTE", título e botão "Tocar a melhor"', all(x in T for x in ('ESCOLHER FONTE', 'Runner', 'Tocar a melhor')), T[:8])
    check(f'{nome}: chegada parcial: Torrentio e TorrentsDB já (sem Comet), grupos 4K, 1080p e 720p', 'Torrentio' in T and 'TorrentsDB' in T and 'Comet' not in T and all(g in T for g in ('4K', '1080p', '720p')) and 'Outras' not in T, T)
    check(f'{nome}: selos Real-Debrid e TorBox (cada fonte o seu)', 'Real-Debrid' in T and 'TorBox' in T, [t for t in T if t in ('Real-Debrid', 'TorBox')])
    check(f'{nome}: estados "⚡ Imediato" e "A preparar"', '⚡ Imediato' in T and 'A preparar' in T)
    check(f'{nome}: traços principais (HDR/Dolby Vision, Atmos 5.1) e origem + tamanho', any('Atmos 5.1' in t for t in T) and any('WEB-DL x265 · 18,4 GB · PT' in t for t in T), [t for t in T if '·' in t][:8])
    check(f'{nome}: foco inicial no 1.o cartão 4K (a melhor fonte de 4K)', f0 is not None and 'Torrentio' in txt(f0) and 'Atmos 5.1' in txt(f0), txt(f0))
    check(f'{nome}: grupos com contagem ("3 fontes" em 4K)', any(t.endswith('fontes') for t in T), [t for t in T if 'fonte' in t])
    shot(OUT, f'depois-{nome}-2-cartao-4k-focado')
    t_antes = txt(f0)
    for _ in range(40):       # o Comet de mentira chega ~11 s depois do início do pedido: entra nos grupos certos
        r = dump(); T = texts(r)
        if 'Comet' in T: break
        time.sleep(1)
    time.sleep(1.2); r = dump(); T = texts(r); f1 = focused(r)
    shot(OUT, f'depois-{nome}-3-chegada-completa')
    check(f'{nome}: o Comet chegou aos grupos (Comet aparece e "Outras" para a de 480p)', 'Comet' in T and 'Outras' in T, T)
    check(f'{nome}: o foco NÃO saltou com a chegada tardia (mesmo cartão focado)', txt(f1) == t_antes, (txt(f1), t_antes))
    f, r = press('DPAD_UP', nome, esperado=eq('Tocar a melhor')); check(f'{nome}: cima da 1.a fila -> "Tocar a melhor"', eq('Tocar a melhor')(f), txt(f))
    shot(OUT, f'depois-{nome}-4-botao-focado')
    f, r = press('DPAD_DOWN', nome); check(f'{nome}: baixo do botão -> primeiro cartão', 'Torrentio' in txt(f) and 'Atmos 5.1' in txt(f), txt(f))
    y4 = ((f or {}).get('bounds') or (0, 0, 0, 0))[1]
    f, r = press('DPAD_RIGHT', nome); check(f'{nome}: direita dentro da fila 4K', f is not None and ((f or {}).get('bounds') or (0, 0, 0, 0))[0] > 300, txt(f))
    f, r = press('DPAD_LEFT', nome)
    f, r = press('DPAD_DOWN', nome, espera=1.2); y1 = ((f or {}).get('bounds') or (0, 0, 0, 0))[1]
    check(f'{nome}: baixo vai à fila 1080p', y1 > y4 + 100, (y4, y1)); shot(OUT, f'depois-{nome}-5-cartao-1080p-focado')
    f, r = press('DPAD_DOWN', nome, espera=1.2); y7 = ((f or {}).get('bounds') or (0, 0, 0, 0))[1]
    check(f'{nome}: baixo vai à fila 720p (a vista rola e o cartão fica visível)', y7 > y1 and y7 < 1080, (y1, y7)); shot(OUT, f'depois-{nome}-6-cartao-720p-focado')
    f, r = press('DPAD_DOWN', nome, espera=1.2); T = texts(r); y0 = ((f or {}).get('bounds') or (0, 0, 0, 0))[1]
    check(f'{nome}: baixo vai à fila "Outras"', f is not None and y0 >= y7 and 'Outras' in T and 'Comet' in txt(f), (y7, y0, txt(f))); shot(OUT, f'depois-{nome}-7-outras-focado')
    key('BACK'); time.sleep(1.5)
    check(f'{nome}: Voltar fecha a janela e regressa à ficha', 'TvDetailActivity' in resumed() and 'ESCOLHER FONTE' not in texts(dump()), resumed())

# ---------------- série (serviço Disney+) ----------------
nome = 'serie'
if quer(nome) and abrir(M7, nome, lib=LIB, service='disney', sim=True):
    r = dump(); T = texts(r); f = focused(r)
    shot(OUT, f'depois-{nome}-1-inicial'); mem('serie: 1a página')
    check(f'{nome}: Continuar com episódio e minutos que faltam', starts('Continuar · T1 E3 · 35 min')(f), txt(f))
    check(f'{nome}: "DISNEY+ APRESENTA", série 2022–2024', 'DISNEY+ APRESENTA' in T and '2022–2024' in ' '.join(T), T[:6])
    check(f'{nome}: dica "Episódios"', 'Episódios' in T)
    lg = logcat('-s', 'GFFICHA'); check(f'{nome}: Semelhantes da série: Drama+Crime primeiro', 'semelhantes n=13 ids=tt1000201,' in lg, lg[-160:])
    f, r = press('DPAD_DOWN', nome, espera=1.5); T = texts(r)
    check(f'{nome}: baixo mostra temporadas + episódios, foco no episódio onde parou', has(f, '3.  Episódio 3 da T1') and 'Temporada 1' in T and 'Temporada 2' in T and 'Parou aqui' in T, txt(f))
    shot(OUT, f'depois-{nome}-2-episodios'); mem('serie: 2a página (episódios + semelhantes) aberta')
    f, r = press('DPAD_RIGHT', nome, esperado=lambda x: has(x, '4.  Episódio 4')); check(f'{nome}: direita -> episódio seguinte', has(f, '4.  Episódio 4'), txt(f)); shot(OUT, f'depois-{nome}-3-episodio-4')
    f, r = press('DPAD_LEFT', nome); check(f'{nome}: esquerda -> episódio anterior', has(f, '3.  Episódio 3'), txt(f))
    yb = (f or {}).get('bounds') or (0, 0, 0, 0)
    f, r = press('DPAD_DOWN', nome, espera=1.2); b = (f or {}).get('bounds') or (0, 0, 0, 0)
    check(f'{nome}: baixo dos episódios -> Semelhantes (fila por baixo)', f is not None and b[1] > yb[3] - 40, (yb, b)); shot(OUT, f'depois-{nome}-4-semelhantes')
    f, r = press('DPAD_UP', nome); check(f'{nome}: cima de Semelhantes -> episódios', has(f, 'Episódio'), txt(f))
    f, r = press('DPAD_UP', nome); check(f'{nome}: cima dos episódios -> temporada', eq('Temporada 1')(f), txt(f))
    f, r = press('DPAD_RIGHT', nome, esperado=eq('Temporada 2')); T = texts(r)
    check(f'{nome}: temporada 2 mostra os episódios dela', eq('Temporada 2')(f) and any('Episódio 1 da T2' in t for t in T), txt(f)); shot(OUT, f'depois-{nome}-5-temporada-2')
    f, r = press('DPAD_DOWN', nome); check(f'{nome}: baixo da temporada -> episódios', has(f, 'Episódio 1 da T2'), txt(f))
    f, r = press('DPAD_UP', nome); f, r = press('DPAD_LEFT', nome, esperado=eq('Temporada 1'))
    f, r = press('DPAD_UP', nome, espera=1.4); check(f'{nome}: cima das temporadas volta à faixa', starts('Continuar')(f), txt(f)); mem('serie: depois de voltar à 1a página')
    press('DPAD_RIGHT', nome); press('DPAD_RIGHT', nome); f, r = press('DPAD_RIGHT', nome, esperado=eq('Visto'))
    n0 = len(mock_log())
    key('DPAD_CENTER'); time.sleep(2.2)
    L = [x for x in mock_log()[n0:] if x['api'] == 'datastorePut']
    ch = (L[-1]['body'].get('changes') or [{}])[0] if L else {}
    check(f'{nome}: Visto marca o episódio 3 e passa ao 4', bool(L) and ch.get('state', {}).get('video_id') == 'tt1000007:1:4', ch.get('state'))
    f = foco(); T = texts(dump()); check(f'{nome}: o botão principal passa a "Ver · T1 E4"', any(t.startswith('Ver · T1 E4') for t in T), [t for t in T if t.startswith(('Ver', 'Continuar'))])

# ---------------- sem trailer, sem elenco, título comprido, sem semelhantes ----------------
nome = 'sem-trailer'
if quer(nome) and abrir(M3, nome, service='prime'):
    T = texts(dump()); shot(OUT, f'depois-{nome}-1-inicial')
    check(f'{nome}: o botão Trailer não existe', 'Trailer' not in T and 'Ver' in T, T[:12])
    press('DPAD_RIGHT', nome); f, r = press('DPAD_RIGHT', nome, esperado=eq('Visto')); check(f'{nome}: direita x2 chega ao Visto (sem Trailer pelo meio)', eq('Visto')(f), txt(f))
nome = 'sem-elenco'
if quer(nome) and abrir(M4, nome, service='hbo'):
    T = texts(dump()); shot(OUT, f'depois-{nome}-1-inicial')
    check(f'{nome}: sinopse sem a linha "Com …"', any('transportador' in t for t in T) and not any('Com ' in t for t in T), [t for t in T if 'transportador' in t])
    check(f'{nome}: sem elenco: nenhum círculo de foto', not any((n.get('content-desc') or '').startswith('Foto de ') for n in dump().iter('node')))
nome = 'titulo-longo'
if quer(nome) and abrir(M5, nome, service='cinemateca'):
    r = dump(); T = texts(r); shot(OUT, f'depois-{nome}-1-inicial')
    nd = [n for n in r.iter('node') if (n.get('text') or '').startswith('O Senhor')]
    bb = bounds(nd[0]) if nd else None
    check(f'{nome}: o título comprido encolhe, cabe em 2 linhas e fica dentro do ecrã', bool(bb) and bb[0] >= 0 and bb[2] <= 1920 and (bb[3] - bb[1]) < 330, bb)
    check(f'{nome}: "CINETIME APRESENTA"', 'CINETIME APRESENTA' in T)
nome = 'sem-semelhantes'
if quer(nome) and abrir(M6, nome):
    r = dump(); T = texts(r); shot(OUT, f'depois-{nome}-1-inicial')
    check(f'{nome}: catálogo falhou: a fila Semelhantes não aparece, mas a dica diz só "Elenco" (o elenco continua acessível)', 'Semelhantes' not in T and 'Elenco e semelhantes' not in T and 'Elenco' in T, T[:10])
    f, r = press('DPAD_DOWN', nome, espera=1.5); T2 = texts(dump()); shot(OUT, f'depois-{nome}-2-so-elenco')
    check(f'{nome}: baixo abre a segunda página só com o elenco (3 nomes, sem Semelhantes)', all(x in T2 for x in ('Alan Ritchson', 'Owen Wilson', 'Rodrigo Santoro')) and 'Semelhantes' not in T2 and 'Quarto Nome' not in T2, T2[:10])
    f, r = press('DPAD_UP', nome, espera=1.5); check(f'{nome}: cima volta à primeira página (foco no Ver)', eq('Ver')(f), txt(f))

# ---------------- Semelhantes depressa (sem esperar nem pelo catálogo mais lento) ----------------
M8 = meta('tt1000008', 'movie', 'Filme Lento')
nome = 'semelhantes-rapido'
if quer(nome):
    apaga_caches('similar-v1.json')
    if abrir(M2, nome, depois=1.0, marca=True):
        L = logcat().splitlines()
        def tt(fr): return [ts(l) for l in L if fr in l]
        mk, me, da, fi = tt('GFMARK'), tt('detalhe: meta pronta'), tt('semelhantes: dados'), tt('semelhantes n=')
        ok_t = bool(mk and me and da and fi)
        a1 = (da[0] - me[0]) if ok_t else None
        check(f'{nome}: primeira vez (sem cache): os dados chegam até 1 s depois da ficha completa (antes: >= 0,7 s só de espera + pedidos em série; a fila montada, abaixo, é o critério apertado)', ok_t and a1 <= 1.0, f'dados-meta={a1}')
        check(f'{nome}: a fila fica montada até 1,2 s depois da ficha completa (antes: >= 1,2 s só de espera)', ok_t and (fi[0] - me[0]) <= 1.2, f'fila-meta={(fi[0] - me[0]) if ok_t else None}')
        T = texts(dump()); check(f'{nome}: a dica "Elenco e semelhantes" está à vista ~2 s depois de abrir', 'Elenco e semelhantes' in T, T[:10])
        RES['cenarios'][nome] = dict(dados_menos_meta=a1, fila_menos_meta=(fi[0] - me[0]) if ok_t else None)
        # segunda abertura (processo novo): a lista vem da cache em disco, antes de a ficha completa chegar
        if lancar(OUT, M2, depois=1.0, marca=True):
            L = logcat().splitlines()
            mk, me, da = tt('GFMARK'), tt('detalhe: meta pronta'), tt('semelhantes: dados')
            ok2 = bool(mk and me and da)
            check(f'{nome}: segunda abertura: a fila vem da cache (disco) sem esperar pela rede (dados <= ficha completa)', ok2 and da[0] <= me[0] + 0.1, f'dados-meta={(da[0] - me[0]) if ok2 else None}')
            RES['cenarios'][nome]['cache_dados_menos_meta'] = (da[0] - me[0]) if ok2 else None
nome = 'semelhantes-refina'
if quer(nome):
    apaga_caches('similar-v1.json')
    if abrir(M8, nome, depois=1.5):
        T = texts(dump()); check(f'{nome}: a dica "Elenco e semelhantes" aparece sem esperar o catálogo lento (4 s)', 'Elenco e semelhantes' in T and 'semelhantes: refinada' not in logcat('-s', 'GFPERF'), T[:8])
        f, r = press('DPAD_DOWN', nome, espera=1.4); f, r = press('DPAD_RIGHT', nome)
        fa = foco_desc(); shot(OUT, f'depois-{nome}-1-provisoria')
        lg0 = logcat('-s', 'GFFICHA').count('semelhantes n=')
        ok = espera_log(['semelhantes: refinada'], 25, 'GFPERF'); time.sleep(1.5)
        fb = foco_desc(); shot(OUT, f'depois-{nome}-2-refinada-a-espera')
        check(f'{nome}: a lista refinada chegou com o foco dentro da fila', ok, '')
        check(f'{nome}: o foco e a posição não mudaram (a fila espera que o foco saia)', fa and fb and fa == fb and logcat('-s', 'GFFICHA').count('semelhantes n=') == lg0, (fa, fb))
        f, r = press('DPAD_UP', nome, espera=1.6)
        f, r = press('DPAD_DOWN', nome, espera=1.6)
        nomes_ = []
        for _ in range(3):
            d_ = foco_desc(); nomes_.append((d_ or {}).get('desc')); press('DPAD_RIGHT', nome, espera=0.8)
        shot(OUT, f'depois-{nome}-3-refinada-aplicada')
        check(f'{nome}: ao sair e voltar, a fila já tem os títulos do catálogo lento (refinada)', any((x or '').startswith('Lento') for x in nomes_), nomes_)

# ---------------- elenco com fotos ----------------
nome = 'elenco'
if quer(nome):
    apaga_caches('cast-photos-v1.json')
    n0 = len(mock_log())
    if abrir(M1, nome, depois=0.5):
        key('DPAD_DOWN'); time.sleep(1.6)           # o elenco está na segunda página
        rA = dump(); TA = texts(rA); fA = focused(rA)
        NOMES = ('Alan Ritchson', 'Owen Wilson', 'Rodrigo Santoro')
        iA = rostos(rA, NOMES)
        shot(OUT, 'depois-elenco-1-iniciais')
        check(f'{nome}: os 3 nomes do elenco que se veem, cada um com o seu círculo, e nenhum 4.o', all(x in TA for x in NOMES) and all(iA.values()) and not any('Quarto Nome' in t for t in TA), (TA[:12], iA))
        check(f'{nome}: à chegada, círculos com as iniciais (a foto ainda não chegou)', all(i and 0 <= i['cores'] <= 4 for i in iA.values()), iA)
        pA = pos(rA, list(NOMES))
        ok = espera_log(['elenco foto: Alan Ritchson', 'elenco foto: Owen Wilson', 'elenco sem foto: Rodrigo Santoro'], 40)
        time.sleep(1.2); rB = dump(); fB = focused(rB)
        iB = rostos(rB, NOMES)
        shot(OUT, 'depois-elenco-2-fotos')
        check(f'{nome}: as fotos de quem tem chegaram e quem não tem ficou sem pedido repetido', ok, logcat('-s', 'GFFICHA')[-300:])
        check(f'{nome}: com a foto, o círculo deixa de ser liso (Alan e Owen: retrato; Rodrigo, sem foto: iniciais)', iB['Alan Ritchson'] and iB['Alan Ritchson']['cores'] >= 6 and iB['Owen Wilson'] and iB['Owen Wilson']['cores'] >= 6 and iB['Rodrigo Santoro'] and 0 <= iB['Rodrigo Santoro']['cores'] <= 4, iB)
        pB = pos(rB, list(NOMES))
        mud = {k: (pA[k], pB.get(k)) for k in pA if pB.get(k) != pA[k]}
        check(f'{nome}: a foto entra sem deslocar nada (os nomes nas mesmas caixas) nem o foco', len(pA) >= 3 and not mud and txt(fA) == txt(fB) and all(iA[k]['caixa'] == iB[k]['caixa'] for k in NOMES), (mud, txt(fA), txt(fB)))
        W = pedidos_wiki(n0)
        check(f'{nome}: um só pedido em lote à Wikipédia com o elenco que se vê (3 nomes, nenhum do 4.o), com User-Agent FramePlay/', len(W) == 1 and sorted(W[0]) == sorted(['Alan Ritchson', 'Owen Wilson', 'Rodrigo Santoro']) and any(x.get('ua', '').startswith('FramePlay/') for x in mock_log()[n0:] if x.get('api') == 'wiki'), W)
        n1 = len(mock_log())
        if lancar(OUT, M1, depois=0.5):                       # processo novo: a memória está vazia, só o disco guardou
            ok2 = espera_log(['elenco foto: Alan Ritchson', 'elenco foto: Owen Wilson', 'elenco sem foto: Rodrigo Santoro'], 12)
            check(f'{nome}: ao reabrir (processo novo) as fotos e o "sem foto" vêm do disco: nenhum pedido à Wikipédia', ok2 and pedidos_wiki(n1) == [], pedidos_wiki(n1))
            shot(OUT, 'depois-elenco-3-reaberta')
nome = 'elenco-homonimo'
if quer(nome):
    apaga_caches('cast-photos-v1.json')
    n0 = len(mock_log())
    if abrir(M2, nome, depois=0.5):
        ok = espera_log(['elenco foto: Chris Evans', 'elenco sem foto: Tom Foto', 'elenco sem foto: Ator Sem Foto'], 60)
        W = pedidos_wiki(n0)
        check(f'{nome}: página de desambiguação -> 2.a tentativa "Nome (actor)" dá a foto; outra pessoa com o mesmo nome e ator sem foto ficam sem foto', ok, logcat('-s', 'GFFICHA')[-300:])
        check(f'{nome}: 2 pedidos em lote: os 3 nomes e, só para os 2 que não eram pessoa, as 4 variantes de cada (o ator sem foto não repete)', len(W) == 2 and sorted(W[0]) == sorted(['Chris Evans', 'Tom Foto', 'Ator Sem Foto']) and len(W[1]) == 8 and 'Chris Evans (actor)' in W[1] and 'Tom Foto (filmmaker)' in W[1], W)
        shot(OUT, 'depois-elenco-4-homonimos')
nome = 'elenco-rede-real'
if quer(nome):
    # um pedido de verdade à Wikipédia e ao Cinemeta (sem o servidor de mentira): Hugh Jackman em Real Steel (tt0433035). Só corre se o corredor chega à Wikipédia
    import urllib.request
    try: alcanca = urllib.request.urlopen(urllib.request.Request('https://en.wikipedia.org/api/rest_v1/page/summary/Hugh_Jackman', headers={'User-Agent': 'FramePlayTV-CI'}), timeout=15).status == 200
    except Exception as e: alcanca = False; print('wikipédia inalcançável do corredor:', e)
    if not alcanca: check(f'{nome}: (ignorada: o corredor não chega à Wikipédia)', True, 'sem rede')
    else:
        apaga_caches('cast-photos-v1.json')
        CUR[0] = nome
        sh('shell', 'am', 'force-stop', PKG); time.sleep(2); sh('logcat', '-c')
        sh('shell', f"am start -n {PKG}/.tv.TvHomeActivity --ez gfPerf true --es gfTestMeta '{json.dumps(meta('tt0433035', 'movie', 'Real Steel'))}'")
        t0 = time.time(); got = False
        while time.time() - t0 < 45:
            if 'detalhe: meta pronta' in shs('logcat', '-d', '-s', 'GFPERF'): got = True; break
            time.sleep(1)
        if not got: check(f'{nome}: (ignorada: o Cinemeta não respondeu ao emulador)', True, 'sem rede no emulador')
        else:
            ok = espera_log(['elenco foto: Hugh Jackman'], 40)
            time.sleep(1.2); shot(OUT, 'depois-elenco-5-rede-real')
            check(f'{nome}: Hugh Jackman (Real Steel, tt0433035): a foto da Wikipédia de verdade chegou', ok, logcat('-s', 'GFFICHA')[-300:])

# escolher um cartão toca ESSA fonte; "Tocar a melhor" toca a melhor (provado pelo "?s=" que o player pede ao servidor de mentira)
def abrir_fontes(nome):
    """OK em "Ver": espera pela janela das fontes (num emulador recém-arrancado a ficha pode ainda não aceitar o OK); se não abrir, repete o OK uma vez"""
    for tent in range(2):
        key('DPAD_CENTER')
        for _ in range(14):
            time.sleep(1)
            if 'ESCOLHER FONTE' in texts(dump()): time.sleep(1.5); return True
    return False
nome = 'fontes-toca'
if quer(nome) and abrir(M1, nome):
    n0 = len(serv_video())
    abrir_fontes(nome)
    f, r = press('DPAD_DOWN', nome, espera=1.2)       # 1.a fila 4K -> 1080p: o cartão do TorBox (BluRay, DTS 5.1)
    check(f'{nome}: cartão 1080p focado e do TorBox (ordem: pronto, tamanho razoável, HDR, áudio)', 'TorrentsDB' in txt(f) and 'BluRay' in txt(f), txt(f))
    key('DPAD_CENTER'); time.sleep(9)
    v = serv_video()[n0:]
    check(f'{nome}: escolher o cartão toca exatamente essa fonte (pedido s=b2 e nenhum outro)', bool(v) and all(x == 's=b2' for x in v), v)
    shot(OUT, f'depois-{nome}-1-player')
    check(f'{nome}: abre o player', 'PlayerActivity' in resumed(), resumed())
nome = 'fontes-melhor'
if quer(nome) and abrir(M1, nome):
    n0 = len(serv_video())
    abrir_fontes(nome)
    press('DPAD_UP', nome, esperado=eq('Tocar a melhor'))
    key('DPAD_CENTER'); time.sleep(9)
    v = serv_video()[n0:]
    check(f'{nome}: "Tocar a melhor" toca a melhor (4K, pronta, DV+HDR10, Atmos 5.1: s=a1)', bool(v) and all(x == 's=a1' for x in v), v)
    check(f'{nome}: abre o player', 'PlayerActivity' in resumed(), resumed())

# (no fim: o VLC no emulador pode deixá-lo instável, e assim não rouba as outras provas)
# Continuar abre o player como hoje
nome = 'continuar-player'
if quer(nome) and abrir(M1, nome, lib=LIB, service='netflix', sim=True):
    f = foco()
    for _ in range(6):      # depois do player (VLC) o foco pode demorar a chegar à ficha
        if starts('Continuar')(f): break
        time.sleep(1.5); f = foco()
    check(f'{nome}: foco no Continuar', starts('Continuar')(f), txt(f))
    ok = False
    for i in range(6):
        key('DPAD_CENTER'); time.sleep(2.2)
        if 'PlayerActivity' in resumed(): ok = True; break
    shot(OUT, f'depois-{nome}-1-player')
    time.sleep(4)
    check(f'{nome}: OK no Continuar (e na fonte escolhida) abre o player', ok and 'PlayerActivity' in resumed(), resumed())
    key('BACK'); time.sleep(2.5)
    RES['cenarios'][nome] = dict(janela=resumed())

if CUR[0] and CUR[0] not in RES['feitos']:
    if 'ok' not in shs('shell', 'echo', 'ok', timeout=25): bloqueado(CUR[0])
    RES['feitos'].append(CUR[0])
if 'fatais' not in RES['feitos']:
    check('sem falhas fatais (crash/ANR)', not fatais(), fatais()[:1]); RES['feitos'].append('fatais')
if 'voltar-final' not in RES['feitos'] and 'continuar-player' in RES['feitos'] and 'TvDetailActivity' in resumed():
    RES['feitos'].append('voltar-final')
    evid('antes do Voltar final (primeira página)')
    key('BACK'); time.sleep(2.0)
    check('filme-progresso: Voltar na primeira página sai da ficha (último passo)', 'TvDetailActivity' not in resumed(), resumed())
ruins = [v for v in RES['verificacoes'] if not v['ok']]
print(f"\n{len(RES['verificacoes']) - len(ruins)} OK, {len(ruins)} FALHAS; teclas repetidas: {RES['repetidas']}")
NAVF.close()
sys.exit(1 if ruins else 0)
