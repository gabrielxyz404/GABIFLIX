#!/usr/bin/env python3
"""Regressão visual: compara as fotos de duas pastas (antes/depois). Conta como diferente o pixel cujo canal mais diferente passa de 8/255.
Falha (código 1) se alguma foto tiver mais de LIMITE % de pixels diferentes (padrão 0,3) ou se faltar uma foto. Uso: compare.py ANTES DEPOIS [LIMITE]"""
import sys, os, glob
from PIL import Image, ImageChops
a, b = sys.argv[1], sys.argv[2]; lim = float(sys.argv[3]) if len(sys.argv) > 3 else 0.3
bad = 0; rows = []
for fa in sorted(glob.glob(os.path.join(a, '*.png'))):
    n = os.path.basename(fa); fb = os.path.join(b, n)
    if not os.path.exists(fb): rows.append((n, 'FALTA no depois')); bad += 1; continue
    ia, ib = Image.open(fa).convert('RGB'), Image.open(fb).convert('RGB')
    if ia.size != ib.size: rows.append((n, f'tamanho {ia.size} != {ib.size}')); bad += 1; continue
    d = ImageChops.difference(ia, ib).convert('L').point(lambda v: 255 if v > 8 else 0)
    n_diff = sum(1 for v in d.getdata() if v); pct = 100.0 * n_diff / (ia.size[0] * ia.size[1])
    ok = pct <= lim; bad += 0 if ok else 1
    rows.append((n, f'{pct:.4f}% {"ok" if ok else "ACIMA DO LIMITE"}'))
    if not ok: d.save(os.path.join(b, 'diff-' + n))
for n, r in rows: print(f'{n:34s} {r}')
print('FALHAS=%d (limite %.2f%%)' % (bad, lim)); sys.exit(1 if bad else 0)
