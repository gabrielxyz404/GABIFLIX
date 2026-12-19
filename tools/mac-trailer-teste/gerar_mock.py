#!/usr/bin/env python3
"""Gera o script de dados simulados que a app do Mac corre antes do site nos testes do trailer (--gf-test-inject).
Faz de api.strem.io, Cinemeta e dos addons de fontes por cima de window.fetch; só dados inventados (nenhum endereço de addon real, nenhuma chave).
Três filmes de teste, cada um com o seu trailer:
  tt0816692  Interstellar de teste -> trailer "abc123XYZ"   (o player simulado toca)
  tt0000103  Filme de teste B      -> trailer "ERR153abcd"  (o player simulado dá o erro 153: não pode ser embebido)
  tt0000104  Filme de teste C      -> trailer do YouTube verdadeiro (id em argv[2], por omissão o filme livre Big Buck Bunny)
Uso: python3 gerar_mock.py <saida.js> [id-youtube-real]"""
import json, sys

REAL = sys.argv[2] if len(sys.argv) > 2 else "aqz-KE-bpKQ"
CINE = "https://v3-cinemeta.strem.io"
USER = {"_id": "u1", "email": "tester@example.com", "fbId": None, "avatar": None,
        "gdpr_consent": {"tos": True, "privacy": True, "marketing": False, "from": "web"}, "premium_expire": None, "trakt": None,
        "lastModified": "2026-11-01T00:00:00.000Z", "dateRegistered": "2026-10-01T00:00:00.000Z", "anonymousUser": False}

def manifest(id_, name, resources, prefixes=None):
    m = {"id": id_, "version": "1.0.0", "name": name, "description": name, "resources": resources, "types": ["movie", "series"], "catalogs": [], "behaviorHints": {}}
    if prefixes: m["idPrefixes"] = prefixes
    return m

CINE_MF = manifest("com.linvo.cinemeta", "Cinemeta", ["catalog", {"name": "meta", "types": ["movie", "series"], "idPrefixes": ["tt"]}], ["tt"])
STREAM_MF = manifest("test.streams", "Torrentio", ["stream"], ["tt"])
ADDONS = [{"transportUrl": CINE + "/manifest.json", "transportName": "http", "flags": {"official": True, "protected": True}, "manifest": CINE_MF},
          {"transportUrl": "https://mock-streams.test/manifest.json", "transportName": "http", "flags": {}, "manifest": STREAM_MF}]

def meta(id_, name, yt):
    return {"id": id_, "imdb_id": id_, "type": "movie", "name": name, "poster": f"https://images.metahub.space/poster/medium/{id_}/img",
            "background": f"https://images.metahub.space/background/medium/{id_}/img", "description": "Sinopse inventada para o teste do trailer dentro da app.",
            "releaseInfo": "2014", "runtime": "169 min", "genres": ["Adventure", "Drama"], "genre": ["Adventure", "Drama"], "cast": ["Ator Um", "Atriz Dois"], "director": ["Realizador Um"],
            "imdbRating": "8.7", "year": "2014", "released": "2014-11-05T00:00:00.000Z", "videos": [], "country": "USA", "trailers": [],
            "trailerStreams": [{"title": "Trailer", "ytId": yt}],
            "behaviorHints": {"defaultVideoId": id_, "hasScheduledVideos": False},
            "links": [{"name": "8.7", "category": "imdb", "url": "https://imdb.com/title/" + id_}] + [{"name": g, "category": "Genres", "url": "https://example.com/x"} for g in ("Adventure", "Drama")]}

METAS = {"tt0816692": meta("tt0816692", "Interstellar de teste", "abc123XYZ"),
         "tt0000103": meta("tt0000103", "Filme de teste B", "ERR153abcd"),
         "tt0000104": meta("tt0000104", "Filme de teste C", REAL)}

JS = r"""(function () {
  var D = __DATA__;
  try { localStorage.setItem('fp.auth2', JSON.stringify({ key: 'fake-auth-key', email: 'tester@example.com' })); } catch (e) {}
  var real = window.fetch.bind(window);
  function J(o) { return new Response(JSON.stringify(o), { status: 200, headers: { 'content-type': 'application/json' } }); }
  window.__gfMockHits = [];
  window.fetch = function (input, init) {
    var u = typeof input === 'string' ? input : (input && input.url) || '';
    try {
      if (u.indexOf('https://frameplay-contas.frameplay-casa.workers.dev/api/') === 0) {
        var name = u.split('/api/')[1].split('?')[0], res = { success: true };
        if (name === 'login') res = { authKey: 'fake-auth-key', user: D.user };
        else if (name === 'getUser') res = D.user;
        else if (name === 'addonCollectionGet') res = { addons: D.addons, lastModified: '2026-11-01T00:00:00.000Z' };
        else if (name === 'datastoreGet' || name === 'datastoreMeta') res = [];
        return Promise.resolve(J({ result: res }));
      }
      if (u.indexOf(D.cine + '/') === 0) {
        var p = u.slice(D.cine.length).split('?')[0], m;
        if (p === '/manifest.json') return Promise.resolve(J(D.addons[0].manifest));
        if ((m = /^\/meta\/(\w+)\/([^\/]+)\.json$/.exec(p))) { window.__gfMockHits.push(p); var id = decodeURIComponent(m[2]); return Promise.resolve(J({ meta: D.metas[id] || D.metas.tt0816692 })); }
        return Promise.resolve(J({ metas: [] }));
      }
      if (/^https:\/\/mock-streams\.test\//.test(u)) {
        if (/manifest\.json/.test(u)) return Promise.resolve(J(D.addons[1].manifest));
        return Promise.resolve(J({ streams: [] }));
      }
    } catch (e) {}
    return real(input, init);
  };
})();
"""

out = sys.argv[1]
data = {"user": USER, "addons": ADDONS, "metas": METAS, "cine": CINE}
open(out, "w", encoding="utf-8").write(JS.replace("__DATA__", json.dumps(data, ensure_ascii=False)))
print("escrito", out, len(METAS), "filmes")
