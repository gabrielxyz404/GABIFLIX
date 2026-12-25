"""data/sugestoes.json: os títulos de onde a Início tira as sugestões de cada perfil (a escolha é feita no aparelho, por ui/js/sugestoes-regra.js; o histórico de ninguém sai de lá).
Só entra quem tem uma foto boa para o ecrã todo do telemóvel: nítida, e com pelo menos uma cara grande inteira na fatia que se vê (as medidas são as de fotos-destaque.py). Assim qualquer
título que apareça, hoje ou daqui a um ano, tem uma foto que serve: quem não passa não é sugerido.
Corre no GitHub Actions depois de build-catalogs.mjs (usa .filas-pool). Mede no máximo o que couber em MINUTOS; o que falta fica para a corrida seguinte (data/sugestoes-cache.json guarda o que já se sabe).
Uso: python3 tools/build-sugestoes.py [minutos]"""
import concurrent.futures, datetime, glob, importlib, json, math, os, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); F = importlib.import_module('fotos-destaque')
DIR, POOL, V, DIAS, MAX, POR_GENERO = 'data', '.filas-pool', 2, 150, 1100, 60
CACHE, SAIDA = f'{DIR}/sugestoes-cache.json', f'{DIR}/sugestoes.json'
ANIMACAO, REALITY, DOC = 1, 11, 4   # índices de GENRE_IDS (build-catalogs.mjs)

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
                if m.get('id', '').startswith('tt') and m.get('name') and m.get('poster') and m.get('g') and (m.get('vt') or 0) >= 4000 and (m.get('sc') or 0) >= 6.4 and REALITY not in m['g']: por.setdefault(m['id'], m)
    l = sorted(por.values(), key=lambda m: -interesse(m, ano)); ids, out = set(), []
    def junta(m):
        if m['id'] not in ids: ids.add(m['id']); out.append(m)
    for m in l[:MAX // 2]: junta(m)
    conta = {}
    for m in l:
        for g in m['g'][:2]:
            if conta.get((g, m['type']), 0) < POR_GENERO: conta[(g, m['type'])] = conta.get((g, m['type']), 0) + 1; junta(m)
    return out[:MAX]

def serve(r, m):
    """a foto escolhida presta para encher o ecrã? Nítida, alta que chegue e com uma cara inteira bem à vista; a animação passa sem cara (o detetor só conhece pessoas)"""
    if not r or r['det'] < 90 or r['h'] < 1000 or r['ch'] < 1: return False   # ch: nada de fatias com um lado vazio
    return (r['s'] >= 0.12 and r['cara'] >= 0.16) or (ANIMACAO in m['g'] and r['det'] >= 150)

def gente(m):
    try: j = json.loads(F.pede(f"https://v3-cinemeta.strem.io/meta/{m['type']}/{m['id']}.json"))['meta']
    except Exception: return None
    lista = lambda v: [str(x) for x in (v if isinstance(v, list) else [v] if v else [])]
    return {'d': lista(j.get('director'))[:2], 'c': lista(j.get('cast'))[:4]}

def mede(m):
    r = F.escolhe(m); ok = serve(r, m); c = {'v': V, 'dia': datetime.date.today().isoformat(), 'ok': int(ok)}
    if ok:
        c.update(hd=r['u'], fx=r['fx'] if r['fx'] is not None else 50); c.update(gente(m) or {'d': [], 'c': []})
    return c

def main():
    minutos = float(sys.argv[1]) if len(sys.argv) > 1 else 14; fim = time.time() + minutos * 60; hoje = datetime.date.today(); lim = (hoje - datetime.timedelta(days=DIAS)).isoformat()
    pools = [json.load(open(f)) for f in sorted(glob.glob(f'{POOL}/*.json')) if not f.endswith('oscars.json')]
    if not pools: print('sem .filas-pool: fica o ficheiro anterior'); return
    try: cache = {k: c for k, c in json.load(open(CACHE)).items() if c.get('v') == V and c.get('dia', '') > lim}
    except Exception: cache = {}
    alvo = candidatos(pools, hoje.year); falta = [m for m in alvo if m['id'] not in cache]; novos = 0
    def um(m): return mede(m) if time.time() < fim else None
    with concurrent.futures.ThreadPoolExecutor(5) as p:
        for m, c in zip(falta, p.map(um, falta)):
            if c: cache[m['id']] = c; novos += 1
    out = []
    for m in alvo:
        c = cache.get(m['id'])
        if not c or not c['ok']: continue
        x = {'id': m['id'], 'type': m['type'], 'name': m['name'], 'poster': m['poster'], 'g': m['g'], 'n': round(interesse(m, hoje.year), 2), 'hd': c['hd'], 'fx': c['fx'], 'd': c.get('d', []), 'c': c.get('c', [])}
        for k in ('releaseInfo', 'en', 'background'):
            if m.get(k): x[k] = m[k]
        out.append(x)
    with open(CACHE, 'w') as o: json.dump(cache, o, ensure_ascii=False, separators=(',', ':'), sort_keys=True)
    if len(out) >= 40:
        with open(SAIDA, 'w') as o: json.dump({'t': out}, o, ensure_ascii=False, separators=(',', ':'))
    print(f'{len(alvo)} candidatos, {novos} medidos agora ({len(falta) - novos} por medir), {len(out)} com foto boa, {os.path.getsize(SAIDA) // 1024 if os.path.exists(SAIDA) else 0} KB')
    print('géneros:', {g: sum(g in x['g'] for x in out) for g in range(18)}, 'séries:', sum(x['type'] == 'series' for x in out)); print('recusados:', [m['name'] for m in alvo if m['id'] in cache and not cache[m['id']]['ok']][:25]); print('aceites:', [(x['name'], x['hd'].split('/')[2][-12:] + '/' + x['hd'].split('/')[-2][:9], x['fx']) for x in out[:25]])

if __name__ == '__main__': main()
