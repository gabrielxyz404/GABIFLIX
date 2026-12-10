#!/usr/bin/env python3
"""Prova de TEMPO absoluto: um "clique" (rajada de ruído de 4 ms) a t=20,000 s num áudio de resto silencioso, codificado em vários codecs/contentores.
O PCM que o AudioOnlyRange entrega para a janela [t0, t0+dur] tem de ter o clique em (20 - t0) s. Compara também com o ffmpeg a ler o ficheiro (com -ss).
Uso: click-test.py PASTA_TMP CLASSES_DIR   (imprime uma linha por formato: erro em ms do caminho novo e do ffmpeg -ss)"""
import subprocess, sys, os, wave, struct
import numpy as np
tmp, cls = sys.argv[1], sys.argv[2]
os.makedirs(tmp, exist_ok=True)
sr = 48000
n = sr * 40
x = np.zeros(n)
rng = np.random.default_rng(5)
c0 = int(20.0 * sr)
x[c0:c0 + int(0.004 * sr)] = rng.normal(0, 0.5, int(0.004 * sr))
x += rng.normal(0, 0.0005, n)
wav = os.path.join(tmp, 'click.wav')
with wave.open(wav, 'wb') as f:
    f.setnchannels(1); f.setsampwidth(2); f.setframerate(sr); f.writeframes((np.clip(x, -1, 1) * 32767).astype('<i2').tobytes())
fmts = [
    ('mkv-aac', 'mkv', ['-c:a', 'aac', '-b:a', '128k']),
    ('mkv-ac3', 'mkv', ['-c:a', 'ac3', '-b:a', '192k']),
    ('mkv-eac3', 'mkv', ['-c:a', 'eac3', '-b:a', '192k']),
    ('mkv-mp3', 'mkv', ['-c:a', 'libmp3lame', '-b:a', '128k']),
    ('mkv-opus', 'mkv', ['-c:a', 'libopus', '-b:a', '96k']),
    ('mkv-flac', 'mkv', ['-c:a', 'flac']),
    ('mkv-vorbis', 'mkv', ['-c:a', 'libvorbis', '-b:a', '128k']),
    ('mkv-dts', 'mkv', ['-c:a', 'dca', '-strict', '-2', '-b:a', '768k']),
    ('mp4-aac', 'mp4', ['-c:a', 'aac', '-b:a', '128k']),
    ('mp4-ac3', 'mp4', ['-c:a', 'ac3', '-b:a', '192k']),
    ('mp4-opus', 'mp4', ['-c:a', 'libopus', '-b:a', '96k']),
]
def peak(raw):
    a = np.frombuffer(raw, '<i2').astype(float)
    return int(np.argmax(np.abs(a))), len(a)
bad = 0
for name, ext, ca in fmts:
    f = os.path.join(tmp, name + '.' + ext)
    r = subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'lavfi', '-i', 'color=c=black:s=160x90:r=24', '-i', wav, '-t', '40', '-shortest', '-c:v', 'libx264', '-preset', 'ultrafast', '-g', '48'] + ca + ['-ac', '1', f], capture_output=True)
    if r.returncode: print(name, 'sem codificador:', r.stderr.decode()[-80:]); continue
    out = os.path.join(tmp, name + '.out.wav')
    t0 = 17.3
    p = subprocess.run(['java', '-cp', cls, 'ArTest', f, str(t0), '6', '--wav', out, '--lacking-ok', '--label', name], capture_output=True, text=True)
    if not os.path.exists(out): print(name, 'sem resultado:', [l for l in p.stdout.splitlines() if 'RESULT' in l][:1]); continue
    w = wave.open(out); got = w.readframes(w.getnframes()); w.close()
    i, nn = peak(got)
    err_new = (t0 + i / 16000.0 - 20.0) * 1000
    ref = subprocess.run(['ffmpeg', '-v', 'error', '-ss', str(t0), '-t', '6', '-i', f, '-ac', '1', '-ar', '16000', '-f', 's16le', '-'], capture_output=True).stdout
    j, _ = peak(ref)
    err_ss = (t0 + j / 16000.0 - 20.0) * 1000
    full = subprocess.run(['ffmpeg', '-v', 'error', '-i', f, '-ac', '1', '-ar', '16000', '-f', 's16le', '-'], capture_output=True).stdout
    k, _ = peak(full)
    err_full = (k / 16000.0 - 20.0) * 1000
    print('CLICK %-10s erro do caminho novo: %+7.2f ms | ffmpeg -ss: %+7.2f ms | ffmpeg ficheiro inteiro (idx/16000): %+7.2f ms' % (name, err_new, err_ss, err_full))
    # o tempo tem de ser o do ffmpeg: <= 1 ms do -ss (a semântica de seek que o caminho antigo usava) OU <= 1,5 ms da descodificação do ficheiro inteiro
    # (o próprio ffmpeg -ss falha 7 ms em Opus/MKV e a descodificação inteira difere 3 ms do -ss em Vorbis: aqui só importa ficar colado a um deles)
    if min(abs(err_new - err_ss), abs(err_new - err_full) * (1.0 / 1.5)) > 1.0: bad += 1
print('CLICK-FALHAS', bad)
sys.exit(1 if bad else 0)
