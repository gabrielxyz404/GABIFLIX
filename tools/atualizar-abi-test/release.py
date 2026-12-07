#!/usr/bin/env python3
"""Cria o JSON de uma release de mentira (o que a API do GitHub devolve, só com o que o AppUpdate lê). uso: release.py PASTA TAG NOME_DA_RELEASE NOME.apk ..."""
import json
import sys

pasta, tag, nome = sys.argv[1], sys.argv[2], sys.argv[3]
assets = [{"name": n, "browser_download_url": "http://10.0.2.2:8000/%s/%s" % (pasta, n)} for n in sys.argv[4:]]
open("%s/%s.json" % (pasta, tag), "w").write(json.dumps({"name": nome, "body": "Versão 2.6\n<!-- build 1.0.999 -->\n<!-- src %s -->" % ("0" * 40), "assets": assets}))
