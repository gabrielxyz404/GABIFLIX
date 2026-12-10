"""Funções comuns da bancada real (só biblioteca padrão). Nada aqui usa chaves, contas ou addons do utilizador:
só archive.org (ficheiros públicos), o addon público de legendas do Stremio e o Cinemeta (metadados públicos)."""
import json, os, re, struct, sys, time, urllib.parse, urllib.request, urllib.error

SUBS_BASE = "https://opensubtitles-v3.strem.io"
CINEMETA = "https://v3-cinemeta.strem.io"
UA = {"User-Agent": "FramePlayBancada/1.0"}
CH = 65536
PT_LANGS = {"pob", "pt-br", "ptb", "ptbr", "por", "pt", "pt-pt"}


def log(*a):
    print(*a, flush=True)


def get(url, headers=None, tries=3, timeout=60):
    """-> (status, headers, corpo); 0 se falhou sempre"""
    h = dict(UA)
    h.update(headers or {})
    last = None
    for i in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=timeout) as r:
                return r.status, dict(r.headers), r.read()
        except urllib.error.HTTPError as e:
            if e.code in (400, 403, 404, 416):
                return e.code, dict(e.headers), b""
            last = e
        except Exception as e:
            last = e
        time.sleep(1.5 * (i + 1))
    return 0, {}, str(last).encode()


def get_json(url, tries=3, timeout=60):
    st, _, body = get(url, tries=tries, timeout=timeout)
    if st != 200:
        return None
    try:
        return json.loads(body.decode("utf-8", "replace"))
    except Exception:
        return None


def moviehash_remote(url):
    """moviehash do OpenSubtitles por dois pedidos Range (primeiros e últimos 64 KiB): (hash, tamanho) ou None"""
    st, hd, a = get(url, {"Range": "bytes=0-%d" % (CH - 1)})
    if st not in (200, 206) or len(a) < CH:
        return None
    cr = hd.get("Content-Range") or hd.get("content-range") or ""
    m = re.search(r"/(\d+)$", cr)
    if not m:
        return None
    size = int(m.group(1))
    st, hd, b = get(url, {"Range": "bytes=%d-%d" % (size - CH, size - 1)})
    if st not in (200, 206) or len(b) != CH:
        return None
    h = size
    for blk in (a, b):
        for (v,) in struct.iter_unpack("<Q", blk):
            h = (h + v) & 0xFFFFFFFFFFFFFFFF
    return "%016x" % h, size


def enc_name(n):
    """Uri.encode do Android: deixa passar só _-.!~*'() e alfanuméricos"""
    return urllib.parse.quote(n, safe="_-.!~*'()")


def addon_query(imdb, extras=""):
    path = "/subtitles/movie/%s" % urllib.parse.quote(imdb, safe=":")
    if extras:
        path += "/" + extras
    st, _, body = get(SUBS_BASE + path + ".json", tries=3, timeout=60)
    if st != 200:
        return None, body
    try:
        return json.loads(body.decode("utf-8", "replace")), body
    except Exception:
        return None, body


def extras_for(hsh, size, fname):
    sb = []
    if hsh:
        sb.append("videoHash=%s&videoSize=%d" % (hsh, size))
    if fname:
        sb.append("filename=" + enc_name(fname))
    return "&".join(sb)


def is_pt(lang):
    return (lang or "").lower() in PT_LANGS
