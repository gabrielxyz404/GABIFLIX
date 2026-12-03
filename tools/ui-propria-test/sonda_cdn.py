"""Sonda dos tamanhos de imagem que os CDN servem (só estado HTTP, bytes e pixeis; nada é guardado). Uso: python3 sonda_cdn.py"""
import io, urllib.request
from PIL import Image
URLS = ["https://images.justwatch.com/poster/358171700/s166/img", "https://images.justwatch.com/poster/358171700/s276/img", "https://images.justwatch.com/poster/358171700/s332/img",
        "https://images.justwatch.com/poster/358171700/s592/img", "https://images.justwatch.com/backdrop/350243370/s640/img", "https://images.justwatch.com/backdrop/350243370/s1440/img",
        "https://images.metahub.space/poster/small/tt0816692/img", "https://images.metahub.space/poster/medium/tt0816692/img", "https://images.metahub.space/poster/large/tt0816692/img",
        "https://images.metahub.space/background/small/tt0816692/img", "https://images.metahub.space/background/medium/tt0816692/img", "https://images.metahub.space/background/large/tt0816692/img"]
for u in URLS:
    try:
        r = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"}), timeout=20); b = r.read()
        try: px = Image.open(io.BytesIO(b)).size
        except Exception: px = "?"
        print(r.status, len(b), "B", px, r.headers.get("content-type"), u)
    except Exception as e: print("ERRO", str(e)[:60], u)
