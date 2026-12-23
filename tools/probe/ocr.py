import urllib.request, zipfile, io, re, zlib, collections
B = 'https://dl.google.com/dl/android/maven2/'
seen = {}
def get(u): return urllib.request.urlopen(u, timeout=120).read()
def walk(g, a, v, out):
    if (g, a) in seen or not g.startswith(('com.google', 'androidx.camera', 'cz.')): return
    seen[(g, a)] = v
    base = B + g.replace('.', '/') + '/' + a + '/' + v + '/' + a + '-' + v
    try: pom = get(base + '.pom').decode()
    except Exception as e: print('sem pom', g, a, v, e); return
    for ext in ('.aar', '.jar'):
        try: z = zipfile.ZipFile(io.BytesIO(get(base + ext))); break
        except Exception: z = None
    if z:
        t = collections.Counter()
        for i in z.infolist():
            m = re.match(r'jni/([^/]+)/', i.filename)
            k = m.group(1) if m else 'assets' if i.filename.startswith('assets/') else 'classes' if i.filename.endswith(('classes.jar', '.class')) else None
            if k: t[k] += i.compress_size
        out.append((a, v, dict(t)))
    for d in re.findall(r'<dependency>(.*?)</dependency>', pom, re.S):
        f = lambda n: (re.search('<%s>(.*?)</%s>' % (n, n), d) or [None, ''])[1]
        if f('scope') in ('test', 'provided') or f('artifactId') == '': continue
        walk(f('groupId'), f('artifactId'), f('version').strip('[]').split(',')[0], out)
for name, g, a, v in [
    ('mlkit-dentro-do-apk', 'com.google.mlkit', 'text-recognition', '16.0.1'),
    ('mlkit-pelo-play-services', 'com.google.android.gms', 'play-services-mlkit-text-recognition', '19.0.1'),
    ('camerax', 'androidx.camera', 'camera-camera2', '1.3.4'), ('camerax-view', 'androidx.camera', 'camera-view', '1.3.4'),
    ('tesseract4android', 'cz.adaptech.tesseract4android', 'tesseract4android', '4.7.0')]:
    seen.clear(); out = []
    walk(g, a, v, out)
    tot = collections.Counter()
    for _, _, t in out: tot.update(t)
    print('==', name, {k: round(n / 1024) for k, n in tot.items()}, 'KB comprimido')
    for o in out:
        if sum(o[2].values()) > 20000: print('   ', o[0], o[1], {k: round(n / 1024) for k, n in o[2].items()})
for l in ('por', 'eng'):
    d = get('https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/%s.traineddata' % l)
    print('traineddata', l, round(len(zlib.compress(d)) / 1024), 'KB comprimido')
