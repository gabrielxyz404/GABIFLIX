#!/usr/bin/env python3
"""Fala sintética (harmónicos pesados por formantes que mudam a cada sílaba, sílabas a ~4 Hz, f0 a variar, pausas): sinal de teste parecido com
voz (energia sobretudo abaixo de 3 kHz). Uso: speechish.py saida.wav segundos [semente] [taxa]"""
import sys, wave
import numpy as np
out, dur = sys.argv[1], float(sys.argv[2])
seed = int(sys.argv[3]) if len(sys.argv) > 3 else 1
sr = int(sys.argv[4]) if len(sys.argv) > 4 else 48000
rng = np.random.default_rng(seed)
n = int(dur * sr)
t = np.arange(n) / sr
f0 = 140 + 60 * np.sin(2 * np.pi * 0.23 * t + seed) + 25 * np.sin(2 * np.pi * 0.9 * t)
ph = 2 * np.pi * np.cumsum(f0) / sr
nsyl = int(dur * 4.2) + 2
F = rng.uniform([300, 800, 2200], [800, 2400, 3000], size=(nsyl, 3))
sig = np.zeros(n)
CH = sr * 5
for a in range(0, n, CH):
    b = min(n, a + CH)
    syl = (t[a:b] * 4.2).astype(int)
    for h in range(1, 40):
        fh = f0[a:b] * h
        wt = np.zeros(b - a)
        for k in range(3):
            wt += np.exp(-0.5 * ((fh - F[syl, k]) / (150 + 80 * k)) ** 2) * (1.0, 0.6, 0.3)[k]
        sig[a:b] += np.sin(h * ph[a:b]) * wt
env = np.clip(np.sin(2 * np.pi * 4.2 * t) * 1.4, 0, 1) ** 0.7
gate = (np.sin(2 * np.pi * 0.11 * t + seed) > -0.5).astype(float)
sig = sig * env * gate
sig += rng.normal(0, 0.01, n) + 0.03 * rng.normal(0, 1, n) * env
sig = sig / (np.abs(sig).max() + 1e-9) * 0.7
with wave.open(out, 'wb') as f:
    f.setnchannels(1); f.setsampwidth(2); f.setframerate(sr); f.writeframes((sig * 32767).astype('<i2').tobytes())
