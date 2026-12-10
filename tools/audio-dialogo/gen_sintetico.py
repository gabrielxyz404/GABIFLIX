#!/usr/bin/env python3
"""Material sintetico realista para medir o canal de dialogo (mono x dialogo).

Voz (TTS: flite via ffmpeg, ou espeak-ng) so no canal CENTRAL; musica, efeitos e "burburinho" (vozes de fundo) em L/R/surround/LFE, com a musica a incluir
timbres que enganam o VAD (coro "aah" com formantes, solista com vibrato). Cenas alternadas: conversa (falas seguidas, musica baixa) e acao (falas raras,
musica e efeitos fortes). A relacao voz/musica e medida NO MONO que o libVLC faria (nas janelas com fala) e fixada em -6, -10 ou -15 dB.
Saidas (em --out): s<seed>_snr<N>_51.wav (6 canais, 16 kHz, WAVE_FORMAT_EXTENSIBLE, mascara 0x3F), s<seed>_snr<N>_st.wav (estereo Lo/Ro, o que uma release
com a faixa ja reduzida teria), s<seed>.srt (as falas, com folgas e jitter de uma legenda humana) e s<seed>_truth.json.
Uso: gen_sintetico.py --out DIR --seed 1 [--minutes 8] [--snr -6 -10 -15] [--tts flite|espeak]
"""
import argparse, json, os, struct, subprocess, sys, hashlib
import numpy as np
from scipy import signal

SR = 16000

LINES = """I told you not to come back here.
We have less than an hour before they find us.
Do you really believe that story?
Give me the keys, I will drive.
There is something wrong with the engine.
She never said anything about a brother.
Nobody leaves this room until I get an answer.
It was raining the night my father disappeared.
Tell the captain we are ready to leave.
I can't do this without you, you know that.
The package arrives at midnight, not a minute before.
Why would anyone want to hide a letter like that?
Stay behind me and keep your head down.
He promised he would call as soon as he landed.
That's the third time this week the power has failed.
Open the door, please, I am begging you.
Everything we built is about to disappear.
You have my word, nothing will happen to her.
Look at the map again, the river should be right here.
I used to think the city never slept.
The doctor says it will take a few more days.
Somebody must have seen what happened on that bridge.
We were friends once, a very long time ago.
Don't just stand there, help me with this.
The signal is coming from the old observatory.
Is it true that they found the ship?
I'd rather walk home than ride with him.
You were supposed to be at the station an hour ago.
Please sit down and tell me everything from the beginning.
This is the last chance we are going to get.
My grandmother kept all her letters in that box.
The whole village came out to watch the storm.
I have never been so afraid in my entire life.
They say the old house is haunted, but I don't believe it.
Bring the lantern, it's getting dark outside.
What did you do with the money?
We need to leave before the tide comes in.
He looked at me as if I were a stranger.
You can't trust anyone in this town.
I'll meet you at the harbor at sunrise.
That was the best coffee I have had in years.
Tell them the bridge is closed until further notice.
I kept my promise, now it's your turn.
Nothing about this feels right to me.
Wait here, I will be back in a few minutes.
The senator refused to answer any more questions.
Can you hear that sound coming from the basement?
I don't care what the others think.
One more step and I will call the police.
It took us three days to cross the desert.
She laughed so hard that she dropped the glass.
There is no way out except through the tunnel.
You taught me everything I know about the sea.
Check the radio again, maybe someone is listening.
All I wanted was a quiet life in the country.
The train leaves in ten minutes, we must hurry.
I saw him last night near the old mill.
How long have you known about this?
Don't tell me you forgot the tickets again.
The king has ordered the gates to be closed.
We will rebuild it, stone by stone if we have to.
Every night I hear the same song in my dreams.
I think we are being followed.
If you see my sister, tell her I am safe.
That is not what the report says.
Let me show you something you will never forget.
He was the bravest man I have ever met.
You are making a terrible mistake.
The market opens at six, so we should go early.
I never thought I would see this place again.
Somebody turned off the lights on the second floor.
The engineers say the dam will not hold much longer.
Take this, and don't let anyone see it.
How do you know my name?
I have been waiting for this day for twenty years.
Be careful, the floor is slippery over there.
They will never believe us without proof.
Tell me the truth, and I will help you.
It's only a matter of time before the storm hits.
My brother runs a small shop near the station.
The old man smiled and said nothing at all.
We should have taken the other road.
This place gives me the creeps.
Please forgive me, I didn't know what else to do.
The captain wants everyone on deck immediately.
Why is the door locked from the inside?
I'll handle the guards, you get the documents.
That painting has been in our family for generations.
She whispered something I could not understand.
Have you seen the news this morning?
The war is over, but nobody told the soldiers.
Hold on tight, this is going to be rough.
You cannot buy back the years you have lost.
I am not leaving without my daughter.
The professor will see you now.
There is a message for you at the front desk.
The fire started in the kitchen around midnight.
I'll never forget the sound of that bell.
Do you want tea or something stronger?
The mountain pass will be closed all winter.
Listen carefully, because I will only say this once.
We lost contact with the base two hours ago.
He told me the whole story over dinner.
It's strange how quiet the streets are tonight.
Nobody believed her when she said she saw the lights.
Let's go before they change their minds.
The boat is small, but it will get us across.
I wrote your name on the wall so I wouldn't forget.
Is anyone out there? Can anybody hear me?
The harvest was good this year, thank heaven.
We cannot afford another mistake like that one.
Tell your men to put down their weapons.
She grew up in a house full of music.
I will not ask you again.
That's what I have been trying to tell you all along.
You look like you have seen a ghost.
The garden has not changed since I was a child.
Pass me the wrench and hold the light steady.
Whatever happens tonight, stay together.
The letter was never delivered.
I had a dream about this exact moment.
Find the others and meet me at the north gate.
There must be an explanation for all of this.
He walked out into the snow and was never seen again.""".strip().split("\n")

FLITE = ["kal", "awb", "rms", "slt", "kal16"]
ESPEAK = ["en-us+m3", "en-gb+f2", "en-us+f4", "en-gb+m5", "en-us+m1"]


def tts(text, voice, cache, kind):
    h = hashlib.md5((kind + voice + text).encode()).hexdigest()[:12]
    f = os.path.join(cache, h + ".wav")
    if not os.path.exists(f):
        if kind == "flite":
            tf = os.path.join(cache, h + ".txt")
            open(tf, "w").write(text)
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "flite=textfile=%s:voice=%s" % (tf, voice), "-ar", str(SR), "-ac", "1", f], check=True)
        else:
            tmp = f + ".tmp.wav"
            subprocess.run(["espeak-ng", "-v", voice, "-s", "150", "-w", tmp, text], check=True)
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", tmp, "-ar", str(SR), "-ac", "1", f], check=True)
            os.remove(tmp)
    d = subprocess.run(["ffmpeg", "-v", "error", "-i", f, "-f", "s16le", "-ac", "1", "-"], capture_output=True, check=True).stdout
    x = np.frombuffer(d, dtype=np.int16).astype(np.float64) / 32768.0
    # tira o silencio das pontas
    e = np.abs(x)
    idx = np.where(e > 0.02 * max(e.max(), 1e-6))[0]
    if len(idx) == 0:
        return x
    a, b = max(0, idx[0] - int(0.03 * SR)), min(len(x), idx[-1] + int(0.05 * SR))
    return x[a:b]


def lp(x, fc, order=2):
    sos = signal.butter(order, fc / (SR / 2), "low", output="sos")
    return signal.sosfilt(sos, x)


def hp(x, fc, order=2):
    sos = signal.butter(order, fc / (SR / 2), "high", output="sos")
    return signal.sosfilt(sos, x)


def bp(x, f0, f1, order=2):
    sos = signal.butter(order, [f0 / (SR / 2), min(0.98, f1 / (SR / 2))], "band", output="sos")
    return signal.sosfilt(sos, x)


def midi(m):
    return 440.0 * 2 ** ((m - 69) / 12.0)


def saw(freq, n, phase=0.0):
    t = np.arange(n) / SR
    ph = (freq * t + phase) % 1.0
    return 2 * ph - 1


def env_adsr(n, a=0.02, d=0.1, s=0.7, r=0.1):
    e = np.ones(n) * s
    na, nd, nr = int(a * SR), int(d * SR), int(r * SR)
    na, nr = min(na, n), min(nr, n)
    e[:na] = np.linspace(0, 1, na, endpoint=False) if na else e[:0]
    nd = min(nd, max(0, n - na))
    if nd:
        e[na:na + nd] = np.linspace(1, s, nd)
    if nr:
        e[n - nr:] *= np.linspace(1, 0, nr)
    return e


def decorrelate(x, rng):
    # all-pass em cascata + atraso curto: a mesma musica "larga" nos dois canais
    d = int(rng.integers(120, 480))
    y = np.concatenate([np.zeros(d), x[:-d]])
    b, a = signal.butter(1, rng.uniform(0.1, 0.3))
    return 0.6 * y + 0.4 * signal.lfilter(b, a, y)


def make_music(n, rng, intensity):
    """devolve (L, R, S_L, S_R, lead_c): musica em estereo largo, versao surround e o solista central (em fase em L e R)"""
    bpm = rng.uniform(88, 128)
    beat = 60.0 / bpm
    nb = int(n / SR / beat) + 2
    L = np.zeros(n); R = np.zeros(n); lead = np.zeros(n); bass = np.zeros(n); drums = np.zeros(n)
    roots = [57, 53, 60, 55, 52, 57, 62, 55]
    scale = [0, 2, 3, 5, 7, 8, 10, 12, 14, 15]
    for bar in range(nb // 4 + 1):
        t0 = int(bar * 4 * beat * SR)
        if t0 >= n:
            break
        root = roots[bar % len(roots)]
        dur = int(4 * beat * SR)
        seg = min(dur, n - t0)
        notes = [root, root + 7, root + 12, root + 15]
        chord_l = np.zeros(seg); chord_r = np.zeros(seg)
        for nt in notes:
            for k, det in enumerate((-0.07, 0.0, 0.08)):
                f = midi(nt) * 2 ** (det / 12)
                chord_l += saw(f, seg, rng.random()) * (1 if k != 2 else 0.5)
                chord_r += saw(f * 1.002, seg, rng.random()) * (1 if k != 0 else 0.5)
        e = env_adsr(seg, 0.25, 0.5, 0.8, 0.3)
        chord_l = lp(chord_l * e, rng.uniform(1500, 3200)); chord_r = lp(chord_r * e, rng.uniform(1500, 3200))
        L[t0:t0 + seg] += 0.07 * chord_l; R[t0:t0 + seg] += 0.07 * chord_r
        # baixo (centro, em L e R iguais)
        for q in range(4):
            tb = t0 + int(q * beat * SR)
            sg = min(int(beat * SR), n - tb)
            if sg <= 0:
                break
            f = midi(root - 24 + (7 if q == 2 else 0))
            b = (np.sin(2 * np.pi * f * np.arange(sg) / SR) + 0.4 * saw(f, sg)) * env_adsr(sg, 0.005, 0.1, 0.6, 0.05)
            bass[tb:tb + sg] += 0.22 * lp(b, 400)
        # solista com vibrato (centro) e melodia de colcheias
        if rng.random() < 0.7:
            for q in range(8):
                tb = t0 + int(q * beat * 0.5 * SR)
                sg = min(int(beat * 0.5 * SR * rng.choice([1, 1, 2])), n - tb)
                if sg <= 0:
                    break
                m = root + 12 + scale[int(rng.integers(0, len(scale)))]
                tt = np.arange(sg) / SR
                vib = 1 + 0.012 * np.sin(2 * np.pi * 5.5 * tt)
                ph = np.cumsum(midi(m) * vib) / SR
                s = 2 * (ph % 1.0) - 1
                # formantes ("aah"): o solista soa como uma voz cantada
                v = bp(s, 600, 900) + 0.7 * bp(s, 1000, 1400) + 0.3 * bp(s, 2500, 3200)
                lead[tb:tb + sg] += 0.16 * v * env_adsr(sg, 0.03, 0.1, 0.8, 0.08)
        # percussao
        for q in range(16):
            tb = t0 + int(q * beat * 0.25 * SR)
            if tb >= n:
                break
            if q % 4 == 0:
                sg = min(int(0.25 * SR), n - tb)
                tt = np.arange(sg) / SR
                drums[tb:tb + sg] += 0.45 * np.sin(2 * np.pi * (45 + 90 * np.exp(-tt * 28)) * tt) * np.exp(-tt * 9)
            if q % 8 == 4:
                sg = min(int(0.2 * SR), n - tb)
                tt = np.arange(sg) / SR
                drums[tb:tb + sg] += 0.3 * bp(rng.standard_normal(sg), 900, 5500) * np.exp(-tt * 18)
            if q % 2 == 1:
                sg = min(int(0.05 * SR), n - tb)
                drums[tb:tb + sg] += 0.07 * hp(rng.standard_normal(sg), 5000) * np.exp(-np.arange(sg) / SR * 70)
    # coro largo "aah" com ondas de volume silabicas (o que mais engana o VAD)
    choir_l = np.zeros(n); choir_r = np.zeros(n)
    nsec = int(n / SR / 20) + 1
    for s_ in range(nsec):
        if rng.random() < 0.5:
            continue
        a = int(s_ * 20 * SR + rng.uniform(0, 8) * SR); sg = min(int(rng.uniform(6, 14) * SR), n - a)
        if sg <= 0:
            continue
        tt = np.arange(sg) / SR
        for side, arr in ((0, choir_l), (1, choir_r)):
            f0 = midi(int(rng.choice([57, 60, 64, 67, 69]))) * (1 + 0.01 * side)
            ph = np.cumsum(f0 * (1 + 0.008 * np.sin(2 * np.pi * (4.7 + side * 0.4) * tt + rng.random() * 6))) / SR
            s = 2 * (ph % 1.0) - 1
            v = bp(s, 650, 950) + 0.8 * bp(s, 1050, 1450) + 0.25 * bp(s, 2400, 3400)
            am = 0.6 + 0.4 * np.sin(2 * np.pi * rng.uniform(2.8, 4.2) * tt + rng.random() * 6)   # ritmo silabico
            arr[a:a + sg] += 0.14 * v * am * env_adsr(sg, 1.0, 0.5, 0.9, 1.0)
    ML = L + choir_l + 0.55 * drums; MR = R + choir_r + 0.55 * drums
    # solista e baixo "no centro": iguais em L e R
    ML += 0.8 * lead + bass; MR += 0.8 * lead + bass
    # surround: versao decorrelada e com "sala" (reverb curta) dos mesmos instrumentos, mais baixa
    SL = 0.45 * decorrelate(lp(L + choir_l + 0.5 * lead, 3000), rng); SR_ = 0.45 * decorrelate(lp(R + choir_r + 0.5 * lead, 3000), rng)
    # intensidade da cena
    return ML * intensity, MR * intensity, SL * intensity, SR_ * intensity, (bass + drums) * intensity


def make_fx(n, rng, intensity_events):
    """efeitos: (L, R, SL, SR, LFE). intensity_events: lista de (tempo_s, forca)"""
    L = np.zeros(n); R = np.zeros(n); SL = np.zeros(n); SRr = np.zeros(n); LFE = np.zeros(n)
    for (t, pw) in intensity_events:
        a = int(t * SR)
        kind = rng.choice(["boom", "whoosh", "shot", "siren", "crash"])
        sg = int({"boom": 2.5, "whoosh": 1.6, "shot": 0.35, "siren": 3.5, "crash": 1.2}[kind] * SR)
        sg = min(sg, n - a)
        if sg <= 0:
            continue
        tt = np.arange(sg) / SR
        if kind == "boom":
            x = lp(rng.standard_normal(sg), 700) * np.exp(-tt * 1.8) + 0.8 * np.sin(2 * np.pi * (38 + 30 * np.exp(-tt * 4)) * tt) * np.exp(-tt * 2.2)
            low = np.sin(2 * np.pi * 42 * tt) * np.exp(-tt * 2.0)
        elif kind == "whoosh":
            x = bp(rng.standard_normal(sg), 400, 4000) * np.sin(np.pi * tt / tt[-1]) ** 2
            low = 0 * x
        elif kind == "shot":
            x = hp(rng.standard_normal(sg), 300) * np.exp(-tt * 18)
            low = 0.5 * np.sin(2 * np.pi * 60 * tt) * np.exp(-tt * 15)
        elif kind == "siren":
            f = 900 + 300 * np.sin(2 * np.pi * 0.55 * tt)
            x = 0.5 * signal.square(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * tt / tt[-1])
            x = lp(x, 3500)
            low = 0 * x
        else:
            x = hp(rng.standard_normal(sg), 800) * np.exp(-tt * 5) + 0.3 * bp(rng.standard_normal(sg), 200, 900) * np.exp(-tt * 3)
            low = 0 * x
        pan = rng.uniform(0, 1)
        L[a:a + sg] += pw * x * np.sqrt(1 - pan); R[a:a + sg] += pw * x * np.sqrt(pan)
        SL[a:a + sg] += 0.5 * pw * decorrelate(x, rng) * np.sqrt(1 - pan * 0.5); SRr[a:a + sg] += 0.5 * pw * decorrelate(x, rng) * np.sqrt(0.5 + pan * 0.5)
        LFE[a:a + sg] += pw * 1.2 * low
    # ambiente continuo (vento / motores): ruido castanho muito baixo e largo
    for ch in (L, R, SL, SRr):
        w = np.cumsum(rng.standard_normal(n)); w = hp(w, 40) ; w = lp(w, 600)
        ch += 0.002 * w / (np.std(w) + 1e-9) * 3
    return L, R, SL, SRr, LFE


def make_walla(n, rng, scenes, cache, kind, voices, mid):
    """vozes de fundo (multidao), nos canais largos: fala real sobreposta e acelerada em 'cenas de multidao'"""
    WL = np.zeros(n); WR = np.zeros(n); WSL = np.zeros(n); WSR = np.zeros(n)
    for (a, b) in scenes:
        t = a
        while t < b:
            line = LINES[int(rng.integers(0, len(LINES)))]
            v = voices[int(rng.integers(0, len(voices)))]
            x = tts(line, v, cache, kind)
            # sobe o tom e acelera (reamostragem): outra "pessoa"
            rate = rng.uniform(0.85, 1.25)
            x = signal.resample(x, int(len(x) / rate))
            i = int(t * SR)
            m = min(len(x), n - i)
            if m <= 0:
                break
            g = rng.uniform(0.4, 1.0)
            pans = rng.random(4)
            WL[i:i + m] += g * pans[0] * x[:m]; WR[i:i + m] += g * (1 - pans[0]) * x[:m]
            WSL[i:i + m] += 0.6 * g * pans[1] * decorrelate(x[:m], rng); WSR[i:i + m] += 0.6 * g * (1 - pans[1]) * decorrelate(x[:m], rng)
            t += rng.uniform(0.4, 2.0)
    return lp(WL, 3800), lp(WR, 3800), lp(WSL, 3800), lp(WSR, 3800)


def write_wav(path, x, rate, mask):
    """x: [n, ch] float em -1..1 -> WAV 16 bits (WAVE_FORMAT_EXTENSIBLE se ch > 2)"""
    ch = x.shape[1]
    pcm = np.clip(np.round(x * 32767), -32768, 32767).astype("<i2").tobytes()
    if ch <= 2:
        fmt = struct.pack("<HHIIHH", 1, ch, rate, rate * 2 * ch, 2 * ch, 16)
    else:
        guid = struct.pack("<IHH8B", 1, 0, 0x10, 0x80, 0, 0, 0xAA, 0, 0x38, 0x9B, 0x71)
        fmt = struct.pack("<HHIIHHHHI", 0xFFFE, ch, rate, rate * 2 * ch, 2 * ch, 16, 22, 16, mask) + guid
    with open(path, "wb") as f:
        f.write(b"RIFF" + struct.pack("<I", 4 + 8 + len(fmt) + 8 + len(pcm)) + b"WAVE")
        f.write(b"fmt " + struct.pack("<I", len(fmt)) + fmt)
        f.write(b"data" + struct.pack("<I", len(pcm)) + pcm)


def fmt_ts(t):
    t = max(0.0, t)
    h = int(t // 3600); m = int(t % 3600 // 60); s = t % 60
    return "%02d:%02d:%06.3f" % (h, m, s)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--minutes", type=float, default=8)
    ap.add_argument("--snr", type=float, nargs="+", default=[-6, -10, -15])
    ap.add_argument("--tts", default="flite", choices=["flite", "espeak"])
    ap.add_argument("--dub", action="store_true", help="gera tambem a faixa 5.1 'dobrada' (outras vozes, mesmas falas e tempos com +-8%% de duracao): s<seed>_snr<N>_dub51.wav")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    cache = os.path.join(a.out, "tts")
    os.makedirs(cache, exist_ok=True)
    rng = np.random.default_rng(a.seed)
    voices = FLITE if a.tts == "flite" else ESPEAK
    n = int(a.minutes * 60 * SR)

    # ---- cenas: conversa (falas seguidas, musica baixa) e acao (falas raras, musica e efeitos fortes)
    scenes = []
    t = 3.0
    total = n / SR
    while t < total - 5:
        kind = "conversa" if (len(scenes) % 2 == 0) == (rng.random() < 0.7) else "acao"
        dur = rng.uniform(35, 90)
        scenes.append((t, min(total, t + dur), kind))
        t += dur
    # ---- dialogo
    dlg = np.zeros(n)
    dlg_d = np.zeros(n)
    dvoices = voices[2:] + voices[:2]
    cues = []
    speakers = {}
    li = 0
    for (a0, b0, kind) in scenes:
        t = a0 + rng.uniform(0.5, 2.5)
        pair = [voices[int(rng.integers(0, len(voices)))], voices[int(rng.integers(0, len(voices)))]]
        turn = 0
        while t < b0 - 2:
            k = 1 if rng.random() < 0.7 else 2
            text_parts = []; start = t; xs = []; xd = []
            for _ in range(k):
                line = LINES[(li * 7 + int(rng.integers(0, 3))) % len(LINES)]; li += 1
                x = tts(line, pair[turn % 2], cache, a.tts)
                xs.append(x); text_parts.append(line)
                if a.dub:   # a dobragem: outra voz, mesma fala, duracao +-8% (sincronizada com os labios, nao identica)
                    dv = dvoices[voices.index(pair[turn % 2])]
                    xx = tts(line, dv, cache, a.tts)
                    xd.append(signal.resample(xx, max(1, int(len(x) * rng.uniform(0.92, 1.08)))))
                if len(xs) < k:
                    gap_s = np.zeros(int(rng.uniform(0.25, 0.6) * SR))
                    xs.append(gap_s)
                    if a.dub: xd.append(gap_s)
            x = np.concatenate(xs)
            xdub = np.concatenate(xd) if a.dub else None
            x = x * rng.uniform(0.8, 1.0)
            i = int(start * SR)
            if i + len(x) >= n:
                break
            dlg[i:i + len(x)] += x
            if a.dub:
                m = min(len(xdub), n - i)
                dlg_d[i:i + m] += xdub[:m] * (0.8 if False else 1.0)
            # legenda "humana": entra ~um pouco antes/depois da voz, sai um pouco depois
            cs = start + rng.normal(0.0, 0.07); ce = start + len(x) / SR + rng.uniform(0.15, 0.6)
            cues.append((cs, ce, " ".join(text_parts)))
            turn += 1
            gap = rng.uniform(0.3, 2.2) if kind == "conversa" else rng.uniform(5, 20)
            t = start + len(x) / SR + gap
    # ---- musica por cena (intensidade); efeitos nas cenas de acao; burburinho em cenas de multidao
    inten = np.zeros(n)
    for (a0, b0, kind) in scenes:
        i0, i1 = int(a0 * SR), int(b0 * SR)
        inten[i0:i1] = rng.uniform(0.15, 0.45) if kind == "conversa" else rng.uniform(0.8, 1.0)
    inten[:int(3 * SR)] = 0.3
    inten = np.maximum(inten, 0.1)
    inten = lp(inten, 0.5, 1)   # transicoes suaves entre cenas
    mL, mR, mSL, mSR, mLow = make_music(n, rng, 1.0)
    mL *= inten; mR *= inten; mSL *= inten; mSR *= inten; mLow *= inten
    ev = []
    for (a0, b0, kind) in scenes:
        t = a0 + 1
        while t < b0 - 1:
            ev.append((t, rng.uniform(0.25, 0.7) if kind == "acao" else rng.uniform(0.04, 0.12)))
            t += rng.uniform(3, 9) if kind == "acao" else rng.uniform(12, 30)
    fL, fR, fSL, fSR, fLFE = make_fx(n, rng, ev)
    crowd = [(a0, b0) for (a0, b0, kind) in scenes if rng.random() < 0.35]
    wL, wR, wSL, wSR = make_walla(n, rng, crowd, cache, a.tts, voices, None)
    wal = 0.10
    # ---- bed 5.1 (sem dialogo)
    FL = mL + fL + wal * wL; FR = mR + fR + wal * wR
    SL = mSL + fSL + wal * 1.2 * wSL; SRr = mSR + fSR + wal * 1.2 * wSR
    LFE = fLFE + 0.6 * lp(mLow, 120)
    # o central do bed: sobra da musica (-14 dB) e do burburinho
    Cb = 0.2 * 0.5 * (mL + mR) + 0.05 * (wL + wR) + 0.15 * (fL + fR)
    # dialogo: o central, mais um pouco de sala em L/R/surround (-22 dB), decorrelacionado
    dl_l = decorrelate(dlg, rng); dl_r = decorrelate(dlg, rng)
    # ---- ganho do dialogo por relacao voz/musica no MONO (ITU, sem LFE), nas janelas com fala
    sp = np.zeros(n, dtype=bool)
    for (cs, ce, _) in cues:
        sp[max(0, int((cs + 0.1) * SR)):min(n, int((ce - 0.2) * SR))] = True
    speechy = (np.abs(lp(dlg, 3000)) > 0.005)
    sp &= speechy

    def mono_itu(FLx, FRx, Cx, SLx, SRx):
        return 0.5 * (FLx + 0.7071 * Cx + 0.7071 * SLx + FRx + 0.7071 * Cx + 0.7071 * SRx)

    bed_m = mono_itu(FL, FR, Cb, SL, SRr)
    bed_rms = np.sqrt(np.mean(bed_m[sp] ** 2))
    d_only = mono_itu(0.03 * dl_l, 0.03 * dl_r, dlg, 0.07 * dl_l, 0.07 * dl_r)
    d_rms = np.sqrt(np.mean(d_only[sp] ** 2))
    open(os.path.join(a.out, "s%d.srt" % a.seed), "w").write("".join("%d\n%s --> %s\n%s\n\n" % (i + 1, fmt_ts(cs), fmt_ts(ce), tx) for i, (cs, ce, tx) in enumerate(sorted(cues))))
    json.dump({"seed": a.seed, "minutes": a.minutes, "cues": len(cues), "scenes": [(s[0], s[1], s[2]) for s in scenes]}, open(os.path.join(a.out, "s%d_truth.json" % a.seed), "w"))
    for snr in a.snr:
        g = (10 ** (snr / 20.0)) * bed_rms / d_rms
        C = Cb + g * dlg
        FLx = FL + 0.03 * g * dl_l; FRx = FR + 0.03 * g * dl_r
        SLx = SL + 0.07 * g * dl_l; SRx = SRr + 0.07 * g * dl_r
        x6 = np.stack([FLx, FRx, C, LFE, SLx, SRx], axis=1)
        # estereo Lo/Ro da release (ITU, sem LFE)
        Lo = FLx + 0.7071 * C + 0.7071 * SLx; Ro = FRx + 0.7071 * C + 0.7071 * SRx
        st = np.stack([Lo, Ro], axis=1)
        k6 = 0.9 / max(np.abs(x6).max(), 1e-9); k2 = 0.9 / max(np.abs(st).max(), 1e-9)
        # mesma escala nos dois para a comparacao ser justa: usa o maior
        kk = min(k6, k2 * 1.0)
        write_wav(os.path.join(a.out, "s%d_snr%d_51.wav" % (a.seed, snr)), x6 * k6, SR, 0x3F)
        if a.dub:
            gd = g * np.sqrt(np.mean(dlg[sp] ** 2) / max(1e-12, np.mean(dlg_d[sp] ** 2)))   # a mesma relacao voz/musica da faixa original
            xd6 = np.stack([FL + 0.03 * gd * decorrelate(dlg_d, rng), FR + 0.03 * gd * decorrelate(dlg_d, rng), Cb + gd * dlg_d, LFE,
                            SL + 0.07 * gd * decorrelate(dlg_d, rng), SRr + 0.07 * gd * decorrelate(dlg_d, rng)], axis=1)
            write_wav(os.path.join(a.out, "s%d_snr%d_dub51.wav" % (a.seed, snr)), xd6 * (0.9 / max(np.abs(xd6).max(), 1e-9)), SR, 0x3F)
        write_wav(os.path.join(a.out, "s%d_snr%d_st.wav" % (a.seed, snr)), st * k2, SR, 0x3)
        print("ok", a.seed, snr, "g=%.3f" % g, "pico51=%.2f" % np.abs(x6 * k6).max(), flush=True)


if __name__ == "__main__":
    main()
