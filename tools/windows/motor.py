"""Prova do motor de legendas em Java no Windows: fala sintética do próprio Windows (System.Speech), legenda com 3 s de atraso e uma legenda de outro filme;
compila as classes puras do Android, faz a JRE reduzida (jlink) e mede tempo e memória. Uso: python motor.py <pasta de saída> (precisa do JDK no PATH)"""
import glob, os, random, shutil, subprocess, sys, tempfile, time, wave
import psutil

RAIZ = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
OUT = os.path.abspath(sys.argv[1]); os.makedirs(OUT, exist_ok=True)
T = tempfile.mkdtemp(); SR = 16000; DUR = 1800
FRASES = ["I already told you that this is not going to work at all.", "Then why are you here? I am very scared, all right?", "Thank you, but that is not everything, he also has a daughter.",
          "We have been there before, my friend, and it went very well.", "She is going to stay here, my house is hers too.", "These are things you have to know, because we do not have time."]

ps = "Add-Type -AssemblyName System.Speech; $s=New-Object System.Speech.Synthesis.SpeechSynthesizer; $f=New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(16000,[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono); "
for i, t in enumerate(FRASES):
    ps += "$s.SetOutputToWaveFile('%s',$f); $s.Speak('%s'); " % (os.path.join(T, '%d.wav' % i), t)
subprocess.run(['powershell', '-NoProfile', '-Command', ps + "$s.Dispose()"], check=True)
pcm = []
for i in range(len(FRASES)):
    with wave.open(os.path.join(T, '%d.wav' % i)) as w: pcm.append(w.readframes(w.getnframes()))

def falas(seed):
    r = random.Random(seed); t = 18.0; c = []
    while t + 8 < DUR: c.append((t, r.randrange(len(FRASES)))); t += r.uniform(6.5, 17.0)
    return c

def ts(x): return ('%02d:%02d:%06.3f' % (x // 3600, x % 3600 // 60, x % 60)).replace('.', ',')
def srt(nome, c, atraso=0.0):
    p = os.path.join(T, nome)
    open(p, 'w', encoding='utf-8').write(''.join('%d\n%s --> %s\n%s\n\n' % (n, ts(t + atraso), ts(t + atraso + len(pcm[i]) / 2 / SR), FRASES[i]) for n, (t, i) in enumerate(c, 1)))
    return p

certa = falas(11); buf = bytearray(2 * SR * DUR)
for t, i in certa:
    o = int(t * SR) * 2; buf[o:o + len(pcm[i])] = pcm[i][:len(buf) - o]
wav = os.path.join(T, 'fala.wav')
with wave.open(wav, 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(bytes(buf[:2 * SR * DUR]))
legendas = [srt('atrasada-3s.srt', certa, 3.0), srt('adiantada-2s.srt', certa, -2.0), srt('certa.srt', certa), srt('outro-filme.srt', falas(99))]

pasta = os.path.join(RAIZ, 'android', 'app', 'src', 'main')
classes = os.path.join(T, 'classes')
subprocess.run(['javac', '-encoding', 'utf-8', '-nowarn', '--release', '17', '-d', classes] + glob.glob(os.path.join(pasta, 'java', 'io', 'github', 'gabrielxyz404', 'gabiflix', 'audiosync', '*.java'))
               + [os.path.join(RAIZ, 'tools', 'windows', 'MotorProva.java')], check=True)
jar = os.path.join(T, 'motor.jar'); subprocess.run(['jar', '--create', '--file', jar, '-C', classes, '.'], check=True)
jre = os.path.join(T, 'jre')
subprocess.run(['jlink', '--add-modules', 'java.base', '--strip-debug', '--no-man-pages', '--no-header-files', '--compress=zip-6', '--output', jre], check=True)
tam = sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(jre) for f in fs)
zipado = os.path.getsize(shutil.make_archive(os.path.join(T, 'jre-zip'), 'zip', jre))
pesos = os.path.join(pasta, 'assets', 'silero_v5_16k.bin')
linhas = ['JRE reduzida (jlink java.base): %.1f MB instalada, %.1f MB em zip' % (tam / 2**20, zipado / 2**20),
          'classes do motor: %d KB; pesos do Silero: %.1f MB' % (os.path.getsize(jar) // 1024, os.path.getsize(pesos) / 2**20)]
t0 = time.time()
p = subprocess.Popen([os.path.join(jre, 'bin', 'java'), '-Xmx256m', '-XX:+UseSerialGC', '-cp', jar, 'MotorProva', pesos, wav] + legendas, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
pico = 0; h = psutil.Process(p.pid)
while p.poll() is None:
    try: m = h.memory_info(); pico = max(pico, getattr(m, 'peak_wset', m.rss))
    except psutil.Error: pass
    time.sleep(0.05)
saida = p.stdout.read()
linhas += saida.strip().splitlines() + ['memória de pico do processo (inclui o áudio de %d min lido inteiro, %d MB): %d MB' % (DUR // 60, len(buf) // 2**20, pico // 2**20), 'total: %.1f s' % (time.time() - t0)]
res = {l.split()[0]: dict(x.split('=') for x in l.split()[1:]) for l in saida.splitlines() if ' kind=' in l}
def perto(n, alvo): return n in res and res[n]['kind'] == '0' and abs(int(res[n]['atraso']) - alvo) <= 250
provas = [('legenda 3 s atrasada: corrige -3 s', perto('atrasada-3s.srt', -3000)), ('legenda 2 s adiantada: corrige +2 s', perto('adiantada-2s.srt', 2000)),
          ('legenda certa: não mexe', res.get('certa.srt', {}).get('kind') == '1'), ('legenda de outro filme: recusa', res.get('outro-filme.srt', {}).get('kind') == '2')]
linhas += [('OK    ' if ok else 'FALHA ') + n for n, ok in provas]
open(os.path.join(OUT, 'motor.txt'), 'w', encoding='utf-8').write('\n'.join(linhas) + '\n')
for l in linhas: print(('::error::' if l.startswith('FALHA') else '::notice::') + l)
sys.exit(0 if all(ok for _, ok in provas) else 1)
