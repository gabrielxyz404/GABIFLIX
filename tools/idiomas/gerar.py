#!/usr/bin/env python3
"""Gera os dicionários de interface de cada plataforma a partir do catálogo único em i18n/*.txt.

Formato do catálogo (UTF-8): cada entrada começa com "> texto em português (PT-PT)" e leva uma linha por língua:
    > Mais Tarde
    en: Watch Later
    es: Ver más tarde
    fr: À regarder plus tard
    de: Merkliste
O texto em português é a CHAVE em todas as plataformas (se faltar uma tradução, aparece o português: nunca uma chave às cegas).
{0} {1} são argumentos; "\\n" é mudança de linha; linhas que começam por "#" são comentários.
Ficheiros: comum.txt (todas as plataformas), web.txt (UI web: telemóvel e Mac), tv.txt + android.txt (apps nativas Android), mac.txt (menus e janelas nativas do Mac).

Saídas (geradas, não editar à mão):
  android/app/src/main/res/values{,-en,-es,-fr,-de}/strings.xml   (values = português: é o que cai por omissão)
  ui/js/i18n-{en,es,fr,de}.js                                       (FP.i18n.add('xx', {...}); o português é a própria chave)
  mac/Resources/{en,es,fr,de}.lproj/Localizable.strings
Uso: gerar.py [--check]   (--check falha se os ficheiros gerados não estiverem em dia ou o catálogo estiver incoerente)
"""
import glob, hashlib, json, os, re, sys, unicodedata

RAIZ = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
LANGS = ['en', 'es', 'fr', 'de']
GRUPOS = {'web': ['comum', 'web', 'web-addons'], 'android': ['comum', 'tv', 'android'], 'mac': ['comum', 'mac']}
PH = re.compile(r'\{\d+\}')


def ler(grupo):
    """-> lista ordenada de (pt, {lang: texto}, ficheiro, linha)"""
    out = []
    caminho = os.path.join(RAIZ, 'i18n', grupo + '.txt')
    if not os.path.exists(caminho):
        return out
    pt, tr, ln0 = None, {}, 0
    def fecha():
        if pt is not None:
            out.append((pt, tr, grupo, ln0))
    for n, linha in enumerate(open(caminho, encoding='utf-8'), 1):
        linha = linha.rstrip('\n')
        if not linha.strip() or linha.startswith('#'):
            continue
        if linha.startswith('> '):
            fecha(); pt, tr, ln0 = linha[2:].replace('\\n', '\n'), {}, n
        else:
            m = re.match(r'^(en|es|fr|de): (.*)$', linha)
            if not m or pt is None:
                raise SystemExit('%s:%d: linha inválida: %r' % (caminho, n, linha))
            tr[m.group(1)] = m.group(2).replace('\\n', '\n')
    fecha()
    return out


def tabela(plataforma):
    res, vistos = {}, {}
    for g in GRUPOS[plataforma]:
        for pt, tr, f, ln in ler(g):
            if pt in res:
                raise SystemExit('%s:%d: texto repetido (já está em %s:%d): %r' % (f, ln, vistos[pt][0], vistos[pt][1], pt))
            res[pt] = tr; vistos[pt] = (f, ln)
    return res


def verificar(plataforma, t):
    erros = []
    for pt, tr in t.items():
        for l in LANGS:
            if not tr.get(l, '').strip():
                erros.append('falta %s: %r' % (l, pt))
                continue
            if sorted(PH.findall(pt)) != sorted(PH.findall(tr[l])):
                erros.append('argumentos diferentes em %s: %r -> %r' % (l, pt, tr[l]))
            if tr[l] != tr[l].strip() and pt == pt.strip():
                erros.append('espaços a mais em %s: %r' % (l, tr[l]))
            if pt.endswith(' ') != tr[l].endswith(' ') or pt.startswith(' ') != tr[l].startswith(' '):
                erros.append('espaço inicial/final diferente em %s: %r' % (l, pt))
    return erros


def slug(pt):
    """nome do recurso Android: s_ + texto sem acentos (até 36), e +hash curto se o texto for comprido ou tiver símbolos"""
    a = unicodedata.normalize('NFKD', pt).encode('ascii', 'ignore').decode().lower()
    s = re.sub(r'[^a-z0-9]+', '_', a).strip('_')[:36].strip('_') or 'x'
    h = hashlib.sha1(pt.encode('utf-8')).hexdigest()[:5]
    return 's_%s_%s' % (s, h)


def xml_esc(s):
    s = s.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;').replace("'", "\\'").replace('"', '\\"').replace('\n', '\\n')
    if s[:1] in '@?': s = '\\' + s
    if s.startswith(' '): s = '\\u0020' + s[1:]
    if s.endswith(' '): s = s[:-1] + '\\u0020'
    return s


def android(t):
    saidas = {}
    for lang in [None] + LANGS:
        linhas = ['<?xml version="1.0" encoding="utf-8"?>',
                  '<!-- GERADO por tools/idiomas/gerar.py a partir de i18n/*.txt: não editar à mão -->',
                  '<resources>']
        for pt, tr in sorted(t.items(), key=lambda kv: slug(kv[0])):
            txt = pt if lang is None else tr[lang]
            linhas.append('    <string name="%s">%s</string>' % (slug(pt), xml_esc(txt)))
        linhas.append('</resources>')
        pasta = 'values' if lang is None else 'values-' + lang
        saidas['android/app/src/main/res/%s/strings.xml' % pasta] = '\n'.join(linhas) + '\n'
    return saidas


def web(t):
    saidas = {}
    for lang in LANGS:
        d = {pt: tr[lang] for pt, tr in sorted(t.items())}
        corpo = json.dumps(d, ensure_ascii=False, indent=1, sort_keys=True)
        saidas['ui/js/i18n-%s.js' % lang] = ('// GERADO por tools/idiomas/gerar.py a partir de i18n/*.txt: não editar à mão\n'
                                              "FP.i18n.add('%s', %s);\n" % (lang, corpo))
    return saidas


def swift_esc(s):
    return s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n')


def mac(t):
    saidas = {}
    for lang in LANGS:
        linhas = ['/* GERADO por tools/idiomas/gerar.py a partir de i18n/*.txt: não editar à mão */']
        for pt, tr in sorted(t.items()):
            linhas.append('"%s" = "%s";' % (swift_esc(pt), swift_esc(tr[lang])))
        saidas['mac/Resources/%s.lproj/Localizable.strings' % lang] = '\n'.join(linhas) + '\n'
    return saidas


def main():
    verificar_so = '--check' in sys.argv[1:]
    todas, saidas = [], {}
    for plat, fn in (('android', android), ('web', web), ('mac', mac)):
        t = tabela(plat)
        todas += ['%s: %s' % (plat, e) for e in verificar(plat, t)]
        # dois textos diferentes não podem dar o mesmo nome de recurso
        if plat == 'android':
            nomes = {}
            for pt in t:
                if nomes.setdefault(slug(pt), pt) != pt:
                    todas.append('android: nome repetido %s: %r e %r' % (slug(pt), pt, nomes[slug(pt)]))
        saidas.update(fn(t))
    if todas:
        print('\n'.join(todas)); return 1
    mudou = []
    for rel, texto in saidas.items():
        p = os.path.join(RAIZ, rel)
        atual = open(p, encoding='utf-8').read() if os.path.exists(p) else None
        if atual != texto:
            mudou.append(rel)
            if not verificar_so:
                os.makedirs(os.path.dirname(p), exist_ok=True)
                open(p, 'w', encoding='utf-8', newline='\n').write(texto)
    if verificar_so and mudou:
        print('desatualizados (corre tools/idiomas/gerar.py): ' + ', '.join(mudou)); return 1
    print('catálogo ok: android %d, web %d, mac %d textos; %d ficheiros %s' % (len(tabela('android')), len(tabela('web')), len(tabela('mac')), len(saidas), 'em dia' if verificar_so or not mudou else 'atualizados'))
    return 0


if __name__ == '__main__':
    sys.exit(main())
