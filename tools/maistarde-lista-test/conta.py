"""A conta de mentira do Mais Tarde (usada pela prova da web e pela da TV): ~32 títulos com códigos e nomes em português do índice real (data/search-index.json),
mas com o nome da conta em "inglês" (Original EN <código>), para provar que a lista mostra o título em português. Vistos, séries a meio, séries com episódio recente,
um título fora do índice, um canal (que não aparece) e um removido (que não aparece)."""
import json, os
HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.environ.get("REPO", os.path.abspath(os.path.join(HERE, "..", "..")))
IDX = {r[0]: r for r in json.load(open(os.path.join(REPO, "data", "search-index.json")))["t"]}

def pick():
    movies = [r for r in IDX.values() if r[1] == "m" and r[3] and len(r[2]) < 40][:60:3][:20]
    series = [r for r in IDX.values() if r[1] == "s" and r[3] and len(r[2]) < 40][:30:3][:10]
    long_ = [r for r in IDX.values() if len(r[2]) > 100][:1]
    return movies, series, long_
def item(id_, name, typ, n, **st):
    t = "2026-11-%02dT10:00:00.000Z" % (28 - n % 27)
    s = {"lastWatched": t, "timeWatched": 0, "timeOffset": 0, "overallTimeWatched": 0, "timesWatched": 0, "flaggedWatched": 0, "duration": 0, "video_id": None, "watched": None, "noNotif": False}; s.update(st)
    return {"_id": id_, "name": name, "type": typ, "poster": "https://images.metahub.space/poster/small/%s/img" % id_, "posterShape": "poster", "removed": False, "temp": False, "_ctime": t, "_mtime": t, "state": s,
            "behaviorHints": {"defaultVideoId": id_ if typ == "movie" else None, "featuredVideoId": None, "hasScheduledVideos": False}}
def account():
    movies, series, long_ = pick(); lib = []; seen = set(); newep = []
    for i, r in enumerate(movies):
        lib.append(item(r[0], "Original EN %s" % r[0], "movie", i, **({"timesWatched": 1, "flaggedWatched": 1} if i in (2, 5, 9, 14) else {})))
        if i in (2, 5, 9, 14): seen.add(r[0])
    lib.append(item("tt7777771", "Filme Visto Sem Marca", "movie", 7, timesWatched=1)); seen.add("tt7777771")   # contador sem progresso a meio: visto, fica escondido
    lib.append(item("tt7777772", "Filme Revisto A Meio", "movie", 8, timesWatched=1, timeOffset=500000, duration=6000000))   # voltou a vê-lo e parou a meio: continua na lista
    for j, r in enumerate(series):
        i = 20 + j
        if j in (0, 3): lib.append(item(r[0], "Original EN %s" % r[0], "series", i, video_id=r[0] + ":2:1", timeOffset=1, duration=0, timesWatched=3)); newep.append(r[0])   # à espera do T2 E1, que saiu há dias
        elif j == 5: lib.append(item(r[0], "Original EN %s" % r[0], "series", i, video_id=r[0] + ":1:4", timeOffset=0, timesWatched=4, flaggedWatched=1)); seen.add(r[0])
        elif j == 7: lib.append(item(r[0], "Original EN %s" % r[0], "series", i, video_id=r[0] + ":1:2", timeOffset=900000, duration=3000000, timesWatched=1))   # a meio: não é "visto"
        else: lib.append(item(r[0], "Original EN %s" % r[0], "series", i))
    if long_: lib.append(item(long_[0][0], "Original EN long", "movie", 3))
    lib.append(item("tt9999999", "Filme Fora Do Indice", "movie", 4))
    lib.append(item("kitsu:1234", "Canal Escondido", "channel", 5))
    lib.append(item("tt8888888", "Removido Antes", "movie", 6)); lib[-1]["removed"] = True
    return lib, seen, newep

