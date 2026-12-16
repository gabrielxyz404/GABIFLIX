#!/usr/bin/env python3
"""Auditoria do catálogo: corre pesquisas de teste contra o Cinemeta v3 (público, sem chave) e o índice local,
e mede capa e ficha de cada resultado. Uso: auditar.py <pasta-de-saída>"""
import json, sys, os, re, time, urllib.request, urllib.parse, unicodedata
from concurrent.futures import ThreadPoolExecutor

CM = 'https://v3-cinemeta.strem.io'
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
QUERIES = ['pokemon', 'pokémon', 'one piece', 'naruto', 'dragon ball', 'os simpsons', 'simpsons', 'la casa de papel', 'money heist', 'rebelde',
           'chaves', 'avatar', 'dark', 'bluey', 'breaking bad', 'stranger things', 'the boys', 'ataque dos titas', 'attack on titan', 'demon slayer',
           'digimon', 'bob esponja', 'spongebob', 'peppa pig', 'patrulha pata', 'homem aranha', 'spider-man', 'vingadores', 'harry potter',
           'senhor dos aneis', 'toy story', 'o rei leao', 'round 6', 'squid game', 'elite', 'a casa do dragao', 'game of thrones', 'friends',
           'the office', 'cavaleiros do zodiaco', 'yu-gi-oh', 'my hero academia', 'jujutsu kaisen', 'one punch man', 'death note', 'fullmetal alchemist']

def get(url, t=12):
    for i in range(2):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'fp-auditoria'}), timeout=t) as r:
                return r.status, r.read()
        except urllib.error.HTTPError as e: return e.code, b''
        except Exception: time.sleep(1)
    return 0, b''

def jget(url):
    s, b = get(url)
    try: return s, json.loads(b)
    except Exception: return s, None

def head(url):
    try:
        with urllib.request.urlopen(urllib.request.Request(url, method='GET', headers={'User-Agent': 'fp-auditoria', 'Range': 'bytes=0-64'}), timeout=12) as r:
            return r.status
    except urllib.error.HTTPError as e: return e.code
    except Exception: return 0

def norm(s):
    s = unicodedata.normalize('NFD', s or ''); s = ''.join(c for c in s if unicodedata.category(c) != 'Mn').lower()
    return re.sub(r'[^a-z0-9]+', ' ', s).strip()

idx = json.load(open('data/search-index.json'))['t']
def local(q, lim=40):
    nq = norm(q); toks = nq.split(); b = [[], [], [], []]
    for r in idx:
        n = ' ' + norm(r[2]) + ' '
        if n == ' ' + nq + ' ': sc = 0
        elif n.startswith(' ' + nq): sc = 1
        elif all((' ' + t) in n for t in toks): sc = 2
        elif len(nq) >= 3 and all(t in n for t in toks): sc = 3
        else: continue
        if len(b[sc]) < lim: b[sc].append(r)
    return (b[0] + b[1] + b[2] + b[3])[:lim]

report = {'queries': [], 'index_meta': {}}
def one(q):
    res = {'q': q, 'cinemeta': [], 'local': []}
    for ty in ('movie', 'series'):
        s, d = jget(f'{CM}/catalog/{ty}/top/search={urllib.parse.quote(q)}.json')
        res.setdefault('http', {})[ty] = s
        for m in ((d or {}).get('metas') or [])[:40]:
            res['cinemeta'].append({'id': m.get('id'), 'type': ty, 'name': m.get('name'), 'year': m.get('releaseInfo') or m.get('year'), 'poster': m.get('poster') or ''})
    for r in local(q): res['local'].append({'id': r[0], 'type': 'series' if r[1] == 's' else 'movie', 'name': r[2], 'year': r[3], 'poster': r[4]})
    return res
with ThreadPoolExecutor(8) as ex: report['queries'] = list(ex.map(one, QUERIES))

# para cada resultado (local + cinemeta, dedup): ficha abre? capa existe? (capa do resultado, ou recuo metahub)
items = {}
for r in report['queries']:
    for src in ('local', 'cinemeta'):
        for m in r[src]:
            if m['id'] and m['id'] not in items: items[m['id']] = dict(m, src=src)
def probe(m):
    s, d = jget(f"{CM}/meta/{m['type']}/{m['id']}.json")
    meta = (d or {}).get('meta') if isinstance(d, dict) else None
    m['meta_http'] = s; m['meta_ok'] = bool(meta)
    if meta:
        m['meta_poster'] = bool(meta.get('poster')); m['meta_videos'] = len(meta.get('videos') or []); m['meta_name'] = meta.get('name')
    # tipo trocado?
    if not meta:
        other = 'series' if m['type'] == 'movie' else 'movie'
        s2, d2 = jget(f"{CM}/meta/{other}/{m['id']}.json")
        m['meta_ok_outro_tipo'] = bool((d2 or {}).get('meta')) if isinstance(d2, dict) else False
    m['poster_http'] = head(m['poster']) if m['poster'] else None
    m['metahub_poster_http'] = head(f"https://images.metahub.space/poster/medium/{m['id']}/img") if re.match(r'tt\d+$', m['id'] or '') else None
    return m
with ThreadPoolExecutor(12) as ex: list(ex.map(probe, items.values()))
report['items'] = items

# varredura: a ficha de TODO o índice local abre no Cinemeta? (limite de tempo)
t0 = time.time(); ok = bad = 0; badl = []
def chk(r):
    ty = 'series' if r[1] == 's' else 'movie'
    s, d = jget(f'{CM}/meta/{ty}/{r[0]}.json')
    return r, bool((d or {}).get('meta')) if isinstance(d, dict) else False, s
rows = idx[:]
with ThreadPoolExecutor(24) as ex:
    for r, good, s in ex.map(chk, rows):
        if good: ok += 1
        else: bad += 1; badl.append([r[0], r[1], r[2], r[3], s])
        if time.time() - t0 > 900: break
report['index_meta'] = {'testados': ok + bad, 'de': len(rows), 'abre': ok, 'falha': bad, 'exemplos_falha': badl[:150]}
json.dump(report, open(f'{OUT}/relatorio.json', 'w'), ensure_ascii=False, indent=1)

# resumo legível
L = []
tot = len(QUERIES); found = 0; nop = 0; nometa = 0
for r in report['queries']:
    allr = r['local'] + r['cinemeta']
    ids = {m['id'] for m in allr}
    its = [items[i] for i in ids if i in items]
    sp = [m for m in its if not m['poster'] and not m.get('metahub_poster_http') == 200]
    nm = [m for m in its if not m.get('meta_ok')]
    if its: found += 1
    nop += len(sp); nometa += len(nm)
    L.append(f"{r['q']:22} http={r['http']} local={len(r['local'])} cinemeta={len(r['cinemeta'])} semCapa(sem recuo)={len(sp)} semFicha={len(nm)}")
    for m in nm[:6]: L.append(f"    SEM FICHA {m['id']} {m['type']} {m['name']} ({m['src']}) http={m['meta_http']} outroTipo={m.get('meta_ok_outro_tipo')}")
    for m in [m for m in its if not m['poster']][:6]: L.append(f"    SEM CAPA {m['id']} {m['type']} {m['name']} ({m['src']}) metahub={m.get('metahub_poster_http')}")
L.insert(0, f"Pesquisas com resultados: {found}/{tot}; resultados sem capa e sem recuo: {nop}; sem ficha: {nometa}; itens únicos: {len(items)}")
L.insert(1, f"Índice local: {report['index_meta']['abre']} abrem / {report['index_meta']['testados']} testados de {report['index_meta']['de']}")
open(f'{OUT}/resumo.txt', 'w').write('\n'.join(L))
print('\n'.join(L[:80]))
