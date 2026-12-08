#!/usr/bin/env python3
"""«Continuar a ver» como na Netflix, na TV (emulador Android TV, controle por adb). Servidor de mentira: tools/tv-ficha-teste/mock.py (API da conta, Cinemeta e um addon
«Torrentio» que dá a mesma fonte a todos os episódios). A biblioteca é de mentira (gfTestLib) e as fontes guardadas escrevem-se nas preferências da app (emulador com root).
Uso: tv_continuar.py APK ROTULO SAIDA. Escreve SAIDA/*.png e SAIDA/resultado-ROTULO.json. Sem chaves de Real-Debrid/TorBox em lado nenhum."""
import sys, os, json, time, re, html
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..', 'tv-ficha-teste'))
from comum import *
apk, ROT, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(OUT, exist_ok=True)
RES = []
n = [0]
def check(nome, ok, extra=''):
    RES.append(dict(nome=nome, ok=bool(ok), extra=str(extra)[:240])); print(('OK    ' if ok else 'FALHA '), nome, str(extra)[:200], flush=True)
    json.dump(RES, open(f'{OUT}/resultado-{ROT}.json', 'w'), ensure_ascii=False, indent=1)

S = 'tt1000007'
E = lambda s, e: f'{S}:{s}:{e}'
M = 60000
VIDEO = MOCK + 'video/test.mp4'
def src(addon='Torrentio', url=VIDEO, idade_h=0, filme=False):   # a mesma fonte que o addon de mentira dá a todos os episódios da série
    return dict(url=url, addon=addon, name='[RD+] Addon Teste 1080p', title=('Filme.1080p.WEB-DL.x264 AAC 2.0\n💾 4 GB' if filme else 'Serie.1080p.WEB-DL.DD+ 5.1.x264\n💾 2 GB'), t=int(time.time() * 1000 - idade_h * 3600000))
def item(id_, name, type_, vid, off, dur, minutos_atras=1, watched=None):
    ts = time.strftime('%Y-%m-%dT%H:%M:%S.000Z', time.gmtime(time.time() - minutos_atras * 60))
    return dict(type=type_, name=name, poster=MOCK + 'img/poster-1.jpg', removed=False, temp=False, state=dict(lastWatched=ts, timeWatched=off, timeOffset=off, overallTimeWatched=off, timesWatched=0, flaggedWatched=0, duration=dur, video_id=vid, watched=watched, noNotif=False))

def seed(sources):
    """as fontes que a app já tocou (preferências gf-tv-src), com a app parada"""
    xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"all\">" + html.escape(json.dumps(sources, ensure_ascii=False), quote=True) + "</string>\n</map>\n"
    open('/tmp/gf-tv-src.xml', 'w', encoding='utf-8').write(xml)
    sh('shell', 'am', 'force-stop', PKG); shs('shell', f'rm -f /data/data/{PKG}/shared_prefs/gf-last-session.xml')   # o que o player deixou da prova anterior não é desta
    sh('push', '/tmp/gf-tv-src.xml', '/data/local/tmp/gf-tv-src.xml')
    uid = shs('shell', 'stat', '-c', '%u', f'/data/data/{PKG}').strip() or '0'
    shs('shell', f'mkdir -p /data/data/{PKG}/shared_prefs && cp /data/local/tmp/gf-tv-src.xml /data/data/{PKG}/shared_prefs/gf-tv-src.xml && chown {uid}:{uid} /data/data/{PKG}/shared_prefs/gf-tv-src.xml && chmod 660 /data/data/{PKG}/shared_prefs/gf-tv-src.xml; restorecon -R /data/data/{PKG}/shared_prefs 2>/dev/null')
def prefs(nome): return shs('shell', f'cat /data/data/{PKG}/shared_prefs/{nome}.xml 2>/dev/null')

def abre(lib, tentativas=3):
    """abre o Início de teste com a biblioteca de mentira; se o «Continuar a ver» não chegar ao ecrã, guarda o diagnóstico e repete"""
    extra = f"--es gfTestApi {MOCK} --es gfTestLib '{json.dumps(lib, ensure_ascii=False)}' "
    open('/tmp/go.sh', 'w', encoding='utf-8').write(f"am start -n {PKG}/.tv.TvHomeActivity {extra}\n")
    sh('push', '/tmp/go.sh', '/data/local/tmp/go.sh')
    for t in range(1, tentativas + 1):
        sh('shell', 'am', 'force-stop', PKG); time.sleep(2)
        sh('shell', 'input', 'keyevent', 'KEYCODE_DPAD_RIGHT'); sh('logcat', '-c')
        sh('shell', 'sh', '/data/local/tmp/go.sh')
        t0 = time.time(); visto = False
        while time.time() - t0 < 40:
            if any('Continuar' in (x or '') for x in texts(dump())): visto = True; break
            time.sleep(1.5)
        if visto: time.sleep(2.5); return True
        n[0] += 1
        shot(OUT, f'{ROT}-diag-{n[0]:02d}')
        open(f'{OUT}/diag-{ROT}-{n[0]:02d}.txt', 'w', encoding='utf-8').write('janela: %s\ntextos: %s\n%s\n%s' % (resumed(), [x for x in texts(dump()) if x][:30], shs('logcat', '-d', '-b', 'crash')[-2500:], shs('logcat', '-d', '-t', '150')[-6000:]))
        print('  o Início não mostrou o «Continuar a ver»; a repetir', flush=True)
        if 'ok' not in shs('shell', 'echo', 'ok', timeout=20): emulador_morto()
    return False

def foca(contem, tentativas=8):
    """desce até o foco estar num cartão cujo texto tem `contem`; devolve o texto do cartão (ou o último texto focado)"""
    f = focused(dump())
    for _ in range(tentativas):
        if f and contem in f['text']: return f['text']
        key('DPAD_DOWN'); time.sleep(1.2); f = focused(dump())
    return (f or {}).get('text', '')

def foca_com(contem, esperado, espera=14):
    """como foca(), mas dá tempo a lista de episódios chegar (o cartão ganha o nome do episódio quando ela chega)"""
    t0 = time.time(); txt = foca(contem)
    while esperado not in txt and time.time() - t0 < espera:
        time.sleep(1.5); txt = foca(contem)
    return txt

def cartoes():
    return [t for t in texts(dump()) if t]

def clica_e_segue(espera=18):
    """OK no cartão focado; devolve (janelas vistas, janela final)"""
    vistas = []
    key('DPAD_CENTER'); t0 = time.time()
    while time.time() - t0 < espera:
        r = resumed(); 
        if not vistas or vistas[-1] != r: vistas.append(r)
        if 'PlayerActivity' in r: time.sleep(3); break
        time.sleep(0.25)
    return vistas, resumed()

def puts():
    out = []
    for e in mock_log():
        if e.get('api') == 'datastorePut':
            for c in (e.get('body') or {}).get('changes', []): out.append(c)
    return out

def emulador_morto():
    print('o emulador de teste deixou de responder (não é falha da app); a tentativa seguinte, com emulador novo, repete', flush=True)
    sys.exit(75)
if 'ok' not in shs('shell', 'echo', 'ok', timeout=20): emulador_morto()
prepara(apk)
def foto(nome): n[0] += 1; shot(OUT, f'{ROT}-{n[0]:02d}-{nome}')

# ---------- 1. episódio por começar: «T1 E2 · nome · Próximo episódio», sem barra; clique toca o E2 do 0 com a mesma fonte ----------
seed({E(1, 1): src()})
abre({S: item(S, 'Série Teste', 'series', E(1, 2), 1, 0)})
txt = foca_com('Série Teste', 'Episódio 2'); foto('proximo-episodio')
check('1 cartão: «T1 E2», o nome do episódio e «Próximo episódio»', 'T1 E2' in txt and 'Episódio 2 da T1' in txt and 'Próximo episódio' in txt, (txt, [l[-120:] for l in logcat().splitlines() if 'GFCONT' in l][:4]))
vistas, fim = clica_e_segue()
check('1 clique: abre o player direto, sem passar pela ficha', 'PlayerActivity' in fim and not any('TvDetailActivity' in v for v in vistas), vistas)
check('1 clique: a fonte do E2 fica guardada (a mesma do E1)', E(1, 2) in prefs('gf-tv-src') and VIDEO.split('/')[-1] in prefs('gf-tv-src'), prefs('gf-tv-src')[:200])
check('1 clique: o episódio tocado é o E2', f'name="videoId">{E(1, 2)}<' in prefs('gf-tv-play') or E(1, 2) in prefs('gf-tv-play'), prefs('gf-tv-play')[:300])
foto('player-e2')

# ---------- 2. a meio de um episódio: minuto e fonte guardada ----------
seed({E(1, 3): src()})
abre({S: item(S, 'Série Teste', 'series', E(1, 3), 40000, 45 * M)})   # o vídeo de teste tem 2 min: retoma aos 40 s (o player só retoma acima de 30 s)
txt = foca_com('Série Teste', 'Episódio 3'); foto('a-meio')
check('2 cartão a meio: «T1 E3» e sem «Próximo episódio»', 'T1 E3' in txt and 'Próximo' not in txt, txt)
vistas, fim = clica_e_segue()
check('2 clique: abre o player no E3 sem passar pela ficha', 'PlayerActivity' in fim and not any('TvDetailActivity' in v for v in vistas) and E(1, 3) in prefs('gf-tv-play'), (vistas, prefs('gf-tv-play')[:200]))
def retomou(alvo=40000, espera=14):
    """o player pediu (ou confirmou) o minuto guardado: o registo «retomada» do PlayerActivity"""
    t0 = time.time(); lc = ''
    while time.time() - t0 < espera:
        lc = logcat()
        if re.search(r'retomada: confirmada em (\d+)', lc) or f'pede {alvo} ms' in lc or f'alvo {alvo}' in lc: break
        time.sleep(1.5)
    return [l[-110:] for l in lc.splitlines() if 'retomada' in l][:3]
r = retomou()
check('2 clique: o player retoma aos 40 s guardados (não do início)', bool(r) and (any(re.search(r'confirmada em (\d+)', l) and int(re.search(r'confirmada em (\d+)', l).group(1)) >= 32000 for l in r) or any('40000' in l for l in r)), r)

# ---------- 3. sem fonte igual: a janela de fontes desse episódio, não a ficha ----------
seed({E(1, 1): src(addon='Outro addon')})
abre({S: item(S, 'Série Teste', 'series', E(1, 2), 1, 0)})
foca('Série Teste')
vistas, fim = clica_e_segue(espera=25)
t0 = time.time(); T = []
while time.time() - t0 < 20:
    T = texts(dump())
    if any('Tocar a melhor' in (x or '') for x in T): break
    time.sleep(1)
foto('janela-de-fontes')
check('3 sem fonte igual: abre a janela de fontes do episódio (não toca)', 'PlayerActivity' not in fim and any('Tocar a melhor' in (x or '') for x in T), (fim, [x for x in T if x][:6]))
check('3 a janela é a do T1 E2', any('T1 E2' in (x or '') for x in T), [x for x in T if x][:8])

# ---------- 4. estados de outras apps: E1 a 93 %, sem passar ao seguinte ----------
seed({E(1, 1): src()})
abre({S: item(S, 'Série Teste', 'series', E(1, 1), int(45 * M * .93), 45 * M)})
txt = foca_com('Série Teste', 'Episódio 2'); foto('e1-preso')
check('4 E1 a 93 % (outra app): o cartão já mostra o E2 por começar', 'T1 E2' in txt and 'Próximo episódio' in txt, txt)
time.sleep(4)
p = [c for c in puts() if c.get('_id') == S]
check('4 a conta é posta em dia (E2, E1 visto)', any(c['state'].get('video_id') == E(1, 2) and c['state'].get('watched') for c in p), [c['state'].get('video_id') for c in p])

# ---------- 5. último episódio acabado: a série sai ----------
abre({S: item(S, 'Série Teste', 'series', E(2, 6), int(45 * M * .95), 45 * M), 'tt1000002': item('tt1000002', 'Meia-Noite em Lisboa', 'movie', 'tt1000002', 30 * M, 121 * M, minutos_atras=5)})
time.sleep(5); T = cartoes(); foto('ultimo-episodio')
check('5 último episódio acabado: a série sai do Continuar a ver (o filme fica)', not any('Série Teste' in t for t in T) and any('Meia-Noite' in t for t in T), T[:12])
time.sleep(3)
check('5 a série acabada sai também do Mais Tarde (removed na conta)', any(c.get('_id') == S and c.get('removed') is True for c in puts()), [(c.get('_id'), c.get('removed')) for c in puts()])

# ---------- 6. filmes ----------
abre({'tt1000001': item('tt1000001', 'Runner', 'movie', 'tt1000001', 114 * M, 120 * M), 'tt1000002': item('tt1000002', 'Meia-Noite em Lisboa', 'movie', 'tt1000002', 40 * M, 121 * M, minutos_atras=5),
      'tt1000003': item('tt1000003', 'Filme Sem Trailer', 'movie', 'tt1000003', 83 * M, 90 * M, minutos_atras=6)})
time.sleep(4)
txt = foca('Meia-Noite'); foto('filmes'); T = cartoes()
check('6 filme a meio: «faltam 81 min» no cartão', 'faltam 81 min' in txt, txt)
check('6 filme preso a 95 % e filme com 7 min por ver: não aparecem', not any('Runner' in t for t in T) and not any('Sem Trailer' in t for t in T), T[:12])
time.sleep(3)
p = {c['_id']: c['state'] for c in puts()}
check('6 os filmes presos ficam vistos na conta, sem tempo', all(p.get(i, {}).get('flaggedWatched') == 1 and p.get(i, {}).get('timeOffset') == 0 for i in ('tt1000001', 'tt1000003')), {k: (v.get('flaggedWatched'), v.get('timeOffset')) for k, v in p.items()})
check('6 os filmes presos saem também do Mais Tarde (removed na conta)', all(c.get('removed') is True for c in puts() if c.get('_id') in ('tt1000001', 'tt1000003')) and any(c.get('_id') == 'tt1000001' for c in puts()), [(c.get('_id'), c.get('removed')) for c in puts()])

# ---------- 7 a 9. «Continuar» na ficha: a mesma fonte, no minuto onde parou, sem a janela de fontes ----------
FILME = 'tt1000001'
def ficha(fonte):
    seed({FILME: fonte})
    ok = lancar(OUT, dict(id=FILME, type='movie', name='Runner'), lib={FILME: item(FILME, 'Runner', 'movie', FILME, 40000, 90 * M)}, depois=1.5)
    f = focused(dump()); return ok, (f or {}).get('text', '')
def janela_de_fontes():
    return any('Tocar a melhor' in (x or '') for x in texts(dump()))

ok, txt = ficha(src(filme=True)); foto('ficha-continuar')
check('7 ficha: o botão principal é «Continuar» e há «Outra fonte»', ok and txt.startswith('Continuar') and any('Outra fonte' in (x or '') for x in texts(dump())), txt)
key('DPAD_CENTER'); t0 = time.time(); vistas = []
while time.time() - t0 < 18:
    r = resumed()
    if not vistas or vistas[-1] != r: vistas.append(r)
    if 'PlayerActivity' in r: break
    time.sleep(0.3)
r = retomou()
check('7 «Continuar»: toca já na fonte guardada, aos 40 s, sem a janela de fontes', 'PlayerActivity' in vistas[-1] and bool(r) and any('40000' in l or re.search(r'confirmada em (3[2-9]|[4-9]\d)\d{3}', l) for l in r) and VIDEO.split('/')[-1] in prefs('gf-tv-play'), (vistas, r))

ok, txt = ficha(src(filme=True, idade_h=3, url=MOCK + 'video/EXPIRADO.mp4'))
key('DPAD_CENTER'); t0 = time.time(); vistas = []
while time.time() - t0 < 25:
    r = resumed()
    if not vistas or vistas[-1] != r: vistas.append(r)
    if 'PlayerActivity' in r: break
    time.sleep(0.3)
pl = prefs('gf-tv-play')
check('8 link expirado: re-resolve a mesma fonte (link novo) e toca, sem janela', 'PlayerActivity' in vistas[-1] and 'EXPIRADO' not in pl and VIDEO.split('/')[-1] in pl, (vistas, pl[-200:]))

ok, txt = ficha(src(filme=True, idade_h=3, addon='Outro addon', url=MOCK + 'video/EXPIRADO.mp4'))
key('DPAD_CENTER'); t0 = time.time(); j = False
while time.time() - t0 < 25 and not j: time.sleep(1); j = janela_de_fontes()
foto('sem-fonte-igual')
check('9 sem fonte igual: abre a janela de fontes (não toca)', j and 'PlayerActivity' not in resumed(), resumed())

check('sem falhas fatais (crash/ANR)', not fatais(), fatais()[:1])
bad = [r for r in RES if not r['ok']]
print(f"{len(RES) - len(bad)}/{len(RES)} OK"); sys.exit(1 if bad else 0)
