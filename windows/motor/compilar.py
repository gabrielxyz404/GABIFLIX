"""Compila o motor de legendas do Windows: as classes do Android que ele usa, tal como estão, mais os substitutos desta pasta. Uso: python compilar.py <pasta de saída> (javac e jar no PATH)"""
import glob, os, re, shutil, subprocess, sys
AQUI = os.path.dirname(os.path.abspath(__file__)); OUT = os.path.abspath(sys.argv[1])
APP = os.path.join(AQUI, '..', '..', 'android', 'app', 'src', 'main', 'java', 'io', 'github', 'gabrielxyz404', 'gabiflix')
CLASSES = '''AudioSyncAuto AudioSyncCore AutoSync SubtitleSync SubtitleAddons SubtitleAlign SubtitleText SubtitlePre LinkCache EmbeddedSubs HttpFetch SourceVersion SourceSwap OutroVideo SourceProbe HeaderDuration
SourceResolver AiSubs IntroFinder IntroStore NextPrep EpisodeFlow TradutorRegras SubTranslate TrackMemory TradutorFlow TradutorModelo TradutorService NativeBergamot'''.split()
src = os.path.join(OUT, 'src'); shutil.rmtree(OUT, ignore_errors=True); os.makedirs(src)
for c in CLASSES: shutil.copy(os.path.join(APP, c + '.java'), src)
# no Windows o renameTo não substitui um ficheiro que já existe (no Android sim)
for f, a, b in [('IntroStore', 'tmp.renameTo(f);', 'f.delete(); tmp.renameTo(f);'), ('TradutorService', 'if (!pt.renameTo(pf)) return;', 'pf.delete(); if (!pt.renameTo(pf)) return;')]:
    p = os.path.join(src, f + '.java'); s = open(p, encoding='utf-8').read()
    if s.count(a) != 1: sys.exit(f + '.java mudou: rever compilar.py')
    open(p, 'w', encoding='utf-8').write(s.replace(a, b))
fontes = glob.glob(src + '/*.java') + glob.glob(APP + '/audiosync/*.java') + [f for f in glob.glob(AQUI + '/**/*.java', recursive=True)]
r = subprocess.run(['javac', '-encoding', 'utf-8', '-nowarn', '--release', '21', '-d', os.path.join(OUT, 'classes')] + fontes, capture_output=True, text=True, encoding='utf-8', errors='replace')
if r.returncode: print(r.stderr[-6000:]); sys.exit('o motor não compila')
subprocess.run(['jar', '--create', '--file', os.path.join(OUT, 'motor.jar'), '-C', os.path.join(OUT, 'classes'), '.'], check=True)
print('motor.jar: %d KB' % (os.path.getsize(os.path.join(OUT, 'motor.jar')) // 1024))
