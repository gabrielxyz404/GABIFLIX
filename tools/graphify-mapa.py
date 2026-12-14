#!/usr/bin/env python3
"""Consulta rápida do mapa do código (graphify) gerado pelo workflow graphify.yml.

Só biblioteca padrão. Uso (uma vez por sessão: baixar; depois as consultas):

  python3 tools/graphify-mapa.py baixar
  python3 tools/graphify-mapa.py def NOME
  python3 tools/graphify-mapa.py quem-chama NOME
  python3 tools/graphify-mapa.py chama NOME
  python3 tools/graphify-mapa.py importa FICHEIRO
  python3 tools/graphify-mapa.py vizinhos NOME [--prof 2]
  python3 tools/graphify-mapa.py caminho A B
  python3 tools/graphify-mapa.py resumo

NOME aceita "Classe.metodo" ou "ficheiro.js:NOME" para desambiguar.
O mapa é só AST de código (ui/js, ui/css, ui/index.html, Java do Android, Swift do Mac, tools).
Saída: poucas linhas "ficheiro:linha  descrição". O número de linhas é limitado por --max N (25), posto antes do subcomando.
"""
import argparse
import collections
import gzip
import json
import os
import re
import subprocess
import sys

REPO = os.environ.get("GRAPHIFY_FP_REPO", "gabrielxyz404/GABIFLIX")
BRANCH = "graphify-mapa"
CACHE = os.path.expanduser(os.environ.get("GRAPHIFY_FP_DIR", "~/.cache/graphify-fp"))
GRAPH = os.path.join(CACHE, "graph.json")
CALLS = {"calls", "indirect_call"}
USOS = {"calls", "indirect_call", "references", "inherits", "implements"}
IMPORTS = {"imports", "imports_from", "re_exports"}


def gh(*args, binary=False):
    # env -u GH_TOKEN: o token do ambiente não serve para este repo; o gh usa o login próprio.
    r = subprocess.run(["env", "-u", "GH_TOKEN", "gh", *args], capture_output=True)
    if r.returncode != 0:
        sys.exit("gh falhou: " + r.stderr.decode(errors="replace").strip()[:500])
    return r.stdout if binary else r.stdout.decode()


def gh_raw(caminho):
    """Lê um ficheiro do ramo graphify-mapa pela API de conteúdos (sem git fetch). None se não existir."""
    r = subprocess.run(["env", "-u", "GH_TOKEN", "gh", "api", "-H", "Accept: application/vnd.github.raw",
                        f"repos/{REPO}/contents/{caminho}?ref={BRANCH}"], capture_output=True)
    if r.returncode != 0:
        if b"404" in r.stderr or b"Not Found" in r.stderr:
            return None
        sys.exit("gh falhou: " + r.stderr.decode(errors="replace").strip()[:500])
    return r.stdout


def baixar(_a):
    os.makedirs(CACHE, exist_ok=True)
    dados = gh_raw("graph.json")
    if dados is None:
        gz = gh_raw("graph.json.gz")
        if gz is None:
            sys.exit(f"Sem mapa no ramo {BRANCH}. Corre o workflow graphify.yml.")
        dados = gzip.decompress(gz)
    with open(GRAPH, "wb") as f:
        f.write(dados)
    for nome in ("GRAPH_REPORT.md", "meta.json"):
        x = gh_raw(nome)
        if x is not None:
            with open(os.path.join(CACHE, nome), "wb") as f:
                f.write(x)
    g = carregar()
    print(f"Mapa em {CACHE} ({len(dados) // 1024} KB lidos): {len(g.nos)} nós, {len(g.arestas)} ligações.")


class Grafo:
    def __init__(self, dados):
        self.nos = {n["id"]: n for n in dados.get("nodes", [])}
        self.arestas = dados.get("links", dados.get("edges", []))
        self.saida = collections.defaultdict(list)
        self.entrada = collections.defaultdict(list)
        for e in self.arestas:
            self.saida[e["source"]].append(e)
            self.entrada[e["target"]].append(e)

    def grau(self, i):
        return len(self.saida[i]) + len(self.entrada[i])


def carregar():
    if not os.path.exists(GRAPH):
        sys.exit("Sem mapa local. Corre primeiro: python3 tools/graphify-mapa.py baixar")
    with open(GRAPH) as f:
        return Grafo(json.load(f))


def linha(x):
    m = re.search(r"\d+", str(x or ""))
    return m.group(0) if m else "?"


def loc(n):
    return f"{n.get('source_file', '?')}:{linha(n.get('source_location'))}"


def norm(s):
    s = str(s or "").strip()
    s = re.sub(r"\(\)$", "", s)
    return s.lstrip(".").lower()


def e_ficheiro(n):
    sf = n.get("source_file") or ""
    return norm(n.get("label")) == norm(os.path.basename(sf)) or str(n.get("source_location", "")) in ("", "L1") and norm(n.get("label")) == norm(sf)


def achar(g, nome, so_ficheiros=False):
    """Nós cujo rótulo é NOME (ou termina em .NOME); 'FICHEIRO:NOME' restringe ao ficheiro."""
    filtro = None
    if ":" in nome and not nome.startswith(("http", "/")):
        filtro, nome = nome.rsplit(":", 1)
    alvo = norm(nome)
    sai = []
    for n in g.nos.values():
        lab = norm(n.get("label"))
        if lab == alvo or lab.endswith("." + alvo):
            if filtro and filtro.lower() not in str(n.get("source_file", "")).lower():
                continue
            sai.append(n)
    exatos = [n for n in sai if norm(n.get("label")) == alvo]
    return exatos or sai


def achar_ficheiro(g, ficheiro):
    f = ficheiro.lstrip("./").lower()
    ids = set()
    for n in g.nos.values():
        sf = str(n.get("source_file", "")).lower()
        if sf == f or sf.endswith("/" + f):
            if norm(n.get("label")) == norm(os.path.basename(sf)):
                ids.add(n["id"])
    if not ids:  # módulos importados que só existem como alvo
        base = norm(os.path.splitext(os.path.basename(f))[0])
        ids = {n["id"] for n in g.nos.values() if norm(n.get("label")) in (base, norm(os.path.basename(f)))}
    return ids


def nome_no(g, i):
    n = g.nos.get(i, {})
    return n.get("label", i)


def imprimir(linhas, mx):
    vistos, saida = set(), []
    for x in linhas:
        if x not in vistos:
            vistos.add(x)
            saida.append(x)
    for x in saida[:mx]:
        print(x)
    if len(saida) > mx:
        print(f"... (+{len(saida) - mx}; usa --max N)")
    if not saida:
        print("(nada encontrado)")


def cmd_def(a):
    g = carregar()
    nos = achar(g, a.nome)
    imprimir([f"{loc(n)}  {n.get('label')}" for n in nos], a.max)


def cmd_quem_chama(a):
    g = carregar()
    out = []
    for n in achar(g, a.nome):
        for e in g.entrada[n["id"]]:
            if e.get("relation") in USOS:
                c = g.nos.get(e["source"], {})
                rel = "" if e["relation"] == "calls" else f" [{e['relation']}]"
                out.append(f"{e.get('source_file') or c.get('source_file', '?')}:{linha(e.get('source_location'))}  {c.get('label', e['source'])} -> {n.get('label')}{rel}")
    imprimir(out, a.max)


def cmd_chama(a):
    g = carregar()
    out = []
    for n in achar(g, a.nome):
        for e in g.saida[n["id"]]:
            if e.get("relation") in USOS:
                t = g.nos.get(e["target"], {})
                out.append(f"{e.get('source_file') or n.get('source_file', '?')}:{linha(e.get('source_location'))}  {n.get('label')} -> {t.get('label', e['target'])} ({loc(t)})")
    imprimir(out, a.max)


def cmd_importa(a):
    """Quem importa FICHEIRO, mais (para JS global e Swift, sem imports) quem usa símbolos dele a partir de outros ficheiros."""
    g = carregar()
    f = a.ficheiro.lstrip("./")
    ids = achar_ficheiro(g, f)
    simbolos = {n["id"] for n in g.nos.values()
                if str(n.get("source_file", "")).lower() in (f.lower(),) or str(n.get("source_file", "")).lower().endswith("/" + f.lower())}
    out, usos = [], {}
    for i in ids:
        for e in g.entrada[i]:
            if e.get("relation") in IMPORTS:
                s = g.nos.get(e["source"], {})
                out.append(f"{e.get('source_file') or s.get('source_file', '?')}:{linha(e.get('source_location'))}  importa {a.ficheiro}")
    for i in simbolos:
        for e in g.entrada[i]:
            if e.get("relation") in USOS:
                s = g.nos.get(e["source"], {})
                sf = e.get("source_file") or s.get("source_file", "?")
                if sf != g.nos[i].get("source_file"):
                    usos.setdefault(sf, f"{sf}:{linha(e.get('source_location'))}  usa {g.nos[i].get('label')} [{e['relation']}]")
    imprimir(out + sorted(usos.values()), a.max)


def cmd_vizinhos(a):
    g = carregar()
    ini = [n["id"] for n in achar(g, a.nome)]
    if not ini:
        return imprimir([], a.max)
    visto = {i: 0 for i in ini}
    fila = collections.deque(ini)
    out = []
    while fila:
        i = fila.popleft()
        if visto[i] >= a.prof:
            continue
        for e in g.saida[i] + g.entrada[i]:
            j = e["target"] if e["source"] == i else e["source"]
            seta = "->" if e["source"] == i else "<-"
            if j not in visto:
                visto[j] = visto[i] + 1
                fila.append(j)
                n = g.nos.get(j, {})
                out.append((visto[j], f"{'  ' * (visto[j] - 1)}{loc(n)}  {seta} {e.get('relation')} {n.get('label', j)}"))
    out.sort(key=lambda t: t[0])
    imprimir([t[1] for t in out], a.max)


def cmd_caminho(a):
    g = carregar()
    de = [n["id"] for n in achar(g, a.a)]
    para = {n["id"] for n in achar(g, a.b)}
    if not de or not para:
        return imprimir([], a.max)

    def bfs(dirigido):
        pai = {i: None for i in de}
        fila = collections.deque(de)
        while fila:
            i = fila.popleft()
            if i in para:
                return pai, i
            vizinhos = [(e["target"], e) for e in g.saida[i]]
            if not dirigido:
                vizinhos += [(e["source"], e) for e in g.entrada[i]]
            # não atravessa externos sem ficheiro (View, sys...) a não ser que sejam o destino
            vizinhos = [(j, e) for j, e in vizinhos if j in para or g.nos.get(j, {}).get("source_file") and "/stubs/" not in g.nos[j]["source_file"]]
            for j, e in vizinhos:
                if j not in pai:
                    pai[j] = (i, e)
                    fila.append(j)
        return pai, None

    for dirigido in (True, False):
        pai, fim = bfs(dirigido)
        if fim:
            break
    if not fim:
        return print("(sem caminho)")
    passos, i = [], fim
    while pai[i]:
        p, e = pai[i]
        n = g.nos.get(i, {})
        passos.append(f"{loc(n)}  {e.get('relation')} {n.get('label', i)}")
        i = p
    passos.append(f"{loc(g.nos.get(i, {}))}  {nome_no(g, i)}  (início)")
    print("(só por ligações dirigidas)" if dirigido else "(ligações em qualquer sentido)")
    imprimir(list(reversed(passos)), a.max)


def real(n):
    sf = str(n.get("source_file") or "")
    return bool(sf) and "/stubs/" not in sf


def cmd_resumo(a):
    g = carregar()
    meta = os.path.join(CACHE, "meta.json")
    if os.path.exists(meta):
        m = json.load(open(meta))
        print(f"Mapa de {m.get('data')} (commit {str(m.get('sha'))[:9]})")
    print(f"{len(g.nos)} nós, {len(g.arestas)} ligações")
    print("Nós de que quase tudo depende (mais ligados; sem ficheiros nem stubs de teste):")
    topo = sorted((n for n in g.nos.values() if real(n) and not e_ficheiro(n)), key=lambda n: -g.grau(n["id"]))
    for n in topo[:10]:
        print(f"  {loc(n)}  {n.get('label')}  ({g.grau(n['id'])})")
    com = collections.defaultdict(list)
    for n in g.nos.values():
        if n.get("community") is not None and real(n):
            com[n["community"]].append(n)
    print("Comunidades maiores (nome, pasta dominante, símbolos principais):")
    for c, ns in sorted(com.items(), key=lambda kv: -len(kv[1]))[:8]:
        pastas = collections.Counter("/".join(str(n["source_file"]).split("/")[:-1][:4]) for n in ns)
        ex = ", ".join(n.get("label", "?") for n in sorted(ns, key=lambda n: -g.grau(n["id"]))[:3])
        nome = ns[0].get("community_name", f"#{c}")
        print(f"  {nome}: {len(ns)} nós  {pastas.most_common(1)[0][0]}  [{ex}]")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--max", type=int, default=25, help="máximo de linhas (25)")
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("baixar").set_defaults(f=baixar)
    for nome, f in (("def", cmd_def), ("quem-chama", cmd_quem_chama), ("chama", cmd_chama)):
        s = sub.add_parser(nome)
        s.add_argument("nome")
        s.set_defaults(f=f)
    s = sub.add_parser("importa")
    s.add_argument("ficheiro")
    s.set_defaults(f=cmd_importa)
    s = sub.add_parser("vizinhos")
    s.add_argument("nome")
    s.add_argument("--prof", type=int, default=2)
    s.set_defaults(f=cmd_vizinhos)
    s = sub.add_parser("caminho")
    s.add_argument("a")
    s.add_argument("b")
    s.set_defaults(f=cmd_caminho)
    sub.add_parser("resumo").set_defaults(f=cmd_resumo)
    a = p.parse_args()
    # --max também depois do subcomando
    a.f(a)


if __name__ == "__main__":
    main()
