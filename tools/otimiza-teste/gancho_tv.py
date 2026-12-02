#!/usr/bin/env python3
"""Gancho de TESTE da TV (só nos testes automáticos): a API da conta e o Cinemeta podem apontar para um servidor de mentira em http://10.0.2.2 (extra gfTestApi) e a
tela do título escreve marcadores GFPERF no logcat. Idempotente. Aplicado ao código novo (já commitado) e, no CI, a uma cópia da base para os dois APKs terem o mesmo gancho.
Uso: gancho_tv.py RAIZ_DO_REPOSITORIO"""
import sys, os
R = sys.argv[1]; P = os.path.join(R, 'android/app/src/main/java/io/github/gabrielxyz404/gabiflix/tv/')
def sub(fn, a, b):
    s = open(P + fn).read()
    if b in s: return
    assert a in s, (fn, a[:60])
    open(P + fn, 'w').write(s.replace(a, b, 1))
sub('Stremio.java', 'static final String API = "https://api.strem.io/api/";', 'static String API = "https://api.strem.io/api/";')
sub('Stremio.java', 'static final String CINEMETA = "https://v3-cinemeta.strem.io";', 'static String CINEMETA = "https://v3-cinemeta.strem.io";')
sub('Stremio.java', '    static String site() {', '''    /** só nos testes: a API da conta e o Cinemeta de mentira numa máquina de teste (emulador: http://10.0.2.2:porta/) */
    static void useTestApi(String base) {
        if (base == null || !base.startsWith("http://10.0.2.2")) return;
        if (!base.endsWith("/")) base += "/";
        API = base + "api/"; CINEMETA = base + "cinemeta";
    }

    static String site() {''')
sub('TvHomeActivity.java', '        new Thread(io.github.gabrielxyz404.gabiflix.Site::resolve).start();', '''        if (getIntent().getStringExtra("gfTestApi") != null) { Stremio.useTestApi(getIntent().getStringExtra("gfTestApi")); Stremio.fakeLibrary(getApplicationContext(), new java.util.HashMap<>()); } // só nos testes
        new Thread(io.github.gabrielxyz404.gabiflix.Site::resolve).start();''')
sub('TvDetailActivity.java', '            meta = m;\n            full = true;\n', '            meta = m;\n            full = true;\n            android.util.Log.i("GFPERF", "detalhe: meta pronta");\n')
sub('TvDetailActivity.java', '        p.show();\n        picker = p;\n        Stremio.streams(getApplicationContext(), m.optString("type"), videoId, (all, finished) -> {\n',
    '        p.show();\n        picker = p;\n        android.util.Log.i("GFPERF", "fontes: janela aberta");\n        final boolean[] first = {false};\n        Stremio.streams(getApplicationContext(), m.optString("type"), videoId, (all, finished) -> {\n            if ((!first[0] && !all.isEmpty()) || finished) { first[0] = true; android.util.Log.i("GFPERF", "fontes: lista n=" + all.size() + " fim=" + finished); }\n')
