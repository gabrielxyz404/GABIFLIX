"""Percentagem de píxeis diferentes entre duas capturas (região opcional y0:y1). Uso: python3 imgcmp.py a.png b.png [y0 y1]"""
import sys
from PIL import Image
import numpy as np
a = Image.open(sys.argv[1]).convert("RGB"); b = Image.open(sys.argv[2]).convert("RGB")
y0, y1 = (int(sys.argv[3]), int(sys.argv[4])) if len(sys.argv) > 4 else (0, a.size[1])
A = np.asarray(a, int)[y0:y1]; B = np.asarray(b, int)[y0:y1]
print("%.2f" % ((np.abs(A - B).max(2) > 24).mean() * 100))
