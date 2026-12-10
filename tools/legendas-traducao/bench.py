#!/usr/bin/env python3
"""Medição de tradução EN->PT no dispositivo (CI): tempo por 100 falas, tamanho do modelo, memória, sanidade da saída.
Só usa a legenda de domínio público do repositório (Alice no País das Maravilhas) e modelos abertos, sem chaves. Escreve JSON + SRT traduzido em --out.
Cada motor corre isolado: se um falhar, o resto continua e a falha fica registada (nunca esconde o erro).
Uso: bench.py --srt fixtures/alice-pd.en.srt --out pasta [--engines argos,mozilla-info,bergamot-pip]"""
import argparse, json, os, re, resource, subprocess, sys, time, platform, traceback, shutil, glob

def parse_srt(t):
    out = []
    for blk in re.split(r"\n\s*\n", t.replace("\r\n", "\n").strip()):
        ls = blk.split("\n")
        i = next((k for k, l in enumerate(ls) if "-->" in l), None)
        if i is None: continue
        a, b = [x.strip() for x in ls[i].split("-->")]
        out.append((a, b, " ".join(l.strip() for l in ls[i + 1:] if l.strip())))
    return out

def rss_mb():
    r = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
    return round(r / (1024 * 1024) if sys.platform == "darwin" else r / 1024, 1)

def rss_children_mb():
    r = resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss
    return round(r / (1024 * 1024) if sys.platform == "darwin" else r / 1024, 1)

def dir_mb(p):
    tot = 0
    for r, _, fs in os.walk(p):
        for f in fs:
            try: tot += os.path.getsize(os.path.join(r, f))
            except OSError: pass
    return round(tot / 1e6, 2)

def sane(src, dst):
    n = len(src)
    return {"n_ok": len(dst) == n, "vazias": sum(1 for d in dst if not d.strip()),
            "iguais_ao_original": sum(1 for s, d in zip(src, dst) if s.strip().lower() == d.strip().lower()),
            "razao_tamanho_media": round(sum(len(d) for d in dst) / max(1, sum(len(s) for s in src)), 2)}

def timed(fn, src, batch):
    t0 = time.perf_counter(); out = []
    for i in range(0, len(src), batch): out += fn(src[i:i + batch])
    return out, time.perf_counter() - t0

def write_srt(cues, dst, path):
    with open(path, "w", encoding="utf-8") as f:
        for i, ((a, b, _), d) in enumerate(zip(cues, dst), 1): f.write(f"{i}\n{a} --> {b}\n{d}\n\n")

def engine_argos(src, work):
    import argostranslate.package as P, argostranslate.translate as T
    home = os.path.join(work, "argos"); os.environ["XDG_DATA_HOME"] = home
    t0 = time.perf_counter(); P.update_package_index()
    cand = [p for p in P.get_available_packages() if p.from_code == "en" and p.to_code == "pt"]
    info = {"pacotes_en_pt": [str(p) for p in cand]}
    if not cand: raise RuntimeError("Argos sem pacote en->pt: " + json.dumps(info))
    path = cand[0].download(); P.install_from_path(path)
    info["download_instalacao_s"] = round(time.perf_counter() - t0, 1)
    info["pacote_mb"] = round(os.path.getsize(path) / 1e6, 1)
    info["modelo_instalado_mb"] = dir_mb(home)
    tr = lambda xs: [T.translate(x, "en", "pt") for x in xs]
    tr(src[:5])   # aquecimento
    return tr, info

def engine_mozilla_info(src, work):
    """Não traduz: lista os modelos en->pt do Firefox Translations no Remote Settings (tamanhos reais e estado)."""
    import urllib.request
    u = "https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records"
    recs = json.load(urllib.request.urlopen(u, timeout=60))["data"]
    out = []
    for r in recs:
        if r.get("fromLang") == "en" and r.get("toLang") == "pt":
            a = r.get("attachment") or {}
            out.append({k: r.get(k) for k in ("name", "fileType", "version", "variant", "filter_expression")} | {"size": a.get("size"), "location": a.get("location")})
    return None, {"registos_en_pt": out, "total_registos": len(recs)}

def engine_bergamot_pip(src, work):
    """Tenta o pacote PyPI 'bergamot' (as ligações Python do bergamot-translator). Regista o que encontra para ajustar à segunda volta."""
    info = {}
    r = subprocess.run([sys.executable, "-m", "bergamot", "--help"], capture_output=True, text=True, timeout=120)
    info["help"] = (r.stdout + r.stderr)[:1500]
    ls = subprocess.run([sys.executable, "-m", "bergamot", "ls"], capture_output=True, text=True, timeout=300)
    info["ls_en_pt"] = [l for l in (ls.stdout + ls.stderr).splitlines() if re.search(r"\ben-?pt\b|en.*pt", l)][:20]
    info["ls_bruto"] = (ls.stdout + ls.stderr)[:1200]
    info["ls_total_linhas"] = len((ls.stdout + ls.stderr).splitlines())
    mods = [l.split()[0] for l in info["ls_en_pt"] if l.split()]
    if not mods: raise RuntimeError("bergamot sem modelo en-pt na lista: " + json.dumps(info)[:1800])
    model = mods[0]; info["modelo"] = model
    def tr(xs):
        p = subprocess.run([sys.executable, "-m", "bergamot", "translate", "--model", model], input="\n".join(xs) + "\n", capture_output=True, text=True, timeout=600)
        out = [l for l in p.stdout.split("\n")][:len(xs)]
        if len(out) < len(xs): raise RuntimeError("saída curta: " + (p.stderr or "")[:300])
        return out
    tr(src[:3])
    return tr, info

ENGINES = {"argos": engine_argos, "mozilla-info": engine_mozilla_info, "bergamot-pip": engine_bergamot_pip}

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--srt", required=True); ap.add_argument("--out", required=True)
    ap.add_argument("--engines", default="argos,mozilla-info,bergamot-pip"); ap.add_argument("--n", type=int, default=100)
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    work = os.path.join(a.out, "_trabalho")
    cues = parse_srt(open(a.srt, encoding="utf-8").read())[:a.n]
    src = [c[2] for c in cues]
    words = sum(len(s.split()) for s in src)
    res = {"maquina": {"arch": platform.machine(), "so": platform.platform(), "cpus": os.cpu_count()}, "falas": len(src), "palavras": words, "motores": {}}
    for name in a.engines.split(","):
        r = {"rss_antes_mb": rss_mb()}
        try:
            fn, info = ENGINES[name](src, work); r.update(info)
            if fn:
                for b in (1, 25):
                    dst, s = timed(fn, src, b)
                    r[f"por_100_falas_s_lote{b}"] = round(s * 100 / len(src), 2)
                    r[f"palavras_por_s_lote{b}"] = round(words / s, 1)
                    if b == 25: r["sanidade"] = sane(src, dst); r["amostra"] = [{"en": s_, "pt": d_} for s_, d_ in list(zip(src, dst))[:6]]; write_srt(cues, dst, os.path.join(a.out, f"traduzida-{name}.srt"))
                r["rss_pico_mb"] = rss_mb(); r["rss_pico_processos_filhos_mb"] = rss_children_mb()
                r["cabe_em_150mb"] = max(r["rss_pico_mb"] - r["rss_antes_mb"], r["rss_pico_processos_filhos_mb"]) <= 150
            r["ok"] = True
        except Exception as e:
            r["ok"] = False; r["erro"] = f"{type(e).__name__}: {e}"[:1500]; r["traceback"] = traceback.format_exc()[-1500:]
        res["motores"][name] = r
        print(json.dumps({name: r}, ensure_ascii=False)[:2500])
    shutil.rmtree(work, ignore_errors=True)
    json.dump(res, open(os.path.join(a.out, "medidas.json"), "w"), ensure_ascii=False, indent=1)

if __name__ == "__main__": main()
