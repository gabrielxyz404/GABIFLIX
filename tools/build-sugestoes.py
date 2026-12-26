"""data/sugestoes.json: os títulos de onde a Início tira as sugestões de cada perfil (a escolha é feita no aparelho, por ui/js/sugestoes-regra.js; o histórico de ninguém sai de lá).
Só entra quem tem um cartaz bom para encher o telemóvel (cz): grande, nítido e ao alto. Assim qualquer título que apareça, hoje ou daqui a um ano, tem uma imagem que serve: quem não passa não é
sugerido. E uma foto larga (background) nítida para o computador,
o tablet e a TV, com o enquadramento (wx, wy) que deixa as caras inteiras e fora do texto.
Corre no GitHub Actions depois de build-catalogs.mjs (usa .filas-pool). Mede no máximo o que couber em MINUTOS; o que falta fica para a corrida seguinte (data/sugestoes-cache.json guarda o que já se sabe).
Uso: python3 tools/build-sugestoes.py [minutos]"""
import concurrent.futures, datetime, glob, importlib, json, math, os, random, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); F = importlib.import_module('fotos-destaque')
DIR, POOL, V, DIAS, MAX, POR_GENERO = 'data', '.filas-pool', 7, 150, 9000, 170
CACHE, SAIDA = f'{DIR}/sugestoes-cache.json', f'{DIR}/sugestoes.json'
REALITY = 11   # índices de GENRE_IDS (build-catalogs.mjs)

def interesse(m, ano):
    """quanto vale a pena sugerir: nota do IMDb (com travão a quem tem poucos votos), popularidade e um empurrão aos recentes"""
    v, s, y = m.get('vt') or 0, m.get('sc') or 0, m.get('y') or 0
    return (v * s + 15000 * 6.5) / (v + 15000) + 0.25 * math.log10(max(10, v)) + (0.35 if y >= ano - 3 else 0)

def candidatos(pools, ano):
    """os melhores no geral e, a seguir, os melhores de cada género (para quem só vê terror ou anime também haver por onde escolher)"""
    por = {}
    for p in pools:
        for t in ('movie', 'series'):
            for m in p.get(t) or []:
                if m.get('id', '').startswith('tt') and m.get('name') and m.get('poster') and m.get('g') and (m.get('vt') or 0) >= 800 and (m.get('sc') or 0) >= 6.0 and REALITY not in m['g']: por.setdefault(m['id'], m)
    l = sorted(por.values(), key=lambda m: -interesse(m, ano)); ids, out = set(), []
    def junta(m):
        if m['id'] not in ids: ids.add(m['id']); out.append(m)
    for m in l[:MAX // 2]: junta(m)
    conta = {}
    for m in l:
        for g in m['g'][:2]:
            if conta.get((g, m['type']), 0) < POR_GENERO: conta[(g, m['type'])] = conta.get((g, m['type']), 0) + 1; junta(m)
    return out[:MAX]

POR_DIA = 1500
def do_dia(l, dia):
    """os títulos que vão hoje para a app: um sorteio diferente todos os dias entre TODOS os que têm imagens boas (o ficheiro fica sempre do mesmo tamanho, por muitos milhares que a lista tenha).
    Os mais bem vistos saem mais vezes, mas cada género e cada tipo tem sempre por onde escolher"""
    if len(l) <= POR_DIA: return l
    r = random.Random(dia); ordem = sorted(l, key=lambda x: -r.random() ** (1 / max(0.2, x['n'] - 5.5))); ids, conta = set(), {}
    for x in ordem:
        k = (x['g'][0], x['type'])
        if conta.get(k, 0) < 20: conta[k] = conta.get(k, 0) + 1; ids.add(x['id'])
    for x in ordem:
        if len(ids) >= POR_DIA: break
        ids.add(x['id'])
    return [x for x in l if x['id'] in ids]

def cartaz(m):
    """o cartaz em português (ou o internacional) do TMDB, medido: grande que chegue para encher um telemóvel, nítido, ao alto e com imagem de um lado ao outro. None = não serve"""
    import cv2, numpy as np
    p = (F.tmdb(m) or {}).get('poster') or ''
    if 'image.tmdb.org/t/p/' not in p: return None
    n = p.rsplit('/', 1)[1]; u = f'https://image.tmdb.org/t/p/w1280/{n}'
    try: b = F.pede(u); o = cv2.imdecode(np.frombuffer(F.pede(f'https://image.tmdb.org/t/p/original/{n}'), np.uint8), cv2.IMREAD_REDUCED_GRAYSCALE_2)
    except Exception: return None
    a = cv2.imdecode(np.frombuffer(b, np.uint8), 0)
    if a is None or o is None or o.shape[1] * 2 < 1000: return None   # o tamanho verdadeiro é o do original: o w1280 pode ser uma ampliação
    h, w = a.shape; det = float(cv2.Laplacian(cv2.resize(a, (1080, round(1080 * h / w)), interpolation=cv2.INTER_AREA), cv2.CV_64F).var()); q = w // 4
    cheio = min(float(a[int(h * 0.12):int(h * 0.8), k * q:(k + 1) * q].std()) for k in range(4))
    return {'cz': u, 'det': round(det), 'kb': len(b) // 1024, 'std': round(cheio), 'prop': round(h / w, 2)}

def gente(m):
    try: j = json.loads(F.pede(f"https://v3-cinemeta.strem.io/meta/{m['type']}/{m['id']}.json"))['meta']
    except Exception: return None
    lista = lambda v: [str(x) for x in (v if isinstance(v, list) else [v] if v else [])]
    return {'d': lista(j.get('director'))[:2], 'c': lista(j.get('cast'))[:4]}

def ecra_largo(caras, asp):
    """(nota, wx, wy): como mostrar a foto larga no computador e no tablet deitado, onde ocupa 125% da largura e o texto fica em baixo à esquerda. wx: 0 mostra a borda esquerda, 100 a direita;
    wy: o mesmo de cima para baixo. As caras têm de ficar inteiras e fora do texto, tanto num ecrã 16:10 como num 16:9"""
    melhor = (-9.0, 85, 25)
    for wx in range(0, 101, 5):
        for wy in (0, 15, 25, 40, 60):
            s = 0.0
            for A in (1.6, 1.78):
                B = 1.25 * A; f = min(1.0, B / asp); alt = min(1.0, asp / B); x0 = (1 - f) / 2 + 0.2 * f * wx / 100; L = 0.8 * f; y0 = (1 - alt) * wy / 100
                for x, y, l, a, c in caras:
                    p = math.sqrt(max(0, l * a)) * c; u0, u1, v0, v1 = (x - x0) / L, (x + l - x0) / L, (y - y0) / alt, (y + a - y0) / alt
                    if u1 <= 0 or u0 >= 1: s -= 0.3 * p; continue
                    if u0 < -0.01 or u1 > 1.01 or v0 < -0.02 or v1 > 1: s -= 0.8 * p; continue
                    s += p * (-0.2 if u0 < 0.4 and v1 > 0.56 else 0.7 if v0 < 0.09 else 1) * (1 - 0.25 * abs((u0 + u1) / 2 - 0.6))
            s = s / 2 - 0.0002 * abs(wx - 85) - 0.0002 * abs(wy - 25)
            if s > melhor[0]: melhor = (s, wx, wy)
    return melhor

def tv(caras, asp):
    """que parte da foto a TV mostra (0 = o cimo, 100 = o fundo): a caixa é mais larga do que a foto e corta em cima ou em baixo; as caras ficam inteiras e acima do texto"""
    melhor = (-9.0, 10)
    for ty in range(0, 101, 5):
        s = 0.0
        for A in (1.6, 2.1):
            alt = min(1.0, asp / A); y0 = (1 - alt) * ty / 100
            for x, y, l, a, c in caras:
                v0, v1 = (y - y0) / alt, (y + a - y0) / alt; s += math.sqrt(max(0, l * a)) * c * (-0.8 if v0 < -0.01 or v1 > 0.95 else 0.6 if v0 < 0.06 or v1 > 0.75 else 1)
        s -= 0.0005 * abs(ty - 10)
        if s > melhor[0]: melhor = (s, ty)
    return melhor[1]

def larga(m):
    """a melhor foto larga (computador, tablet e TV): a com mais detalhe a sério e com as caras à vista. None = nenhuma presta"""
    l = []
    for r in filter(None, map(F.mede, F.origens(m))):
        if r['h'] < 1000: continue
        s, wx, wy = ecra_largo(r['cx'], r['asp'])
        l.append((F.nota(min(s, 0.45), r['det'], r['kb'], r['h'], r['fino']), {'ws': round(s, 3), 'bd': r['det'], 'bg': r['u'], 'wx': wx, 'wy': wy, 'ty': tv(r['cx'], r['asp']), 'bh': r['h']}))
    return max(l, key=lambda x: x[0])[1] if l else None

def mede(m):
    """só mede; quem decide é passa(), para se poder afinar a regra sem voltar a descarregar as fotos"""
    if F.tmdb(m) is None: return None   # o serviço não respondeu: fica para a próxima corrida, não se dá por mau
    r = cartaz(m); g = larga(m) if r else None; c = {'v': V, 'dia': datetime.date.today().isoformat()}
    if r: c.update(r)
    if g: c.update(g)
    if passa(c): c.update(gente(m) or {'d': [], 'c': []})
    return c

def passa(c, std=5, det=80, bd=110, ws=-0.12):
    if not c.get('cz') or not (1.4 <= c['prop'] <= 1.56) or c['det'] < det or c['kb'] > 900 or c['std'] < std: return False
    return bool(c.get('bg')) and c['bd'] >= bd and c['ws'] >= ws

def main():
    minutos = float(sys.argv[1]) if len(sys.argv) > 1 else 14; fim = time.time() + minutos * 60; hoje = datetime.date.today(); lim = (hoje - datetime.timedelta(days=DIAS)).isoformat()
    pools = [json.load(open(f)) for f in sorted(glob.glob(f'{POOL}/*.json')) if not f.endswith('oscars.json')]
    if not pools: print('sem .filas-pool: fica o ficheiro anterior'); return
    try: cache = {k: c for k, c in json.load(open(CACHE)).items() if c.get('v') == V and c.get('dia', '') > lim}
    except Exception: cache = {}
    F._estado['fim'] = fim; alvo = candidatos(pools, hoje.year); falta = [m for m in alvo if m['id'] not in cache]; novos = 0
    def um(m): return mede(m) if time.time() < fim else None
    with concurrent.futures.ThreadPoolExecutor(12) as p:
        for m, c in zip(falta, p.map(um, falta)):
            if c: cache[m['id']] = c; novos += 1
    out = []
    for m in alvo:
        c = cache.get(m['id'])
        if not c or not passa(c): continue
        x = {'id': m['id'], 'type': m['type'], 'name': m['name'], 'poster': m['poster'], 'g': m['g'], 'n': round(interesse(m, hoje.year), 2), 'cz': c['cz'], 'background': c['bg'], 'wx': c['wx'], 'wy': c['wy'], 'ty': c['ty'], **({'hi': 1} if c['bh'] >= 1400 else {}), 'd': c.get('d', []), 'c': c.get('c', [])}
        for k in ('releaseInfo', 'en'):
            if m.get(k): x[k] = m[k]
        out.append(x)
    with open(CACHE, 'w') as o: o.write('{' + ',\n'.join(json.dumps(k) + ':' + json.dumps(cache[k], ensure_ascii=False, separators=(',', ':'), sort_keys=True) for k in sorted(cache)) + '}')   # uma linha por título: o git só guarda o que mudou
    todos = out; out = do_dia(out, hoje.isoformat())
    if len(out) >= 40:
        with open(SAIDA, 'w') as o: json.dump({'t': out}, o, ensure_ascii=False, separators=(',', ':'))
    print(f'{len(alvo)} candidatos, {novos} medidos agora ({len(falta) - novos} por medir), {len(todos)} com imagens boas, {len(out)} hoje na app, {os.path.getsize(SAIDA) // 1024 if os.path.exists(SAIDA) else 0} KB')
    print('pedidos ao TMDB:', dict(F.ERROS), 'passo final', round(F._estado['passo'], 2))
    print('géneros:', {g: sum(g in x['g'] for x in out) for g in range(18)}, 'séries:', sum(x['type'] == 'series' for x in out)); print('recusados:', [m['name'] for m in alvo if m['id'] in cache and not passa(cache[m['id']])][:25]); print('aceites:', [x['name'] for x in out[:25]], 'fotos largas de 1440 ou mais:', sum(c.get('bh', 0) >= 1440 and passa(c) for c in cache.values()), 'só 1080:', sum(1000 <= c.get('bh', 0) < 1440 and passa(c) for c in cache.values()), 'KB médios:', sum(c.get('kb', 0) for c in cache.values() if passa(c)) // max(1, len(out)))

if __name__ == '__main__': main()
