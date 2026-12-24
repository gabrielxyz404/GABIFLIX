#!/usr/bin/env python3
"""No emulador: instala a privada e a pública lado a lado, abre a pública, junta um addon de mentira, abre a ficha e as fontes, toca um vídeo de
prova no leitor verdadeiro, usa o «voltar» do Android e abre o «Sobre». Tira fotos. Títulos e endereços inventados.

Uso: emulador.py APK_PRIVADA APK_PUBLICA_DE_BANCADA PASTA_DAS_FOTOS NOME_DA_VERSAO
O addon responde pelo próprio protocolo de depuração da WebView (só as APK de bancada o deixam ligar); o vídeo vem de http://10.0.2.2:8000/."""
import base64, io, json, os, re, subprocess, sys, threading, time, urllib.request
from urllib.parse import unquote

import websocket
from PIL import Image, ImageDraw

PRIVADA, PUBLICA, OUT, VERSAO = sys.argv[1:5]
BASE = 'io.github.gabrielxyz404.gabiflix'
PKG = BASE + '.publica'
ADDON = 'https://addon-inventado.test'
VIDEO = 'http://10.0.2.2:8000/prova.mkv'
os.makedirs(OUT, exist_ok=True)
falhas = []
linhas = []


def diz(s):
    linhas.append(s)
    print(s, flush=True)
    with open(os.path.join(OUT, 'resultados.txt'), 'w', encoding='utf-8') as f:
        f.write('\n'.join(linhas) + '\n')


def certo(nome, ok, extra=''):
    diz(('ok    ' if ok else 'FALHA ') + nome + ('' if ok else '  ' + str(extra)[:600]))
    if not ok:
        falhas.append(nome)
    return ok


def adb(*a):
    return subprocess.run(['adb'] + list(a), capture_output=True, text=True, errors='replace').stdout


def foto(nome):
    adb('shell', 'am', 'broadcast', '-a', 'android.intent.action.CLOSE_SYSTEM_DIALOGS')
    time.sleep(1)
    with open(os.path.join(OUT, nome + '.png'), 'wb') as f:
        subprocess.run(['adb', 'exec-out', 'screencap', '-p'], stdout=f)


def desenho(largura, altura):
    im = Image.new('RGB', (largura, altura), (20, 34, 64))
    d = ImageDraw.Draw(im)
    d.ellipse([largura * 0.55, altura * 0.2, largura * 0.8, altura * 0.2 + largura * 0.25], fill=(232, 140, 90))
    d.polygon([(0, altura), (largura * 0.3, altura * 0.62), (largura * 0.6, altura * 0.8), (largura, altura * 0.55), (largura, altura)], fill=(10, 18, 30))
    b = io.BytesIO()
    im.save(b, 'JPEG', quality=82)
    return b.getvalue()


# ---------- o addon de mentira ----------
MANIFESTO = {'id': 'x.inventado', 'version': '1.0.0', 'name': 'Addon inventado', 'resources': ['catalog', 'meta', 'stream'], 'types': ['movie'], 'idPrefixes': ['tt'],
             'catalogs': [{'type': 'movie', 'id': 'top', 'name': 'Do addon inventado'}]}
META = {'id': 'tt9000001', 'type': 'movie', 'name': 'A Maré de Inverno', 'releaseInfo': '2025', 'runtime': '1 min', 'genres': ['Drama'],
        'description': 'Um filme inventado para a prova.', 'poster': 'https://imagens.test/cartaz.jpg', 'background': 'https://imagens.test/fundo.jpg'}
FONTES = [{'name': 'Inventado 1080p', 'description': 'Prova.1080p.mkv', 'url': VIDEO}]


def resposta(url):
    u = unquote(url)
    if u.startswith('https://imagens.test/'):
        return 'image/jpeg', desenho(1280, 720) if 'fundo' in u else desenho(600, 900)
    p = u[len(ADDON) + 1:].split('?')[0]
    if p == 'manifest.json':
        d = MANIFESTO
    elif p.startswith('catalog/'):
        d = {'metas': [META] if 'skip=' not in p else []}
    elif p.startswith('meta/'):
        d = {'meta': META}
    elif p.startswith('stream/'):
        d = {'streams': FONTES}
    else:
        d = {}
    return 'application/json', json.dumps(d).encode()


# ---------- a WebView (protocolo de depuração) ----------
class Pagina:
    def __init__(self):
        fim = time.time() + 120
        endereco = None
        while time.time() < fim and not endereco:
            pid = adb('shell', 'pidof', PKG).split()
            if pid:
                adb('forward', 'tcp:9222', 'localabstract:webview_devtools_remote_' + pid[0])
                try:
                    for p in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json', timeout=5)):
                        if p.get('type') == 'page' and '/ui/' in p.get('url', ''):
                            endereco = p['webSocketDebuggerUrl']
                except Exception:
                    pass
            time.sleep(1)
        if not endereco:
            raise SystemExit('a página da app não apareceu')
        self.ws = websocket.create_connection(endereco, timeout=600, suppress_origin=True)
        self.trinco, self.n, self.respostas = threading.Lock(), 0, {}
        threading.Thread(target=self.ouvir, daemon=True).start()
        self.pede('Fetch.enable', {'patterns': [{'urlPattern': ADDON + '/*'}, {'urlPattern': 'https://imagens.test/*'}]})

    def manda(self, metodo, params):
        with self.trinco:
            self.n += 1
            self.ws.send(json.dumps({'id': self.n, 'method': metodo, 'params': params}))
            return self.n

    def ouvir(self):
        while True:
            try:
                m = json.loads(self.ws.recv())
            except Exception:
                return
            if m.get('method') == 'Fetch.requestPaused':
                tipo, corpo = resposta(m['params']['request']['url'])
                self.manda('Fetch.fulfillRequest', {'requestId': m['params']['requestId'], 'responseCode': 200, 'body': base64.b64encode(corpo).decode(),
                                                    'responseHeaders': [{'name': 'content-type', 'value': tipo}, {'name': 'access-control-allow-origin', 'value': '*'}]})
            elif 'id' in m:
                self.respostas[m['id']] = m

    def pede(self, metodo, params, espera=20):
        i = self.manda(metodo, params)
        fim = time.time() + espera
        while time.time() < fim:
            if i in self.respostas:
                return self.respostas.pop(i)
            time.sleep(0.05)
        return {}

    def js(self, expr):
        return self.pede('Runtime.evaluate', {'expression': expr, 'returnByValue': True}).get('result', {}).get('result', {}).get('value')

    def espera(self, expr, segundos=45):
        fim = time.time() + segundos
        while time.time() < fim:
            v = self.js(expr)
            if v:
                return v
            time.sleep(1)
        return None

    def toca(self, seletor):
        return self.espera("(function(){var n=[].filter.call(document.querySelectorAll(%s),function(x){return x.offsetParent!==null||x.getClientRects().length})[0];if(!n||n.disabled)return false;n.click();return true})()" % json.dumps(seletor))


def a_frente():
    m = re.search(r'(?:topResumedActivity|mResumedActivity)[^\n]*?\s([\w.]+)/([\w.]+)', adb('shell', 'dumpsys', 'activity', 'activities'))
    return (m.group(1), m.group(2)) if m else ('', '')


time.sleep(45)   # o emulador acabado de ligar ainda recria as apps
for apk in (PRIVADA, PUBLICA):
    r = subprocess.run(['adb', 'install', '-r', apk], capture_output=True, text=True)
    certo('instala ' + os.path.basename(apk), r.returncode == 0, r.stdout + r.stderr)
pacotes = adb('shell', 'pm', 'list', 'packages', BASE).split()
certo('a pública instala ao lado da privada', 'package:' + BASE in pacotes and 'package:' + PKG in pacotes, pacotes)
adb('shell', 'pm', 'grant', PKG, 'android.permission.POST_NOTIFICATIONS')
adb('shell', 'settings', 'put', 'secure', 'immersive_mode_confirmations', 'confirmed')
adb('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
adb('logcat', '-G', '16M')
adb('logcat', '-c')

adb('shell', 'am', 'start', '-n', PKG + '/' + BASE + '.MainActivity')
pg = Pagina()
certo('a app abre', pg.espera('!!(window.FP&&FP.setLang&&document.querySelector("#view *"))', 90))
# o emulador está em inglês: as fotos saem em português
pg.js("localStorage.setItem('fp.lang','pt');sessionStorage.setItem('fp.ab','1');location.reload()")
time.sleep(5)
certo('sem addons, o Início vazio', pg.espera("!!document.querySelector('[data-fp=pub-empty] [data-fp=pub-addon-url]')"), pg.js('location.href'))
foto('1-vazio')
pg.js("(function(){var i=document.querySelector('[data-fp=pub-addon-url]');i.value=%s;i.dispatchEvent(new Event('input',{bubbles:true}))})()" % json.dumps(ADDON + '/manifest.json'))
pg.toca('[data-fp=pub-empty-go]')
certo('o addon é lido e pede confirmação', pg.espera("document.body.innerText.indexOf('Addon inventado')>=0&&!!document.querySelector('[data-fp=addons-confirmar]')"))
foto('2-juntar')
pg.toca('[data-fp=addons-confirmar]')
certo('o addon fica guardado', pg.espera("(localStorage.getItem('fp.local.addons')||'').indexOf('addon-inventado')>=0"))
pg.js("location.hash='#/'")
certo('o Início mostra o catálogo do addon', pg.espera("document.body.innerText.indexOf('A Maré de Inverno')>=0"))
time.sleep(3)
foto('3-inicio')

pg.js("location.hash='#/detail/movie/tt9000001'")
certo('abre a ficha', pg.espera("!!document.querySelector('#fp-detail [data-fp=play]')&&document.body.innerText.indexOf('A Maré de Inverno')>=0"))
time.sleep(3)
foto('4-ficha')
pg.toca('#fp-detail [data-fp=play]')
certo('abre as fontes', pg.espera("!!document.querySelector('#fp-sheet [data-fp=source]')"))
time.sleep(2)
foto('5-fontes')
adb('shell', 'input', 'keyevent', '4')
time.sleep(2)
certo('o «voltar» do Android fecha as fontes e fica na ficha', pg.js("!document.querySelector('#fp-sheet')&&location.hash.indexOf('#/detail/movie/tt9000001')===0") and a_frente()[0] == PKG, (pg.js('location.hash'), a_frente()))

pg.toca('#fp-detail [data-fp=play]')
pg.espera("!!document.querySelector('#fp-sheet [data-fp=best]:not([disabled])')")
pg.toca('#fp-sheet [data-fp=best]')
fim = time.time() + 120
tocou = False
while time.time() < fim and not tocou:
    time.sleep(3)
    tocou = 'tempo a andar' in adb('logcat', '-d')
certo('o vídeo de prova toca no leitor', tocou, a_frente())
certo('quem está à frente é o leitor', a_frente()[1].endswith('PlayerActivity'), a_frente())
time.sleep(4)
foto('6-a-tocar')
for _ in range(4):
    if a_frente()[1].endswith('MainActivity'):
        break
    adb('shell', 'input', 'keyevent', '4')
    time.sleep(3)
certo('volta do leitor para a app', a_frente() == (PKG, BASE + '.MainActivity') or a_frente()[1].endswith('MainActivity'), a_frente())
certo('depois de tocar, a janela de fontes está fechada', pg.espera("!document.querySelector('#fp-sheet')", 15))
foto('7-de-volta')

pg.js("location.hash='#/sobre'")
certo('o «Sobre» mostra «teste» e a versão', pg.espera("(function(){var t=(document.querySelector('.fp-sobre-teste')||{}).textContent||'';return t.indexOf('teste')>=0&&t.indexOf(%s)>=0})()" % json.dumps(VERSAO)),
      pg.js("(document.querySelector('.fp-sobre-teste')||{}).textContent"))
time.sleep(1)
foto('8-sobre')
log = adb('logcat', '-d')
certo('sem quedas da app', 'FATAL EXCEPTION' not in log and 'Fatal signal' not in log)
with open(os.path.join(OUT, 'logcat.txt'), 'w', encoding='utf-8') as f:
    f.write('\n'.join(l for l in log.splitlines() if re.search(r'gabiflix|GabiFlix|FramePlay|chromium|AndroidRuntime|PERF|tempo a andar', l))[-200000:])
diz('FALHAS: ' + ', '.join(falhas) if falhas else 'TUDO CERTO')
sys.exit(1 if falhas else 0)
