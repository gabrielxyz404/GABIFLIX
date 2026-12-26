#!/usr/bin/env python3
"""Nomes em todas as línguas para a pesquisa: data/pesquisa-nomes.json.

Quem escreve «homem aranha», «spider man» ou «uomo ragno» tem de ver os mesmos resultados. O índice (search-index.json) só tem português e inglês;
aqui juntam-se, da Wikidata (CC0, sem chave), os nomes de cada título em português, inglês, espanhol, francês, alemão e italiano, e os das sagas e
personagens a que pertence.

Formato: {"v":1,"em":"AAAA-MM-DD","n":{"tt…":"nome|nome"},"g":[[["spider man","homem aranha",…],["peter parker",…],["tt…",…]],…]}
  n: só os nomes que o índice ainda não tem, já normalizados (minúsculas, sem acentos nem pontuação)
  g: sagas e personagens: [nomes, alcunhas, códigos]. 1.º nome = o inglês, que é o que se pede aos serviços de fora; depois o nome nas outras línguas.
     As alcunhas («007», «Peter Parker») só servem para reconhecer o que se escreveu, nunca para procurar títulos. Os códigos são os títulos da saga (vazio nas personagens)

Uso: python3 tools/build-nomes-pesquisa.py [--forcar]   (sem --forcar só refaz uma vez por dia; se a Wikidata falhar fica o ficheiro anterior)"""
import collections, datetime, json, os, re, sys, time, unicodedata, urllib.parse, urllib.request

SAI = "data/pesquisa-nomes.json"
LINGUAS = ("en", "pt", "pt-br", "es", "fr", "de", "it")
AGENTE = "FramePlay-catalogos/1.0 (https://github.com/gabrielxyz404/GABIFLIX)"
ARTIGOS = {"a", "o", "as", "os", "um", "uma", "the", "an", "el", "la", "le", "les", "los", "las", "l", "der", "die", "das", "il", "lo", "gli", "i"}


def norm(s):
    """a mesma regra de FP.data.norm e LocalSearch.normalize"""
    s = unicodedata.normalize("NFD", s or "")
    s = "".join(c for c in s if unicodedata.category(c) != "Mn").lower()
    return " ".join("".join(c if c.isalnum() else " " for c in s).split())


def chave(n):
    """sem artigo inicial nem espaços: «spiderman» = «spider man», «o homem aranha» = «homem aranha»"""
    return sem_artigo(n).replace(" ", "")


def sem_artigo(n):
    t = n.split(" ")
    return " ".join(t[1:] if len(t) > 1 and t[0] in ARTIGOS else t)


def limpo(s):
    """tira o que a Wikidata acrescenta para distinguir: «Spider-Man (personagem)»"""
    return re.sub(r"\s*\([^)]*\)\s*$", "", s or "").strip()


def sparql(q, tentativas=4):
    corpo = urllib.parse.urlencode({"query": q, "format": "json"}).encode()
    for i in range(tentativas):
        try:
            r = urllib.request.Request("https://query.wikidata.org/sparql", corpo, {"User-Agent": AGENTE, "Accept": "application/sparql-results+json"})
            with urllib.request.urlopen(r, timeout=70) as f:
                return [{k: v["value"] if "xml:lang" not in v else (v["value"], v["xml:lang"]) for k, v in b.items()} for b in json.load(f)["results"]["bindings"]]
        except Exception as e:
            print("  repete:", str(e)[:80], flush=True)
            time.sleep(5 * (i + 1) * (3 if "429" in str(e) else 1))
    return None


def lotes(l, n):
    l = list(l)
    return [l[i:i + n] for i in range(0, len(l), n)]


def pedir(modelo, itens, tamanho, nome):
    out, falhas, ls = [], 0, lotes(itens, tamanho)
    for l in ls:
        r = sparql(modelo.replace("@@", " ".join(l)))
        if r is None:
            falhas += 1
            if falhas > max(2, len(ls) * .05): raise SystemExit(f"{nome}: a Wikidata não responde; fica o ficheiro anterior")
        else: out += r
        time.sleep(.6)
    print(f"{nome}: {len(itens)} pedidos, {len(out)} linhas, {falhas} lotes falhados", flush=True)
    return out


FL = ",".join(f'"{x}"' for x in LINGUAS + ("mul",))   # «mul»: o nome comum a todas as línguas (muitos títulos já só têm esse em inglês)
Q_NOMES = f'SELECT ?i ?l WHERE {{ VALUES ?i {{ @@ }} ?f wdt:P345 ?i ; rdfs:label ?l . FILTER(LANG(?l) IN ({FL})) }}'
Q_SAGAS = 'SELECT ?i ?s ?p WHERE { VALUES ?i { @@ } ?f wdt:P345 ?i . { ?f wdt:P179 ?s . BIND("s" AS ?p) } UNION { ?f wdt:P8345 ?s . BIND("s" AS ?p) } UNION { ?f wdt:P674 ?s . BIND("c" AS ?p) } }'
Q_TERMOS = f'SELECT ?s ?l ?t WHERE {{ VALUES ?s {{ @@ }} {{ ?s rdfs:label ?l . BIND("l" AS ?t) }} UNION {{ ?s skos:altLabel ?l . BIND("a" AS ?t) }} FILTER(LANG(?l) IN ({FL})) }}'
# «filme série de X», «franquia X»: a saga chama-se X
SAGA = re.compile(r"^(?:serie de (?:filmes|peliculas)(?: de| do| da)?|filmes? d[eoa]|franquia|franquicia(?: de)?|franchise|saga(?: de| di| d)?|serie(?: di film| de films| cinematografica)?(?: di| de)?|trilogia(?: de| di| do| da)?)\s+"
                  r"|\s+(?:film series|movie series|series|filmreihe|serie de filmes|franchise|franquia|saga|film|films|filmes|media franchise|trilogy|trilogia|filmserie|serie cinematografica|serie de peliculas|in film|fictional character)$")

LISTA = re.compile(r"^(?:list of|\d+ (?:pm|greatest)|bbc s)\b|\b(?:telenovela|greatest films|filmography|animated features?)\b")


def sem_saga(n):
    for _ in range(2):
        m = SAGA.sub("", n).strip()
        if m == n or not m: break
        n = m
    return n


def montar(idx, nomes, sagas, termos):
    """junta tudo; separada dos pedidos para o teste"""
    meus = {r[0]: [norm(x) for x in (r[2], *r[5:7]) if x] for r in idx}
    extra = {}
    for tt, ls in nomes.items():
        ja = set(meus.get(tt, [])); novos = []
        for l in ls:
            n = norm(limpo(l))
            if len(n) > 1 and n not in ja and len(n) < 90: ja.add(n); novos.append(n)
        if novos: extra[tt] = "|".join(novos)
    todos = {tt: " | ".join([""] + meus[tt] + extra.get(tt, "").split("|") + [""]) for tt in meus}
    grupos = []
    for s, d in sagas.items():
        t = termos.get(s)
        if not t: continue
        saga = d["tipo"] == "s"
        rot = [norm(limpo(x)) for x in t["l"].values()]
        outros = [norm(limpo(x)) for x in t["a"]]
        if saga: rot, outros = [sem_saga(x) for x in rot], [sem_saga(x) for x in outros]
        en = norm(limpo(t["l"].get("en", "")))
        if saga: en = sem_saga(en)
        if not en: continue
        if LISTA.search(en): continue
        ts, alc, vis = [], [], set()
        pal = set(en.split())
        for k, x in enumerate([en] + rot + outros):
            c, uma, rotulo = chave(x), " " not in x, k <= len(rot)
            if not x or c in vis or len(c) < 2 or len(x) > 45: continue
            if k:
                if len(c) < (3 if rotulo else 5) and not re.fullmatch(r"\d{3}", c): continue
                # uma palavra só: fora se é um bocado do próprio nome («dragons» em «how to train your dragon», «doctor»), e nas alcunhas só as sagas cujos títulos a trazem
                if uma and any(x.startswith(w) or w.startswith(x) for w in pal if len(w) > 2) and " " in en: continue
                if uma and not rotulo and x != "007" and len(x) < 9 and not (saga and sum(f" {x} " in todos.get(tt, "") for tt in d["ids"]) >= 2): continue
                # e só conta se há mesmo um título com os dois nomes («Demolidor» = «Daredevil»); «bella» não leva à princesa Peach
                if " " not in sem_artigo(x) and x != "007" and len(chave(x)) < (8 if rotulo else 9) and not any(f" {x} " in n and f" {en} " in n for n in todos.values()): continue
            vis.add(c); (ts if rotulo else alc).append(x)
        if saga and "007" in " ".join(alc + ts).split() and "007" not in vis: alc.insert(0, "007")
        com = [tt for tt, n in todos.items() if any(f" {x} " in n for x in ts)]
        # uma personagem que não dá nome a nada não serve; uma saga precisa de dois títulos no catálogo
        if len(com) < 2 and not (saga and len(d["ids"]) >= 2): continue
        grupos.append({"s": s, "t": ts, "a": alc, "ids": sorted(d["ids"]) if saga else [], "n": len(com)})
    # o mesmo nome em dois grupos: fica no que tem mais títulos; grupos com o mesmo nome inglês juntam-se
    grupos.sort(key=lambda g: (-g["n"], g["s"]))
    por, out = {}, []
    for onde in ("t", "a"):   # os nomes primeiro: uma alcunha nunca tira o nome a outro grupo
        for g in grupos:
            if onde == "t":
                dono = por.get(chave(g["t"][0]))
                if dono is None: dono = {"t": [], "a": [], "ids": set()}; out.append(dono)
                g["d"] = dono; dono["ids"].update(g["ids"])
            for x in g[onde]:
                c = chave(x)
                if c not in por: por[c] = g["d"]; g["d"][onde].append(x)
    gs = [[g["t"], g["a"][:8], sorted(g["ids"])] for g in out if g["t"] and (len(g["t"]) + len(g["a"]) > 1 or g["ids"])]
    return extra, gs


def main():
    hoje = datetime.date.today().isoformat()
    try: antes = json.load(open(SAI, encoding="utf-8"))
    except Exception: antes = {}
    if antes.get("em") == hoje and "--forcar" not in sys.argv: print("já feito hoje"); return
    idx = json.load(open("data/search-index.json", encoding="utf-8"))["t"]
    ids = ['"%s"' % r[0] for r in idx]
    nomes, vistos = collections.defaultdict(list), set()
    for b in pedir(Q_NOMES, ids, 250, "nomes"):
        if (b["i"], b["l"][0]) not in vistos: vistos.add((b["i"], b["l"][0])); nomes[b["i"]].append(b["l"][0])
    for l in nomes.values(): l.sort()
    sagas = {}
    for b in pedir(Q_SAGAS, ids, 250, "sagas"):
        s = b["s"].rsplit("/", 1)[1]
        d = sagas.setdefault(s, {"tipo": "c", "ids": set()})
        if b["p"] == "s":
            if d["tipo"] != "s": d["tipo"], d["ids"] = "s", set()
            d["ids"].add(b["i"])
        elif d["tipo"] == "c": d["ids"].add(b["i"])
    sagas = {s: d for s, d in sagas.items() if re.match(r"Q\d+$", s) and (d["tipo"] == "s" or len(d["ids"]) >= 2)}
    termos = {}
    for b in pedir(Q_TERMOS, ["wd:" + s for s in sorted(sagas)], 200, "termos"):
        t = termos.setdefault(b["s"].rsplit("/", 1)[1], {"l": {}, "a": []})
        if b["t"] == "l": t["l"][b["l"][1]] = b["l"][0]
        else: t["a"].append(b["l"][0])
    for t in termos.values():
        if "mul" in t["l"]: t["l"].setdefault("en", t["l"]["mul"])
        t["l"] = {k: t["l"][k] for k in LINGUAS if k in t["l"]}; t["a"] = sorted(set(t["a"]))
    n, g = montar(idx, nomes, sagas, termos)
    if len(n) < len(antes.get("n", {})) * .8: raise SystemExit(f"só {len(n)} títulos com nomes (antes {len(antes['n'])}): fica o ficheiro anterior")
    with open(SAI, "w", encoding="utf-8") as f: json.dump({"v": 1, "em": hoje, "n": n, "g": g}, f, ensure_ascii=False, separators=(",", ":"))
    print(f"{SAI}: {len(n)} títulos com mais nomes, {len(g)} sagas e personagens, {os.path.getsize(SAI) // 1024} KB")


if __name__ == "__main__": main()
