#!/usr/bin/env python3
"""Gera o script que a app do Mac corre antes do site nos testes da ficha (--gf-test-inject).
Faz de api.strem.io (conta e lista de addons) e de manifestos por cima de window.fetch; NÃO simula a ficha nem os catálogos do Cinemeta:
essas respostas passam para a rede a sério (dados reais do Cinemeta: logótipo, imagem, elenco, Semelhantes). Só dados inventados para a conta
(nenhum endereço de addon real, nenhuma chave). Há também um filme inventado (ttFAKE0001, sem logótipo nem imagem) para o caso de não se achar um real sem logótipo.
Uso: python3 gerar_mock.py <saida.js> [código IMDb cujo logótipo se faz falhar (404): usado só se não se achar um título real sem logótipo]"""
import json, sys

CINE = "https://v3-cinemeta.strem.io"
USER = {"_id": "u1", "email": "tester@example.com", "fbId": None, "avatar": None,
        "gdpr_consent": {"tos": True, "privacy": True, "marketing": False, "from": "web"}, "premium_expire": None, "trakt": None,
        "lastModified": "2026-11-01T00:00:00.000Z", "dateRegistered": "2026-10-01T00:00:00.000Z", "anonymousUser": False}

def manifest(id_, name, resources, prefixes=None, catalogs=None):
    m = {"id": id_, "version": "1.0.0", "name": name, "description": name, "resources": resources, "types": ["movie", "series"], "catalogs": catalogs or [], "behaviorHints": {}}
    if prefixes: m["idPrefixes"] = prefixes
    return m

CINE_MF = manifest("com.linvo.cinemeta", "Cinemeta", ["catalog", {"name": "meta", "types": ["movie", "series"], "idPrefixes": ["tt"]}], ["tt"])
STREAM_MF = manifest("test.streams", "Torrentio", ["stream"], ["tt"])
ADDONS = [{"transportUrl": CINE + "/manifest.json", "transportName": "http", "flags": {"official": True, "protected": True}, "manifest": CINE_MF},
          {"transportUrl": "https://mock-streams.test/manifest.json", "transportName": "http", "flags": {}, "manifest": STREAM_MF}]

FAKE = {"id": "ttFAKE0001", "imdb_id": "ttFAKE0001", "type": "movie", "name": "Filme inventado sem logótipo", "description": "Sinopse inventada para provar o título em texto quando não existe logótipo.",
        "releaseInfo": "2020", "runtime": "98 min", "genres": ["Drama"], "genre": ["Drama"], "cast": ["Ator Um", "Atriz Dois"], "director": ["Realizador Um"], "imdbRating": "6.5", "year": "2020",
        "released": "2020-01-01T00:00:00.000Z", "videos": [], "country": "USA", "trailers": [], "trailerStreams": [], "behaviorHints": {"defaultVideoId": "ttFAKE0001", "hasScheduledVideos": False},
        "links": [{"name": "6.5", "category": "imdb", "url": "https://imdb.com/title/ttFAKE0001"}, {"name": "Drama", "category": "Genres", "url": "https://example.com/x"}]}

JS = r"""(function () {
  var D = __DATA__;
  try { localStorage.setItem('fp.auth2', JSON.stringify({ key: 'fake-auth-key', email: 'tester@example.com' })); } catch (e) {}
  window.__errs = [];
  window.addEventListener('error', function (e) { window.__errs.push(String(e.message)); });
  window.addEventListener('unhandledrejection', function (e) { window.__errs.push('rej: ' + String(e.reason)); });
  if (D.noLogo) {   // título real cujo logótipo falha (404): o mesmo que um título sem logótipo
    var sd = Object.getOwnPropertyDescriptor(HTMLImageElement.prototype, 'src');
    Object.defineProperty(HTMLImageElement.prototype, 'src', { configurable: true, get: sd.get, set: function (v) { if (typeof v === 'string' && v.indexOf('/logo/') > -1 && v.indexOf(D.noLogo) > -1) v = 'https://images.metahub.space/logo/medium/tt0000000000/img'; sd.set.call(this, v); } });
  }
  var real = window.fetch.bind(window);
  function J(o) { return new Response(JSON.stringify(o), { status: 200, headers: { 'content-type': 'application/json' } }); }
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
      if (u.indexOf(D.cine + '/manifest.json') === 0) return Promise.resolve(J(D.addons[0].manifest));
      if (u.indexOf(D.cine + '/meta/') === 0 && /\/ttFAKE0001\.json/.test(u)) return Promise.resolve(J({ meta: D.fake }));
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
data = {"user": USER, "addons": ADDONS, "fake": FAKE, "cine": CINE, "noLogo": sys.argv[2] if len(sys.argv) > 2 else ""}
open(out, "w", encoding="utf-8").write(JS.replace("__DATA__", json.dumps(data, ensure_ascii=False)))
print("escrito", out)
