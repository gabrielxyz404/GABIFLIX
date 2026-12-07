#!/usr/bin/env python3
"""Que releases publicar (a "tv", a "android", as duas ou nenhuma), pelos ficheiros que mudaram desde o que cada release já publicou.

Cada release guarda no corpo o commit de onde saiu: <!-- src <sha> -->. Compara-se esse commit com o HEAD (e não com o push anterior), por isso um
push cancelado ou vários pushes seguidos não deixam uma release sem a mudança que lhe cabe. Release sem marcador (a primeira vez), commit
desconhecido ou execução à mão: publica essa release.

Classificação de cada ficheiro mudado (conservadora: na dúvida, as duas):
  - só da TV:        o pacote tv/ do código (android/app/src/main/java/io/github/gabrielxyz404/gabiflix/tv/)
  - só do telemóvel: MainActivity.java e BridgeOrigins.java (a casca do site)
  - nenhuma:         testes, ficheiros .md, e tudo o que fica fora de android/, VERSAO e tools/versao/ (não entra no APK)
  - as duas:         tudo o mais (leitor, libs, recursos, manifesto, build.gradle, VERSAO, tools/versao ...)

Uso: decidir.py --head SHA [--corpo-tv FICHEIRO] [--corpo-android FICHEIRO] [--manual] [--ficheiros "a b"] [--repo DIR]
Escreve "tv=0|1" e "android=0|1" (uma por linha) e, em stderr, a razão de cada uma.
"""
import argparse
import re
import subprocess
import sys

PKG = "android/app/src/main/java/io/github/gabrielxyz404/gabiflix/"
TV_ONLY = (PKG + "tv/",)
PHONE_ONLY = (PKG + "MainActivity.java", PKG + "BridgeOrigins.java")
NONE_PREFIX = ("android/app/src/test/", "android/app/src/androidTest/")
# o que dispara o workflow mas não muda o APK: o próprio workflow e as ferramentas de publicação
NONE_EXACT = (".github/workflows/android.yml",)
NONE_PREFIX_ANY = ("tools/publicar/",)


# só isto entra no APK (ou muda a versão mostrada): o resto do repositório (site, Mac, outros workflows, ferramentas de prova) nunca publica
APK_INPUTS = ("android/", "VERSAO", "tools/versao/")


def classify(path):
    """'tv', 'android', 'both' ou 'none'"""
    if not (path.startswith(APK_INPUTS)):
        return "none"
    if path in NONE_EXACT or path.startswith(NONE_PREFIX_ANY) or path.startswith(NONE_PREFIX) or path.endswith(".md"):
        return "none"
    if path.startswith(TV_ONLY):
        return "tv"
    if path in PHONE_ONLY:
        return "android"
    return "both"


def needs(files):
    """(tv, android) a partir dos ficheiros mudados"""
    tv = android = False
    for f in files:
        c = classify(f)
        if c in ("tv", "both"):
            tv = True
        if c in ("android", "both"):
            android = True
    return tv, android


SRC = re.compile(r"<!--\s*src\s+([0-9a-f]{40})\s*-->")


def source_of(body):
    m = SRC.search(body or "")
    return m.group(1) if m else None


def changed(repo, src, head):
    """ficheiros mudados entre src e head, ou None se src não é conhecido deste clone"""
    ok = subprocess.run(["git", "-C", repo, "cat-file", "-e", src + "^{commit}"], capture_output=True)
    if ok.returncode != 0:
        return None
    out = subprocess.run(["git", "-C", repo, "diff", "--name-only", src, head], capture_output=True, text=True)
    if out.returncode != 0:
        return None
    return [l for l in out.stdout.splitlines() if l]


def decide(repo, head, bodies, manual=False, files_override=None):
    """bodies = {'tv': corpo ou None, 'android': corpo ou None}; devolve ({'tv': bool, 'android': bool}, {razões})
    files_override (só nos ensaios): faz de conta que as duas releases estão num commit anterior e que mudaram só estes ficheiros"""
    res, why = {}, {}
    for tag in ("tv", "android"):
        if files_override is not None:
            tv, android = needs(files_override)
            res[tag] = tv if tag == "tv" else android
            why[tag] = "ENSAIO, ficheiros simulados (%s): %s" % (" ".join(files_override) or "nenhum", "precisa" if res[tag] else "nada que lhe sirva")
            continue
        if manual:
            res[tag], why[tag] = True, "execução à mão"
            continue
        src = source_of(bodies.get(tag))
        if not src:
            res[tag], why[tag] = True, "a release não tem o marcador src (primeira vez)"
            continue
        if src == head:
            res[tag], why[tag] = False, "a release já é deste commit"
            continue
        files = changed(repo, src, head)
        if files is None:
            res[tag], why[tag] = True, "o commit da release (%s) não está neste clone" % src[:8]
            continue
        tv, android = needs(files)
        res[tag] = tv if tag == "tv" else android
        why[tag] = "%d ficheiro(s) mudados desde %s: %s" % (len(files), src[:8], "precisa" if res[tag] else "nada que lhe sirva")
    return res, why


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--head", required=True)
    ap.add_argument("--corpo-tv")
    ap.add_argument("--corpo-android")
    ap.add_argument("--manual", action="store_true")
    ap.add_argument("--ficheiros", help="só nos ensaios: ficheiros mudados simulados, separados por espaço (em vez de olhar para o git)")
    ap.add_argument("--repo", default=".")
    a = ap.parse_args()

    def read(p):
        try:
            return open(p, encoding="utf-8").read() if p else None
        except OSError:
            return None

    override = a.ficheiros.split() if a.ficheiros is not None else None
    res, why = decide(a.repo, a.head, {"tv": read(a.corpo_tv), "android": read(a.corpo_android)}, a.manual, override)
    for tag in ("tv", "android"):
        print("%s=%d" % (tag, 1 if res[tag] else 0))
        print("release %s: %s (%s)" % (tag, "PUBLICA" if res[tag] else "fica como está", why[tag]), file=sys.stderr)


if __name__ == "__main__":
    main()
