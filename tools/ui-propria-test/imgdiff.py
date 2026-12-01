"""compara duas capturas: percentagem de píxeis diferentes (limiar por canal) e imagem lado a lado (antes | depois | diferença)"""
import sys
import numpy as np
from PIL import Image

def compare(a_path, b_path, out_path=None, thr=24):
    a = Image.open(a_path).convert("RGB"); b = Image.open(b_path).convert("RGB")
    w, h = min(a.width, b.width), min(a.height, b.height)
    A = np.asarray(a.crop((0, 0, w, h)), dtype=np.int16); B = np.asarray(b.crop((0, 0, w, h)), dtype=np.int16)
    d = np.abs(A - B).max(axis=2)
    mask = d > thr
    pct = 100.0 * mask.sum() / mask.size
    if out_path:
        diff = np.zeros((h, w, 3), dtype=np.uint8); diff[..., 0] = np.clip(d * 4, 0, 255); diff[..., 1] = (~mask) * 20
        canvas = Image.new("RGB", (w * 3 + 20, h), (40, 40, 40))
        canvas.paste(a.crop((0, 0, w, h)), (0, 0)); canvas.paste(b.crop((0, 0, w, h)), (w + 10, 0)); canvas.paste(Image.fromarray(diff), (2 * w + 20, 0))
        canvas.save(out_path)
    return pct, (a.size != b.size)

if __name__ == "__main__":
    p, sz = compare(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
    print(f"{p:.2f}% diferente" + (" (tamanhos diferentes)" if sz else ""))
