import json, urllib.request, urllib.parse, time, os, pathlib
OUT = pathlib.Path("out"); OUT.mkdir(exist_ok=True)
T = "https://tmdb.elfhosted.com/"
def get(name, url, h=None):
    try:
        r = urllib.request.urlopen(urllib.request.Request(url, headers=h or {"User-Agent": "Mozilla/5.0", "Origin": "https://example.org"}), timeout=30)
        body = r.read().decode("utf-8", "replace"); head = dict(r.headers)
        (OUT / (name + ".json")).write_text(body)
        print(name, r.status, len(body), head.get("Access-Control-Allow-Origin"))
        return json.loads(body)
    except Exception as e:
        print(name, "ERRO", e); (OUT / (name + ".err")).write_text(str(e))
def root(tag): return T + urllib.parse.quote(json.dumps({"language": tag}, separators=(",", ":")))
get("manifest-pt", root("pt-PT") + "/manifest.json")
get("manifest-plain", T + "manifest.json")
terms = ["Pedro Pascal", "pascal", "penelope cruz", "Penélope Cruz", "almodovar", "Nolan", "a besta", "gladiator", "zzqxv", "amor", "joaquim de almeida", "Zendaya", "Tom Hanks"]
for q in terms:
    for ty in ("movie", "series"):
        get("s-%s-%s" % (ty, q.replace(" ", "_")), root("pt-PT") + "/catalog/%s/tmdb.search/search=%s.json" % (ty, urllib.parse.quote(q)))
        time.sleep(0.3)
for ty in ("movie", "series"):
    get("cine-%s-pascal" % ty, "https://v3-cinemeta.strem.io/catalog/%s/top/search=%s.json" % (ty, urllib.parse.quote("Pedro Pascal")))
get("meta-movie", root("pt-PT") + "/meta/movie/tmdb:558449.json")
# Wikidata (sem chave): pessoa -> filmes com código IMDb
UA = {"User-Agent": "FramePlayProbe/1.0", "Accept": "application/sparql-results+json"}
for q in ("Pedro Pascal", "pascal", "almodovar", "gladiator"):
    s = get("wd-s-" + q.replace(" ", "_"), "https://www.wikidata.org/w/api.php?action=query&format=json&origin=*&list=search&srsearch=%s&srlimit=5" % urllib.parse.quote(q + " haswbstatement:P31=Q5 haswbstatement:P345"), UA)
    if s and s.get("query", {}).get("search"):
        pid = s["query"]["search"][0]["title"]
        sp = "SELECT ?imdb ?tv ?year ?l ?links WHERE { ?f wdt:P161|wdt:P57 wd:%s; wdt:P345 ?imdb; wikibase:sitelinks ?links. OPTIONAL{?f wdt:P577 ?d BIND(YEAR(?d) AS ?year)} OPTIONAL{?f rdfs:label ?l FILTER(LANG(?l)='pt')} BIND(EXISTS{?f wdt:P31/wdt:P279* wd:Q5398426} AS ?tv) } ORDER BY DESC(?links) LIMIT 80" % pid
        t = time.time(); get("wd-f-" + q.replace(" ", "_"), "https://query.wikidata.org/sparql?format=json&query=" + urllib.parse.quote(sp), UA); print("sparql s", time.time() - t)
