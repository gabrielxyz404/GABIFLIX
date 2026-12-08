#!/usr/bin/env python3
"""Análise simples de capturas do emulador (só PIL).  img.py preto A.png  -> fração de pixéis escuros
   img.py dif A.png B.png [faixa]  -> diferença média (0-255) na faixa 'topo'|'base'|'tudo'
   img.py branco A.png  -> fração de pixéis quase brancos na faixa de baixo (legenda)"""
import sys
from PIL import Image, ImageChops, ImageStat

def load(p): return Image.open(p).convert('RGB')

def faixa(im, nome):
    w, h = im.size
    if nome == 'topo': return im.crop((0, 0, w, h // 4))
    if nome == 'base': return im.crop((0, h * 3 // 4, w, h))
    return im

m = sys.argv[1]
if m == 'preto':
    im = load(sys.argv[2]).convert('L').resize((192, 108))
    px = list(im.getdata())
    print('%.3f' % (sum(1 for p in px if p < 24) / len(px)))
elif m == 'dif':
    a, b = load(sys.argv[2]), load(sys.argv[3])
    n = sys.argv[4] if len(sys.argv) > 4 else 'tudo'
    d = ImageChops.difference(faixa(a, n), faixa(b, n)).convert('L')
    print('%.2f' % ImageStat.Stat(d).mean[0])
elif m == 'branco':
    im = faixa(load(sys.argv[2]), 'base').convert('L')
    px = list(im.getdata())
    print('%.4f' % (sum(1 for p in px if p > 235) / len(px)))
