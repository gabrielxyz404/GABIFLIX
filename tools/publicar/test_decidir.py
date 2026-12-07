#!/usr/bin/env python3
"""Prova do decidir.py com um repositório de mentira (sem rede): cada cenário faz commits e confere que releases publicam."""
import os
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import decidir  # noqa: E402

TV = decidir.PKG + "tv/TvDetailActivity.java"
TVT = "android/app/src/test/java/io/github/gabrielxyz404/gabiflix/tv/RetryTest.java"
PLAYER = decidir.PKG + "PlayerActivity.java"
MAIN = decidir.PKG + "MainActivity.java"


class Repo:
    def __init__(self):
        self.d = tempfile.mkdtemp()
        self.git("init", "-q", "-b", "main")
        self.git("config", "user.email", "t@t")
        self.git("config", "user.name", "t")
        self.n = 0

    def git(self, *a):
        return subprocess.run(["git", "-C", self.d] + list(a), check=True, capture_output=True, text=True).stdout.strip()

    def commit(self, *files):
        for f in files:
            p = os.path.join(self.d, f)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            self.n += 1
            open(p, "w").write("v%d\n" % self.n)
        self.git("add", "-A")
        self.git("commit", "-qm", "c%d" % self.n)
        return self.git("rev-parse", "HEAD")


def body(sha):
    return "Versão 2.6\n<!-- build 1.0.121 -->\n<!-- src %s -->\nTexto" % sha


class T(unittest.TestCase):
    def decide(self, r, head, tvsrc, andsrc, manual=False):
        res, _ = decidir.decide(r.d, head, {"tv": body(tvsrc) if tvsrc else None, "android": body(andsrc) if andsrc else None}, manual)
        return res["tv"], res["android"]

    def test_classificacao(self):
        c = decidir.classify
        self.assertEqual(c(TV), "tv")
        self.assertEqual(c(decidir.PKG + "tv/Updater.java"), "tv")
        self.assertEqual(c(MAIN), "android")
        self.assertEqual(c(decidir.PKG + "BridgeOrigins.java"), "android")
        self.assertEqual(c(PLAYER), "both")
        self.assertEqual(c(decidir.PKG + "AppUpdate.java"), "both")
        self.assertEqual(c("android/app/build.gradle"), "both")
        self.assertEqual(c("android/app/src/main/AndroidManifest.xml"), "both")
        self.assertEqual(c("android/app/src/main/res/values/styles.xml"), "both")
        self.assertEqual(c("VERSAO"), "both")
        self.assertEqual(c("tools/versao/versao.py"), "both")
        self.assertEqual(c(TVT), "none")
        self.assertEqual(c("android/app/src/test/java/io/github/gabrielxyz404/gabiflix/DisplayRateTest.java"), "none")
        self.assertEqual(c("android/README.md"), "none")
        self.assertEqual(c(".github/workflows/android.yml"), "none")
        self.assertEqual(c(".github/workflows/polir-tv-teste.yml"), "none")
        self.assertEqual(c("tools/tv-fluidez-teste/medir.py"), "none")
        self.assertEqual(c("ui/js/app.js"), "none")
        self.assertEqual(c("mac/Sources/main.swift"), "none")
        self.assertEqual(c("tools/publicar/decidir.py"), "none")
        # parecido com tv/ mas não é o pacote
        self.assertEqual(c(decidir.PKG + "tvx/Y.java"), "both")
        self.assertEqual(c(decidir.PKG + "TvLike.java"), "both")

    def test_so_tv(self):
        r = Repo(); base = r.commit(PLAYER, TV, MAIN)
        head = r.commit(TV)
        self.assertEqual(self.decide(r, head, base, base), (True, False))

    def test_so_telemovel(self):
        r = Repo(); base = r.commit(PLAYER, TV, MAIN)
        head = r.commit(MAIN)
        self.assertEqual(self.decide(r, head, base, base), (False, True))

    def test_partilhado(self):
        r = Repo(); base = r.commit(PLAYER, TV, MAIN)
        head = r.commit(PLAYER)
        self.assertEqual(self.decide(r, head, base, base), (True, True))

    def test_so_testes_ou_workflow_ou_docs(self):
        r = Repo(); base = r.commit(PLAYER)
        head = r.commit(TVT, ".github/workflows/android.yml", "android/README.md", "tools/publicar/x.py")
        self.assertEqual(self.decide(r, head, base, base), (False, False))

    def test_tv_mais_telemovel_no_mesmo_push(self):
        r = Repo(); base = r.commit(PLAYER, TV, MAIN)
        head = r.commit(TV, MAIN)
        self.assertEqual(self.decide(r, head, base, base), (True, True))

    def test_push_cancelado_nao_perde_a_mudanca_da_tv(self):
        # A (só TV) começou a publicar e foi cancelada pelo B (só telemóvel): a release da TV ainda está em base
        r = Repo(); base = r.commit(PLAYER, TV, MAIN)
        r.commit(TV)                      # A
        head = r.commit(MAIN)             # B
        self.assertEqual(self.decide(r, head, base, base), (True, True))   # a TV apanha o A; o telemóvel o B

    def test_so_a_release_da_tv_ja_esta_a_dia(self):
        r = Repo(); base = r.commit(PLAYER, TV, MAIN)
        a = r.commit(TV)
        head = r.commit(MAIN)
        # a TV já foi publicada no A; o telemóvel ficou em base
        self.assertEqual(self.decide(r, head, a, base), (False, True))

    def test_release_ja_e_deste_commit(self):
        r = Repo(); head = r.commit(PLAYER)
        self.assertEqual(self.decide(r, head, head, head), (False, False))

    def test_sem_marcador_publica(self):
        r = Repo(); head = r.commit(PLAYER)
        self.assertEqual(self.decide(r, head, None, None), (True, True))
        res, _ = decidir.decide(r.d, head, {"tv": "Versão 2.6\n<!-- build 1.0.121 -->", "android": None})
        self.assertEqual(res, {"tv": True, "android": True})

    def test_commit_desconhecido_publica(self):
        r = Repo(); head = r.commit(PLAYER)
        self.assertEqual(self.decide(r, head, "a" * 40, "b" * 40), (True, True))

    def test_manual_publica_as_duas(self):
        r = Repo(); head = r.commit(PLAYER)
        self.assertEqual(self.decide(r, head, head, head, manual=True), (True, True))

    def test_so_a_release_sem_marcador(self):
        r = Repo(); base = r.commit(PLAYER, TV, MAIN)
        head = r.commit(TV)
        self.assertEqual(self.decide(r, head, base, None), (True, True))

    def test_ensaio_com_ficheiros_simulados(self):
        r = Repo(); head = r.commit(PLAYER)
        def d(files):
            res, _ = decidir.decide(r.d, head, {}, False, files)
            return res["tv"], res["android"]
        self.assertEqual(d([TV]), (True, False))
        self.assertEqual(d([MAIN]), (False, True))
        self.assertEqual(d([PLAYER, TV]), (True, True))
        self.assertEqual(d([TVT, ".github/workflows/android.yml"]), (False, False))
        self.assertEqual(d([]), (False, False))

    def test_marcador(self):
        self.assertEqual(decidir.source_of(body("a" * 40)), "a" * 40)
        self.assertIsNone(decidir.source_of("<!-- src curto -->"))
        self.assertIsNone(decidir.source_of(None))

    def test_marcador_nao_confunde_apps_antigas(self):
        # as apps instaladas leem o PRIMEIRO "1.0.N" do texto: o marcador src (só hexadecimal) não pode trazer nenhum antes do build
        import re
        b = body("0123456789abcdef0123456789abcdef01234567")
        self.assertEqual(re.search(r"1\.0\.(\d+)", "FramePlay para Android " + b).group(1), "121")


if __name__ == "__main__":
    unittest.main(verbosity=1)
