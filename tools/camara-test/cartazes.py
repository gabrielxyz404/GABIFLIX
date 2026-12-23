#!/usr/bin/env python3
"""Cartazes inventados para a prova do «Ler capa» no emulador. Uso: cartazes.py <pasta>. Escreve N.png e esperado.txt («N|título»)."""
import os, sys
from PIL import Image, ImageDraw, ImageFont

F = '/usr/share/fonts/truetype/dejavu/DejaVu%s.ttf'
W, H = 720, 1080


def font(size, name='Sans-Bold'):
    return ImageFont.truetype(F % name, size)


def poster(top, bottom, lines, angle=0):
    img = Image.new('RGB', (W, H))
    d = ImageDraw.Draw(img)
    for y in range(H):
        d.line([(0, y), (W, y)], fill=tuple(int(a + (b - a) * y / H) for a, b in zip(top, bottom)))
    d.ellipse([220, 260, 500, 540], fill=(233, 214, 130))
    for text, y, size, name, color in lines:
        f = font(size, name)
        d.text(((W - d.textlength(text, font=f)) / 2, y), text, font=f, fill=color)
    return img.rotate(angle, resample=Image.BICUBIC, fillcolor=(40, 34, 30))


white, grey = (244, 244, 246), (200, 200, 205)
CASOS = [
    ('O ÚLTIMO FAROL', poster((20, 30, 70), (10, 12, 30), [('JOÃO SILVA   MARIA COSTA', 60, 30, 'Sans', grey), ('A luz que ninguém apaga', 760, 30, 'Serif', grey),
                                                        ('O ÚLTIMO FAROL', 860, 66, 'Sans-Bold', white), ('REALIZADO POR ANA REIS', 1010, 18, 'Sans', grey)])),
    ('A CASA DO VALE', poster((20, 80, 70), (8, 25, 20), [('PEDRO NUNES', 80, 34, 'Sans', grey), ('A CASA', 690, 110, 'Sans-Bold', white), ('DO VALE', 820, 110, 'Sans-Bold', white),
                                                       ('BREVEMENTE NOS CINEMAS', 1000, 24, 'Sans', grey)], 4)),
    ('SAL E CINZA', poster((90, 70, 20), (30, 18, 8), [('UMA HISTÓRIA DE DOIS IRMÃOS', 100, 28, 'Sans', grey), ('SAL E CINZA', 850, 82, 'Serif-Bold', white)], -5)),
    ('NOITE BRANCA', poster((60, 30, 110), (12, 8, 24), [('NETFLIX', 40, 70, 'Sans-Bold', (229, 9, 20)), ('NOITE BRANCA', 840, 76, 'Sans-Bold', white),
                                                      ('do mesmo autor de Maré Alta', 950, 26, 'Sans', grey)])),
]

# caminho completo (stress.sh): um filme a sério, para a pesquisa de verdade o encontrar
REAL = poster((10, 14, 30), (2, 2, 8), [('UM FILME DE CHRISTOPHER NOLAN', 90, 28, 'Sans', grey), ('INTERSTELLAR', 860, 84, 'Sans-Bold', white)])

out = sys.argv[1]
os.makedirs(out, exist_ok=True)
REAL.save(os.path.join(out, 'real.png'))
with open(os.path.join(out, 'esperado.txt'), 'w', encoding='utf-8') as f:
    for i, (title, img) in enumerate(CASOS, 1):
        img.save(os.path.join(out, '%d.png' % i))
        f.write('%d|%s\n' % (i, title))
