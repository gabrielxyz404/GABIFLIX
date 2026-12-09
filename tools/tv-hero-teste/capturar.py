#!/usr/bin/env python3
"""Capturas 1920x1080 da ficha da TV (emulador Android TV) para escolher o desenho do topo: o "atual" (gfHero=0) e o desenho deste branch, com os MESMOS títulos
e com metadados e imagens reais (Cinemeta público; o servidor de mentira só serve a conta e as fontes, sem chaves de Real-Debrid/TorBox/addons).
Uso: capturar.py APK SAIDA N   (N = gfHero deste branch: 1 A, 2 B, 3 C). Escreve SAIDA/atual/*.png, SAIDA/<a|b|c>/*.png, SAIDA/log-*.txt e SAIDA/resumo.md."""
import sys, os, json, time, re, urllib.request
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'tv-ficha-teste'))
import comum
from comum import *

apk, OUT, N = sys.argv[1], sys.argv[2], int(sys.argv[3])
LETRA = {1: 'a', 2: 'b', 3: 'c'}[N]
TITULOS = [('narnia', 'tt0363771', 'movie'), ('fantastic-four', 'tt10676052', 'movie'), ('the-batman', 'tt1877830', 'movie')]
os.makedirs(OUT, exist_ok=True)
HERO = [0]

def go_script(meta, lib=None, service=None, sim=False):
    extra = f"--ez gfPerf true --ei gfHero {HERO[0]} --es gfTestApi {MOCK} --es gfTestMeta '{json.dumps(meta, ensure_ascii=False)}' "
    if service: extra += f"--es gfTestService {service} "
    return f"am start -n {PKG}/.tv.TvHomeActivity {extra}\n"
comum.go_script = go_script          # a "lancar" da prova da ficha usa esta (com o extra do desenho)

def meta_minima(id_, tipo):
    """a mesma informação que um cartão do catálogo leva à ficha (a ficha completa chega depois, pela API de mentira que reencaminha para o Cinemeta de verdade)"""
    d = json.loads(urllib.request.urlopen(f'https://v3-cinemeta.strem.io/meta/{tipo}/{id_}.json', timeout=30).read())['meta']
    keep = {k: d[k] for k in ('id', 'type', 'name', 'poster', 'background', 'logo', 'releaseInfo', 'runtime', 'genres', 'imdbRating') if k in d}
    keep['description'] = (d.get('description') or '').replace("'", '’')
    keep['name'] = keep['name'].replace("'", '’')
    keep['cast'] = [c.replace("'", '’') for c in (d.get('cast') or [])[:6]]
    return keep

metas = {}
for slug, id_, tipo in TITULOS:
    try: metas[slug] = meta_minima(id_, tipo)
    except Exception as e: print('sem meta', slug, e, flush=True)

prepara(apk)
resumo = []
for hero, pasta in ((0, 'atual'), (N, LETRA)):
    HERO[0] = hero
    d = f'{OUT}/{pasta}'; os.makedirs(d, exist_ok=True)
    for slug, id_, tipo in TITULOS:
        if slug not in metas: continue
        sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
        t0 = time.time()
        ok = lancar(d, metas[slug], service='disney', espera=60, depois=5.0)
        if not ok: resumo.append(f'- {pasta}/{slug}: a ficha não abriu'); continue
        shot(d, slug)
        lc = logcat('-s', 'GFPERF', 'GFFICHA')
        open(f'{d}/log-{slug}.txt', 'w').write(lc)
        g = shs('shell', 'dumpsys', 'gfxinfo', PKG)
        jk = re.search(r'Janky frames: ([^\n]*)', g); p90 = re.search(r'90th percentile: ([^\n]*)', g)
        logo = [l for l in lc.splitlines() if 'logotipo' in l]
        resumo.append(f'- {pasta}/{slug}: janky {jk.group(1) if jk else "?"}, p90 {p90.group(1) if p90 else "?"}' + (f', {logo[-1].split("GFFICHA")[-1].strip(": ")}' if logo else ''))
        # segunda página (elenco em B e C, Semelhantes)
        key('KEYCODE_DPAD_DOWN'); time.sleep(2.5)
        shot(d, slug + '-baixo')
        key('KEYCODE_DPAD_UP'); time.sleep(1.0)
    print('feito', pasta, flush=True)
resumo.append('- falhas fatais: ' + str(len(fatais())))
open(f'{OUT}/resumo.md', 'w').write('\n'.join(resumo) + '\n')
print('\n'.join(resumo))
open(f'{OUT}/ok', 'w').write('1')
