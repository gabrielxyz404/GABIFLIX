"""mac-ler.py <registo> <ponto ms>: ms do play() ao 1.º quadro e a 1 s de filme visto depois do ponto. Sai com 1 enquanto não houver os dois."""
import re, sys
p = int(sys.argv[2]); t0 = q = a = None; ref = None
for l in open(sys.argv[1], errors='replace') if __import__('os').path.exists(sys.argv[1]) else []:
    m = re.match(r'([\d.]+) (.*)', l)
    if not m: continue
    t, x = float(m[1]), m[2]
    if 'arranque: play()' in x: t0 = t
    if t0 and q is None and 'primeiro quadro' in x: q = t
    e = re.search(r'estado=\d+ tempo=(\d+)', x)
    if t0 and a is None and e:
        ms = int(e[1])
        if ms >= p - 20000 and ms > 0:
            if ref is None or ms < ref: ref = ms
            if ms >= ref + 1000: a = t
print('quadro=%s andar=%s' % (q and round((q - t0) * 1000), a and round((a - t0) * 1000)))
sys.exit(0 if q and a else 1)
