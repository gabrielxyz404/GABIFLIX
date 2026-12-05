#!/usr/bin/env python3
"""Dá à versão BASE (a main de antes da ficha nova) os mesmos ganchos de teste que a nova tem em TvHomeActivity: a biblioteca de mentira (gfTestLib) e o serviço de onde se veio
(gfTestService, que a base ignora). Só para as capturas "antes"; não muda o comportamento da app. Uso: gancho_base.py RAIZ_DO_REPOSITORIO_BASE"""
import sys, os
P = os.path.join(sys.argv[1], 'android/app/src/main/java/io/github/gabrielxyz404/gabiflix/tv/TvHomeActivity.java')
s = open(P).read()
a = 'Stremio.fakeLibrary(getApplicationContext(), new java.util.HashMap<>()); } // só nos testes'
assert a in s, 'linha do gfTestApi não encontrada'
s = s.replace(a, 'Stremio.fakeLibrary(getApplicationContext(), testLibrary(getIntent().getStringExtra("gfTestLib"))); } // só nos testes', 1)
b = '    /** o título em destaque de um serviço */'
assert b in s
s = s.replace(b, '''    private static java.util.Map<String, org.json.JSONObject> testLibrary(String json) {
        java.util.Map<String, org.json.JSONObject> m = new java.util.concurrent.ConcurrentHashMap<>();
        if (json == null) return m;
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            java.util.Iterator<String> k = o.keys();
            while (k.hasNext()) { String id = k.next(); org.json.JSONObject it = o.getJSONObject(id); it.put("_id", id); m.put(id, it); }
        } catch (Exception ignored) {}
        return m;
    }

''' + b, 1)
open(P, 'w').write(s)
print('base com gfTestLib')
