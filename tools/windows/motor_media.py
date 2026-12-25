"""Filme de prova do motor de legendas (só dados gerados): 20 min de voz sintética num MKV pequeno e legendas portuguesas certas, atrasadas e de outro filme, mais o addon de imitação.
Uso: motor_media.preparar(pasta, ffmpeg, falar) — falar(texto, wav) grava uma frase em WAV mono 16 kHz."""
import json, os, random, subprocess, wave
SR, DUR = 16000, 1200
FRASES = ["I already told you that this is not going to work at all.", "Then why are you here? I am very scared, all right?", "Thank you, but that is not everything, he also has a daughter.",
          "We have been there before, my friend, and it went very well.", "She is going to stay here, my house is hers too.", "These are things you have to know, because we do not have time."]
PT = ["Já te disse que isto não vai resultar de maneira nenhuma.", "Então porque é que estás aqui? Tenho muito medo, está bem?", "Obrigado, mas isso não é tudo, ele também tem uma filha.",
      "Já lá estivemos antes, meu amigo, e correu muito bem.", "Ela vai ficar aqui, a minha casa também é dela.", "São coisas que tens de saber, porque não temos tempo."]

def falas(seed, dur=DUR):
    r = random.Random(seed); t = 12.0; c = []
    while t + 8 < dur: c.append((t, r.randrange(len(FRASES)))); t += r.uniform(5.5, 14.0)
    return c
def ts(x): x = max(0, x); return ('%02d:%02d:%06.3f' % (x // 3600, x % 3600 // 60, x % 60)).replace('.', ',')

def preparar(pasta, ffmpeg, falar):
    os.makedirs(pasta, exist_ok=True); pcm = []
    for i, f in enumerate(FRASES):
        w = os.path.join(pasta, 'f%d.wav' % i); falar(f, w)
        with wave.open(w) as h: assert h.getframerate() == SR and h.getnchannels() == 1, 'a voz tem de vir em mono 16 kHz'; pcm.append(h.readframes(h.getnframes()))
    def srt(nome, c, atraso=0.0, escala=1.0, frases=PT):
        linhas = ('%d\n%s --> %s\n%s\n\n' % (n, ts(t * escala + atraso), ts((t + len(pcm[i]) / 2 / SR) * escala + atraso), frases[i]) for n, (t, i) in enumerate(c, 1))
        open(os.path.join(pasta, nome), 'w', encoding='utf-8').write(''.join(linhas))
    def filme(nome, c, extra=None):
        buf = bytearray(2 * SR * DUR)
        if extra: o = extra[0] * SR * 2; buf[o:o + len(extra[1])] = extra[1]
        for t, i in c: o = int(t * SR) * 2; buf[o:o + len(pcm[i])] = pcm[i]
        w = os.path.join(pasta, nome + '.wav')
        with wave.open(w, 'wb') as h: h.setnchannels(1); h.setsampwidth(2); h.setframerate(SR); h.writeframes(bytes(buf[:2 * SR * DUR]))
        subprocess.run([ffmpeg, '-v', 'error', '-y', '-f', 'lavfi', '-i', 'testsrc2=size=640x360:rate=24', '-i', w, '-t', str(DUR), '-c:v', 'libx264', '-preset', 'ultrafast', '-g', '48', '-pix_fmt', 'yuv420p',
                        '-b:v', '300k', '-c:a', 'aac', '-ar', '48000', '-b:a', '96k', os.path.join(pasta, nome + '.mkv')], check=True)
        os.remove(w)
    certa = falas(11)
    filme('voz', certa)
    srt('atrasada.srt', certa, 3.0); srt('certa.srt', certa); srt('outro.srt', falas(99)); srt('outro2.srt', falas(77))
    srt('en.srt', certa, frases=FRASES); srt('en2.srt', certa, 0.2, frases=FRASES)   # duas inglesas que concordam: dá para traduzir
    # o mesmo título com o vídeo de outra série (outravideo) e com o certo (certovideo): só muda a inglesa de dentro
    srt('certa2.srt', certa, 0.3); srt('certa3.srt', certa, 0.6); srt('en-outra.srt', falas(33), frases=FRASES)
    for nome, s in (('outravideo', 'en-outra.srt'), ('certovideo', 'en.srt')):
        subprocess.run([ffmpeg, '-v', 'error', '-y', '-i', os.path.join(pasta, 'voz.mkv'), '-i', os.path.join(pasta, s), '-map', '0', '-map', '1', '-c', 'copy', '-c:s', 'srt', '-metadata:s:s:0', 'language=eng', '-disposition:s:0', '0', os.path.join(pasta, nome + '.mkv')], check=True)
    # dois episódios com a mesma abertura (45 s de «música») em sítios diferentes, falas diferentes
    import numpy as np
    r = np.random.RandomState(5); x = np.zeros(45 * SR); n = SR // 3
    for k in range(0, len(x) - n, n):
        t = np.arange(n) / SR
        for f in r.choice([220, 262, 294, 330, 392, 440, 523, 587, 659, 784, 880, 1047, 1319, 1568], 3, False): x[k:k + n] += np.sin(2 * np.pi * f * t) * np.exp(-3 * t)
    abertura = (x / np.abs(x).max() * 20000).astype('<i2').tobytes()
    for nome, semente, quando in (('ep1', 21, 70), ('ep2', 22, 110)):
        c = [(t, i) for t, i in falas(semente) if t + 8 < quando or t > quando + 46]
        filme(nome, c, (quando, abertura)); srt(nome + '.srt', c)
    return certa

def addon(base, ficheiros):
    """a resposta do addon de legendas de imitação"""
    return json.dumps({'subtitles': [{'id': str(i), 'lang': l, 'm': 'i', 'url': base + '/' + f} for i, (f, l) in enumerate(ficheiros)]}).encode()
