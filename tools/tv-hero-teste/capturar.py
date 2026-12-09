#!/usr/bin/env python3
"""Capturas finais 1920x1080 da ficha da TV (emulador Android TV): títulos reais (Cinemeta público) e de mentira (sem logótipo, série, sem Semelhantes).
Uso: capturar.py APK SAIDA. Escreve SAIDA/final/*.png, SAIDA/resumo.md. Sem chaves de Real-Debrid/TorBox/addons (servidor de mentira)."""
import sys, os, json, time, re, urllib.request
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'tv-ficha-teste'))
import comum
from comum import *

apk, OUT = sys.argv[1], sys.argv[2]
D = f'{OUT}/final'; os.makedirs(D, exist_ok=True)
REAIS = [('narnia', 'tt0363771'), ('fantastic-four', 'tt10676052'), ('the-batman', 'tt1877830')]
MOCKS = [('sem-logotipo', dict(id='tt1000003', type='movie', name='Filme Sem Trailer'), True),
         ('serie', dict(id='tt1000007', type='series', name='Série Teste'), True),
         ('sem-semelhantes', dict(id='tt1000006', type='movie', name='Filme Sem Semelhantes'), True),
         ('sem-elenco-nem-semelhantes', dict(id='tt1000004', type='movie', name='Filme Sem Elenco'), False)]

def meta_real(id_):
    d = json.loads(urllib.request.urlopen(f'https://v3-cinemeta.strem.io/meta/movie/{id_}.json', timeout=30).read())['meta']
    keep = {k: d[k] for k in ('id', 'type', 'name', 'poster', 'background', 'logo', 'releaseInfo', 'runtime', 'genres', 'imdbRating') if k in d}
    keep['description'] = (d.get('description') or '').replace("'", '’'); keep['name'] = keep['name'].replace("'", '’')
    keep['cast'] = [c.replace("'", '’') for c in (d.get('cast') or [])[:6]]
    return keep

def go_script(meta, lib=None, service=None, sim=False):
    return f"am start -n {PKG}/.tv.TvHomeActivity --ez gfPerf true --es gfTestApi {MOCK} --es gfTestMeta '{json.dumps(meta, ensure_ascii=False)}' --es gfTestService disney\n"
comum.go_script = go_script

prepara(apk)
resumo = []
alvos = []
for slug, id_ in REAIS:
    try: alvos.append((slug, meta_real(id_)))
    except Exception as e: resumo.append(f'- {slug}: sem meta real ({e})')
alvos += [(s, m) for s, m, _ in MOCKS]

for slug, m in alvos:
    sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
    if not lancar(D, m, service='disney', espera=60, depois=5.0): resumo.append(f'- {slug}: a ficha não abriu'); continue
    shot(D, slug)
    lc = logcat('-s', 'GFPERF', 'GFFICHA'); open(f'{D}/log-{slug}.txt', 'w').write(lc)
    logo = [l.split('GFFICHA')[-1].strip(': ') for l in lc.splitlines() if 'logotipo' in l]
    r = dump(); T = texts(r)
    hint = [t for t in T if t in ('Elenco', 'Elenco e semelhantes', 'Semelhantes', 'Episódios')]
    key('KEYCODE_DPAD_DOWN'); time.sleep(2.5)
    shot(D, slug + '-baixo')
    r2 = dump(); T2 = texts(r2)
    f2 = focused(r2)
    key('KEYCODE_DPAD_UP'); time.sleep(1.5)
    f3 = focused(dump())
    shot(D, slug + '-voltou')
    resumo.append(f'- {slug}: logótipo={logo[-1] if logo else "?"}; dica={hint}; segunda página: "Elenco" visível={"Elenco" in T2}, foco={(f2 or {}).get("text")!r}; depois de cima, foco={(f3 or {}).get("text")!r}')
resumo.append('- falhas fatais: ' + str(len(fatais())))
open(f'{OUT}/resumo.md', 'w').write('\n'.join(resumo) + '\n')
print('\n'.join(resumo))
open(f'{OUT}/ok', 'w').write('1')
