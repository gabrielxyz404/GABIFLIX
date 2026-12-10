#!/usr/bin/env python3
"""Um filme da bancada real, no CI. Uso: filme.py CATALOGO.json ID CACHE_DIR SAIDA_DIR CLASSES_DIR
cache/<id>/: audio.flac (áudio 16 kHz mono sem perdas), meta.tsv, addon*.json, subs/, subs.tsv, vad.u8, vad20.bin (VAD a 20 ms + energia, para re-testar o motor offline).
SAIDA_DIR/<id>.json (resultado, só números e tempos) e SAIDA_DIR/<id>.tempos.json (início/fim de cada fala; nunca texto). Nada de texto de legendas nos logs."""
import hashlib, json, os, re, shutil, subprocess, sys, time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from comum import *


def run(cmd, **kw):
    return subprocess.run(cmd, **kw)


def baixar_audio(f, cache):
    out = os.path.join(cache, "audio.flac")
    if os.path.exists(out) and os.path.getsize(out) > 1_000_000:
        log("  áudio em cache: %d MB" % (os.path.getsize(out) >> 20))
        return out
    tmp = out + ".parcial.flac"
    for t in range(3):
        t0 = time.time()
        r = run(["ffmpeg", "-v", "error", "-y", "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "8", "-i", f["url"], "-vn", "-ac", "1", "-ar", "16000", "-c:a", "flac", tmp],
                capture_output=True, text=True, timeout=3000)
        if r.returncode == 0 and os.path.exists(tmp) and os.path.getsize(tmp) > 1_000_000:
            os.replace(tmp, out)
            log("  áudio descarregado em %d s (ficheiro de %d MB; flac %d MB)" % (time.time() - t0, f["size"] >> 20, os.path.getsize(out) >> 20))
            return out
        log("  ffmpeg falhou (tentativa %d): %s" % (t + 1, (r.stderr or "")[-200:].replace("\n", " ")))
    return None


def duracao_ms(f, flac):
    """a duração que o player veria: a do contentor do ficheiro original; senão a do flac"""
    for src in (f["url"], flac):
        try:
            r = run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "default=nw=1:nk=1", src], capture_output=True, text=True, timeout=120)
            v = float(r.stdout.strip())
            if v > 60:
                return int(round(v * 1000))
        except Exception:
            pass
    return 0


def main():
    cat, fid, cache_root, outdir = sys.argv[1:5]
    f = [x for x in json.load(open(cat))["filmes"] if x["id"] == fid][0]
    cache = os.path.join(cache_root, fid)
    os.makedirs(os.path.join(cache, "subs"), exist_ok=True)
    os.makedirs(outdir, exist_ok=True)
    log("== %s (%s) %s" % (fid, f["titulo"], f["ficheiro"]))
    flac = baixar_audio(f, cache)
    if not flac:
        json.dump({"id": fid, "erro": "download do áudio falhou"}, open(os.path.join(outdir, fid + ".json"), "w"))
        return
    meta = os.path.join(cache, "meta.tsv")
    if not os.path.exists(meta):
        d = duracao_ms(f, flac)
        with open(meta, "w", encoding="utf-8") as m:
            m.write("id\t%s\nimdb\t%s\nfname\t%s\ndur_ms\t%d\nsize\t%d\nfps_milli\t%d\nhash\t%s\n" % (fid, f["imdb"], f["ficheiro"], d, f["size"], f["fpsMilli"], f["hash"]))
    # addon: como a app (com hash/tamanho/nome; se não der PT, sem extras)
    ap, apl = os.path.join(cache, "addon.json"), os.path.join(cache, "addon_plain.json")
    if not os.path.exists(ap):
        ex = extras_for(f["hash"], f["size"], f["ficheiro"])
        js, body = addon_query(f["imdb"], ex) if ex else (None, b"")
        if js is not None:
            open(ap, "wb").write(body)
        js2, body2 = addon_query(f["imdb"], "")
        if js2 is not None:
            open(apl, "wb").write(body2)
    items, seen = [], set()
    for p in (ap, apl):
        if os.path.exists(p):
            for s in (json.load(open(p, encoding="utf-8")).get("subtitles") or []):
                if s.get("url") and s["url"] not in seen:
                    seen.add(s["url"]); items.append(s)
    # pool FIXO por filme (pool-fixo.json: sha1 do url, so os 12 primeiros hex; nunca os urls): as comparacoes entre corridas tem de usar as mesmas legendas
    hid = lambda s: hashlib.sha1(s["url"].encode()).hexdigest()[:12]
    try:
        fixo = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "pool-fixo.json"), encoding="utf-8")).get(fid)
    except Exception:
        fixo = None
    if fixo is not None:
        antes = len(items)
        # a lista fixa vale para as PT (o que variou entre corridas); as de outro idioma (referencias SO para o consenso, como no produto corrigido) escolhem-se pela regra do produto entre as do addon
        items = [s for s in items if hid(s) in set(fixo) or not is_pt(s.get("lang"))]
        log("  pool fixo: %d de %d itens do addon; %d do pool fixo em falta" % (len(items), antes, len(set(fixo)) - len(items)))
    pt = [s for s in items if is_pt(s.get("lang"))][:40]
    hmark = lambda s: str(s.get("m", "")).lower() in ("h", "hash", "moviehash")
    eng = [s for s in items if (s.get("lang") or "").lower() in ("eng", "en")]
    refs = [s for s in eng if hmark(s)][:3] + [s for s in items if hmark(s) and not is_pt(s.get("lang")) and s not in eng][:3]
    extra_eng = [s for s in eng if s not in refs][: max(0, 5 - len([s for s in refs if s in eng]))]   # ate 5 EN descarregadas: o motor escolhe 3 pela regra do produto (SubtitleSync.parse: refs + consRefs)
    sel = [("pt", s) for s in pt] + [("eng", s) for s in refs + extra_eng]
    tsv = os.path.join(cache, "subs.tsv")
    rows = []
    for i, (k, s) in enumerate(sel):
        fn = "subs/%d.bin" % i
        p = os.path.join(cache, fn)
        if not (os.path.exists(p) and os.path.getsize(p) > 100):
            st, _, body = get(s["url"], tries=3, timeout=60)
            if st != 200 or len(body) < 100:
                continue
            open(p, "wb").write(body)
        rel = " ".join(str(s.get(x, "")) for x in ("subtitleFileName", "movieReleaseName", "releaseGroup", "releaseFormat")).replace("\t", " ").replace("\n", " ").strip()
        rows.append("%d\t%s\t%s\t%s\t%d\t%s\t%s\t%s" % (i, k, (s.get("lang") or ""), str(s.get("m", "")), int(s.get("fpsMilli") or 0), s["url"], fn, rel))
    rows_base = rows
    if os.environ.get("FONTES"):
        # prova das fontes extra: acrescenta as legendas PT de fontes sem chave (idx >= 1000) e escreve a variante (PT-PT/PT-BR) de todas
        import fontes
        meta = {}
        for ln in rows:
            c = ln.split("\t")
            if c[1] == "pt":
                try:
                    b = open(os.path.join(cache, c[6]), "rb").read()
                    v, npt, nbr = fontes.variante_texto(b)
                    meta[c[0]] = {"fonte": "addon", "variante_etiqueta": "pt" if c[2] in ("por", "pt-pt") else "br", "variante_texto": v, "n_pt": npt, "n_br": nbr, "bytes": len(b)}
                except Exception:
                    pass
        rows_base = list(rows)
        xr, xm, xres = fontes.baixar_extras(f, cache, ja_urls=seen)
        rows += xr
        meta.update(xm)
        fo = os.environ.get("FONTES_OUT", "fontes-out")
        os.makedirs(fo, exist_ok=True)
        json.dump({"id": fid, "subs": meta, "fontes": xres}, open(os.path.join(fo, fid + ".fontes.json"), "w"))
        log("  fontes extra: " + json.dumps(xres)[:600])
    open(tsv, "w", encoding="utf-8").write("\n".join(rows) + "\n")
    log("POOL %s %s" % (fid, ",".join(hid(sv) for i, (k, sv) in enumerate(sel) if any(r.startswith("%d\t" % i) for r in rows))))
    log("  legendas: %d PT, %d eng/ref baixadas de %d itens" % (sum(1 for r in rows if "\tpt\t" in r), sum(1 for r in rows if "\teng\t" in r), len(items)))
    # PCM temporário
    pcm = os.path.join(cache, "pcm.raw")
    r = run(["ffmpeg", "-v", "error", "-y", "-i", flac, "-f", "s16le", "-ac", "1", "-ar", "16000", pcm], capture_output=True, text=True)
    if r.returncode != 0:
        log("  ffmpeg (flac -> pcm) falhou"); return
    env = dict(os.environ, SILERO_WEIGHTS="android/app/src/main/assets/silero_v5_16k.bin")
    t0 = time.time()

    def corre_motor(res, tmp):
        r = run(["java", "-Xmx3g", "-Dfile.encoding=UTF-8", "-cp", os.environ.get("BANCADA_CLS", "/tmp/bancada-cls"), "io.github.gabrielxyz404.gabiflix.Bancada", cache, res, tmp],
                env=env, capture_output=True, text=True, timeout=5400)
        for ln in (r.stdout or "").splitlines():
            if ln.startswith(("ORACULO", "BANCADA", "DIAG")):
                log("  " + ln[:1800])
        if r.returncode != 0:
            log("  JAVA FALHOU: " + (r.stderr or "")[-1500:])
            json.dump({"id": fid, "erro": "java: " + (r.stderr or "")[-300:]}, open(res, "w"))

    res = os.path.join(outdir, fid + ".json")
    tmp = os.path.join(outdir, fid + ".tempos.json")
    try:
        if os.environ.get("FONTES_V51"):
            # motor v5.1 duas vezes sobre o mesmo audio: so com o addon (v3) e com v3 + as fontes aprovadas (FONTES_APROVADAS = nomes, ou vazio = todas)
            apr = set(x for x in os.environ.get("FONTES_APROVADAS", "").split(",") if x)
            extras_ok = [r for r in rows if r not in rows_base and (not apr or r.split("\t")[5].split("/")[2] in apr or r.split("\t")[5].split("/")[2].split("_")[0] in apr)]
            open(tsv, "w", encoding="utf-8").write("\n".join(rows_base) + "\n")
            corre_motor(res, tmp)
            open(tsv, "w", encoding="utf-8").write("\n".join(rows_base + extras_ok) + "\n")
            mais = os.path.join(outdir, fid + ".mais.json")
            corre_motor(mais, os.path.join(outdir, fid + ".mais.tempos.json"))
            log("  v51: %d legendas extra no segundo passo" % len(extras_ok))
        else:
            corre_motor(res, tmp)
    finally:
        try: os.remove(pcm)
        except OSError: pass
    log("  %s feito em %d s" % (fid, time.time() - t0))


if __name__ == "__main__":
    main()
