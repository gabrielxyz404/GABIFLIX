#!/usr/bin/env python3
"""Mede os logótipos dos serviços (privado/servicos/web/*) para o peso visual da página de serviço.
Para cada um: proporção do ficheiro, proporção da tinta (caixa à volta do que não é transparente), margens transparentes e densidade (fração da caixa da tinta que é tinta, pelo alfa).
Imprime a linha DENS para colar em ui/js/logos.js (FP.logos.fit usa-a; sem ela usa a densidade de referência). SVG precisa de rsvg-convert.
Uso: python3 tools/logos-medir.py [privado/servicos]"""
import json, os, subprocess, sys, io
from PIL import Image
import numpy as np
raiz = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), '..', 'privado', 'servicos')
mapa = json.load(open(os.path.join(raiz, 'mapa.json')))
dens = {}
for sid, m in mapa.items():
    f = os.path.join(raiz, m['web'])
    if f.endswith('.svg'):
        im = Image.open(io.BytesIO(subprocess.run(['rsvg-convert', '-h', '400', f], check=True, capture_output=True).stdout)).convert('RGBA')
    else:
        im = Image.open(f).convert('RGBA')
    A = np.array(im.split()[3]).astype(float) / 255
    ys, xs = np.where(A > 0.06)
    x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
    W, H = im.size; w, h = x1 - x0, y1 - y0
    d = float(A[y0:y1, x0:x1].mean()); dens[sid] = round(d, 3)
    marg = max(x0, y0, W - x1, H - y1) / max(W, H)
    print(f"{sid:11s} ficheiro {W / H:.3f}  tinta {w / h:.3f}  mapa.a {m.get('a')}  margem máx. {marg * 100:.1f} %  densidade {d:.3f}" + ("   <- recortar (margens > 3 %)" if marg > .03 else ""))
print("\nvar DENS = { " + ", ".join(f"{k}: {v}" for k, v in dens.items()) + " };")
