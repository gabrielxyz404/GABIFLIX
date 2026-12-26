"""A melhor foto e o melhor enquadramento de cada destaque, para o telemóvel (onde só se vê uma fatia ao alto de uma foto larga).
Para os destaques da Início (data/destaques.json) e das páginas dos serviços (o destaque e os 6 primeiros filmes do Top 10 em data/*-filas.json) compara três origens
(JustWatch, metahub e TMDB), mede o detalhe real de cada foto (há fotos grandes que são ampliações desfocadas) e procura as caras. Escreve em cada título:
  hd = endereço da melhor foto; fx = onde fica o centro da fatia, de 0 (esquerda) a 100 (direita), tal como o object-position do CSS.
Não guarda foto nenhuma, só endereços. Sem rede ou sem resposta, o título fica como estava e a app usa a foto de sempre.
Uso: python3 tools/fotos-destaque.py   (no GitHub Actions, depois de build-destaques.mjs; precisa de opencv-python-headless)
Deteção de caras: YuNet (OpenCV Zoo, licença MIT), em tools/modelos/."""
import collections, concurrent.futures, datetime, glob, json, math, os, threading, time, urllib.error, urllib.parse, urllib.request

AQUI = os.path.dirname(os.path.abspath(__file__)); DIR = 'data'; CACHE = f'{DIR}/fotos-cache.json'; DIAS = 30; V = 3
LARG = 412 / 650   # largura/altura da fatia que o telemóvel mostra

def janela(caras, aspeto):
    """(nota, fx): a fatia que apanha melhor as caras. Caras inteiras somam (mais as grandes, as do meio e as que não ficam por baixo dos logótipos do topo); caras cortadas descontam"""
    larg = min(1.0, LARG / aspeto); melhor = (0.0, None)
    for i in range(101):
        x0 = i / 100 * (1 - larg); x1 = x0 + larg; s = 0.0
        for x, y, l, a, c in caras:
            peso = math.sqrt(max(0, l * a)) * c * (0.6 if y < 0.05 else 0.85 if y < 0.1 else 1); x = max(0.0, x)
            dentro = max(0.0, min(x1, x + l) - max(x0, x)) / l
            if dentro >= 0.98: s += peso * (1 - 0.35 * abs((x + l / 2 - x0) / larg - 0.5) * 2)
            elif dentro > 0.02: s -= peso * 0.8 * min(1, dentro * 2)
        if s > melhor[0] + 1e-9: melhor = (s, i)
    # empates: o meio do intervalo com a mesma nota já sai do peso ao centro
    return melhor

def cheia(cinza, fx):
    """a parte da fatia (em quartos, de lado a lado) que tem mesmo imagem: uma fatia com metade preta ou lisa parece uma foto estragada"""
    h, w = cinza.shape; l = min(w, h * LARG); x0 = (50 if fx is None else fx) / 100 * (w - l); q = l / 4
    return sum(float(cinza[int(h * 0.1):int(h * 0.75), int(x0 + k * q):int(x0 + (k + 1) * q)].std()) >= 14 for k in range(4)) / 4

def nota(enquadra, detalhe, kb, alto=1080, fino=0.0):
    """junta o enquadramento, o detalhe (100 = aceitável, 600 = ótimo; abaixo de 100 desce depressa), um prémio às fotos altas com detalhe fino a sério (num telefone a foto enche uns
    2000 pontos de altura: uma de 900 é ampliada o dobro) e um desconto pequeno pelo peso do ficheiro"""
    return min(enquadra, 0.45) + 0.06 * math.log2(max(1.0, min(detalhe, 600.0)) / 100) + (0.1 * min(1.0, fino / 60) if alto >= 1300 else -0.05 if alto < 1000 else 0) - kb / 16000

def pede(u, t=20):
    r = urllib.request.Request(u, headers={'User-Agent': 'Mozilla/5.0 (FramePlay)', 'Accept': 'image/webp,*/*'})
    with urllib.request.urlopen(r, timeout=t) as f: return f.read()

TMDB = 'https://tmdb.elfhosted.com/'; ERROS = collections.Counter(); _vez = threading.Lock(); _estado = {'prox': 0.0, 'passo': 0.25, 'fim': None}; _fichas = {}
def tmdb(m):
    """a ficha do título no TMDB (cartaz e foto larga), um pedido por título. O serviço recusa rajadas: os pedidos vão espaçados e, se recusar, espera-se e abranda-se. None = não respondeu (não quer dizer que não haja)"""
    i = m['id']
    if i in _fichas: return _fichas[i]
    for t in range(5):
        with _vez:
            agora = time.time(); q = max(agora, _estado['prox']); _estado['prox'] = q + _estado['passo']
        if _estado['fim'] and q > _estado['fim']: return None
        time.sleep(max(0, q - agora))
        try:
            _fichas[i] = json.loads(pede(TMDB + urllib.parse.quote('{"language":"pt-PT"}') + f"/meta/{m['type']}/{i}.json")).get('meta') or {}; ERROS['ok'] += 1; return _fichas[i]
        except urllib.error.HTTPError as e:
            ERROS[e.code] += 1
            if e.code == 404: _fichas[i] = {}; return {}
            espera = min(90, int(e.headers.get('Retry-After') or 0) or 10 * (t + 1)) if e.code in (429, 403, 503) else 3
        except Exception as e: ERROS[type(e).__name__] += 1; espera = 3
        with _vez:
            _estado['prox'] = max(_estado['prox'], time.time() + espera)
            if espera >= 10: _estado['passo'] = min(2.0, _estado['passo'] * 1.3)
    return None

def mede(u):
    import cv2, numpy as np
    try: b = pede(u)
    except Exception: return None
    a = cv2.imdecode(np.frombuffer(b, np.uint8), 1)
    if a is None or a.shape[1] < 1200: return None
    h, w = a.shape[:2]
    cinza = cv2.cvtColor(cv2.resize(a, (1920, round(1920 * h / w)), interpolation=cv2.INTER_AREA if w > 1920 else cv2.INTER_CUBIC), cv2.COLOR_BGR2GRAY)
    p = cv2.resize(a, (960, round(960 * h / w)), interpolation=cv2.INTER_AREA)
    d = cv2.FaceDetectorYN.create(f'{AQUI}/modelos/yunet_2023mar.onnx', '', (p.shape[1], p.shape[0]), 0.75, 0.3, 50); _, f = d.detect(p); H, W = p.shape[:2]
    caras = [] if f is None else [(float(c[0]) / W, float(c[1]) / H, float(c[2]) / W, float(c[3]) / H, float(c[-1])) for c in f]
    s, fx = janela(caras, w / h); det = float(cv2.Laplacian(cinza, cv2.CV_64F).var()); kb = len(b) / 1024
    fino = float(cv2.Laplacian(cv2.cvtColor(cv2.resize(a, (3200, round(3200 * h / w)), interpolation=cv2.INTER_AREA if w > 3200 else cv2.INTER_CUBIC), cv2.COLOR_BGR2GRAY), cv2.CV_64F).var()) if h >= 1300 else 0.0
    ch = cheia(cinza, fx); maior = max([c[3] for c in caras], default=0.0)
    if kb > 1600: return None   # pesada de mais para dados móveis
    return {'u': u, 'n': nota(s, det, kb, h, fino) - 0.4 * (1 - ch), 's': s, 'ch': ch, 'cara': round(maior, 3), 'fx': fx, 'det': round(det), 'fino': round(fino), 'h': h, 'kb': round(kb), 'caras': len(caras), 'cx': caras, 'asp': w / h}

def origens(m):
    i, bg = m['id'], m.get('background') or ''; l = []
    if 'images.justwatch.com/backdrop/' in bg: l.append('/'.join(bg.split('/')[:5]) + '/s1920/img.webp')
    if i.startswith('tt'):
        l.append(f'https://images.metahub.space/background/large/{i}/img')
        j = (tmdb(m) or {}).get('background') or ''
        if 'image.tmdb.org/t/p/' in j: l += ['https://image.tmdb.org/t/p/w1920/' + j.rsplit('/', 1)[1], 'https://image.tmdb.org/t/p/original/' + j.rsplit('/', 1)[1]]
    return l

def escolhe(m):
    r = [x for x in map(mede, origens(m)) if x]
    return max(r, key=lambda x: x['n']) if r else None

def main():
    hoje = datetime.date.today(); lim = (hoje - datetime.timedelta(days=DIAS)).isoformat()
    try: cache = {k: c for k, c in json.load(open(CACHE)).items() if c.get('v') == V and c.get('dia', '') > lim}
    except Exception: cache = {}
    ficheiros = {}; alvo = {}
    for f in [f'{DIR}/destaques.json'] + sorted(glob.glob(f'{DIR}/*-filas.json')):
        try: d = json.load(open(f))
        except Exception: continue
        ms = list(d.values()) if f.endswith('destaques.json') else [d.get('destaque')] + ((d.get('filas') or [{}])[0].get('metas') or [])[:6]
        ms = [m for m in ms if isinstance(m, dict) and m.get('id') and m.get('type')]; ficheiros[f] = (d, ms)
        for m in ms: alvo.setdefault(m['id'], m)
    falta = [m for i, m in alvo.items() if i not in cache]
    with concurrent.futures.ThreadPoolExecutor(4) as p:
        for m, r in zip(falta, p.map(escolhe, falta)):
            if r: cache[m['id']] = {'v': V, 'dia': hoje.isoformat(), 'hd': r['u'], 'fx': r['fx']}; print(f"  {m.get('name')}: {r['u']} fx={r['fx']} detalhe={r['det']} {r['kb']} KB caras={r['caras']}")
            else: print(f"  {m.get('name')}: sem foto melhor")
    for f, (d, ms) in ficheiros.items():
        for m in ms:
            c = cache.get(m['id']); m.pop('hd', None); m.pop('fx', None)
            if c:
                m['hd'] = c['hd']
                if c.get('fx') is not None: m['fx'] = c['fx']
        with open(f, 'w') as o: json.dump(d, o, ensure_ascii=False, separators=(',', ':'))
    with open(CACHE, 'w') as o: json.dump(cache, o, ensure_ascii=False, separators=(',', ':'), sort_keys=True)
    print(f'{len(alvo)} títulos, {len(falta)} medidos agora')

if __name__ == '__main__': main()
