#!/usr/bin/env python3
"""Filmes e legendas de teste do pré-arranque (tudo sintético: fala do espeak-ng, vídeo de teste do ffmpeg; nada real).
  t.mkv      70 min (4200 s), falas nas horas de film.srt (a verdade)
  film.srt   certa para t.mkv;  film25.srt = a mesma, com os tempos de uma legenda feita para 25 fps (x 23,976/25): acaba 187 s antes do fim do ficheiro;  film2425.srt = idem para um ficheiro de 24,000 fps (x 24/25)
  jump.srt   certa, menos entre 1950 e 2300 s onde está +4,0 s atrasada (um trecho que só se vê a meio do filme)
  d1..d10.srt  dez legendas PT diferentes só para contar quantas o player descarrega (texto igual, tempos deslocados)
  b.mkv / a.mkv  31 min: a versão do catálogo e "outra versão" (2100 s, falas esticadas 13 %);  v.srt / v2.srt = certas para b.mkv (duas, para haver prova)
Uso: mk-media.py PASTA"""
import os, random, subprocess, sys, wave
out = sys.argv[1]; os.makedirs(out, exist_ok=True)
tmp = os.path.join(out, '_w'); os.makedirs(tmp, exist_ok=True)
phrases = ["Não, você não está entendendo isso, eu já disse que não vai dar.", "Então porque você está aqui? Eu estou com muito medo, tá bem?",
           "Obrigado, mas isso não é tudo, ele também tem uma filha.", "Nós já fomos até lá, meu amigo, e foi muito bem, sim.",
           "Ela vai ficar aqui, minha casa é dela também, pra mim tudo bem.", "Isso são coisas que você tem que saber, porque nós não temos tempo."]
pcm = {}; SR = None
for k, ph in enumerate(phrases):
    f = os.path.join(tmp, 'p%d.wav' % k)
    subprocess.run(['espeak-ng', '-v', 'pt-br', '-s', '150', '-w', f, ph], check=True)
    w = wave.open(f); SR = w.getframerate(); pcm[ph] = w.readframes(w.getnframes()); w.close()

def mkcues(dur, seed):
    rnd = random.Random(seed)   # falas e intervalos irregulares (com um ritmo fixo o áudio tem picos ambíguos)
    cues = []; t = 18.0
    while t + 6 < dur - 10:
        cues.append((t, phrases[rnd.randrange(len(phrases))])); t += rnd.uniform(6.5, 17.0)
    return cues

def ts(x):
    h = int(x // 3600); m = int(x % 3600 // 60); s = x % 60
    return ('%02d:%02d:%06.3f' % (h, m, s)).replace('.', ',')

def srt(name, cues, f=lambda t: t):
    with open(os.path.join(out, name), 'w') as fh:
        for n, (t, ph) in enumerate(cues, 1):
            d = len(pcm[ph]) / 2 / SR
            fh.write('%d\n%s --> %s\n%s\n\n' % (n, ts(f(t)), ts(f(t) + d + 0.2), ph))

def fala(name, dur, cues, k=1.0):
    buf = bytearray(b'\0\0' * SR * dur)
    for (t, ph) in cues:
        d = pcm[ph]; o = int(t * k * SR) * 2
        buf[o:o + len(d)] = d[:max(0, len(buf) - o)]
    p = os.path.join(tmp, name + '.wav')
    w = wave.open(p, 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(bytes(buf)); w.close()
    return p

def video(name, dur, wav):
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'testsrc2=size=640x360:rate=24000/1001', '-i', wav, '-t', str(dur), '-c:v', 'libx264', '-preset', 'ultrafast',
                    '-b:v', '120k', '-g', '120', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-b:a', '64k', os.path.join(out, name + '.mkv')], check=True)

# filme longo
DUR_T = 4200
ct = mkcues(DUR_T, 11)
srt('film.srt', ct)
srt('film25.srt', ct, lambda t: t * 23.976 / 25.0)
srt('film2425.srt', ct, lambda t: t * 24.0 / 25.0)   # legenda de 25 fps num ficheiro de 24,000 fps (Rocky IV): x 24/25
srt('jump.srt', ct, lambda t: t + 4.0 if 1950 <= t < 2300 else t)
for i in range(1, 11): srt('d%d.srt' % i, ct, lambda t, i=i: t + 7.0 * i)
print('t:', len(ct), 'falas; última em', ct[-1][0])
video('t', DUR_T, fala('t', DUR_T, ct))
# filme curto + outra versão
DUR_B, DUR_A, STRETCH = 1860, 2100, 1.13
cb = mkcues(DUR_B, 7)
srt('v.srt', cb); srt('v2.srt', cb, lambda t: t + 0.3)
video('b', DUR_B, fala('b', DUR_B, cb)); video('a', DUR_A, fala('a', DUR_A, cb, STRETCH))
subprocess.run(['rm', '-rf', tmp])
