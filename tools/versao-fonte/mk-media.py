#!/usr/bin/env python3
"""Dois filmes de teste do mesmo título (catálogo: 31 min) e UMA legenda certa para o primeiro:
  b.mkv = a versão do catálogo (1860 s, fala sintetizada nas mesmas horas das falas da legenda)
  a.mkv = "outra versão" (2100 s: as falas vêm esticadas 13 % e há cauda): a legenda não casa e a duração não é explicada
  film.srt = certa para b.mkv.   Uso: mk-media.py PASTA"""
import os, subprocess, sys, wave
out = sys.argv[1]; os.makedirs(out, exist_ok=True)
tmp = os.path.join(out, '_w'); os.makedirs(tmp, exist_ok=True)
phrases = ["Não, você não está entendendo isso, eu já disse que não vai dar.", "Então porque você está aqui? Eu estou com muito medo, tá bem?",
           "Obrigado, mas isso não é tudo, ele também tem uma filha.", "Nós já fomos até lá, meu amigo, e foi muito bem, sim.",
           "Ela vai ficar aqui, minha casa é dela também, pra mim tudo bem.", "Isso são coisas que você tem que saber, porque nós não temos tempo."]
DUR_B, DUR_A, STRETCH = 1860, 2100, 1.13
import random
rnd = random.Random(7)   # falas e intervalos irregulares: com um ritmo fixo o áudio tem picos ambíguos e o motor recusa até a legenda certa
cues = []; t = 18.0
while t + 6 < DUR_B - 10:
    cues.append((t, phrases[rnd.randrange(len(phrases))])); t += rnd.uniform(6.5, 17.0)
pcm = {}; SR = None
for k, ph in enumerate(phrases):
    f = os.path.join(tmp, 'p%d.wav' % k)
    subprocess.run(['espeak-ng', '-v', 'pt-br', '-s', '150', '-w', f, ph], check=True)
    w = wave.open(f); SR = w.getframerate(); pcm[ph] = w.readframes(w.getnframes()); w.close()

def fala(name, dur, k):
    buf = bytearray(b'\0\0' * SR * dur)
    for (t, ph) in cues:
        d = pcm[ph]; o = int(t * k * SR) * 2
        buf[o:o + len(d)] = d[:max(0, len(buf) - o)]
    p = os.path.join(tmp, name + '.wav')
    w = wave.open(p, 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(bytes(buf)); w.close()
    return p

def ts(x):
    h = int(x // 3600); m = int(x % 3600 // 60); s = x % 60
    return ('%02d:%02d:%06.3f' % (h, m, s)).replace('.', ',')

with open(os.path.join(out, 'film.srt'), 'w') as f:
    for n, (t, ph) in enumerate(cues, 1):
        dur = len(pcm[ph]) / 2 / SR
        f.write('%d\n%s --> %s\n%s\n\n' % (n, ts(t), ts(t + dur + 0.2), ph))
print(len(cues), 'falas; última acaba perto de', cues[-1][0])
for name, dur, k in (('b', DUR_B, 1.0), ('a', DUR_A, STRETCH)):
    w = fala(name, dur, k)
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'testsrc2=size=640x360:rate=12', '-i', w, '-t', str(dur), '-c:v', 'libx264', '-preset', 'ultrafast',
                    '-b:v', '120k', '-g', '120', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-b:a', '64k', os.path.join(out, name + '.mkv')], check=True)
subprocess.run(['rm', '-rf', tmp])
