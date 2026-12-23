"""Quantos títulos novos têm vídeo de apresentação oficial na API pública da Apple (iTunes Search, sem chave). Só escreve contagens e nomes de títulos."""
import json, urllib.request, urllib.parse, time, unicodedata, re, sys
def n(s): return re.sub(r'[^a-z0-9]', '', unicodedata.normalize('NFD', s or '').encode('ascii', 'ignore').decode().lower())
S = ['netflix', 'prime', 'disney', 'hbo', 'appletv', 'paramount']; tot = {'movie': [0, 0], 'series': [0, 0]}; out = []
for s in S:
    d = json.load(open('data/%s-filas.json' % s)); seen = set()
    ms = [m for f in d['filas'] if f['id'] in ('novos', 'estreias') for m in f['metas']]
    for m in ms:
        if m['id'] in seen or len(seen) >= 10: continue
        seen.add(m['id']); t = m['type']; nm = m.get('en') or m['name']; yr = str(m.get('releaseInfo') or '')[:4]; hit = ''; err = ''
        for c in ('us', 'gb'):
            q = urllib.parse.urlencode({'term': nm, 'country': c, 'limit': 15, 'media': 'movie' if t == 'movie' else 'tvShow'})
            try:
                time.sleep(3.2)
                r = json.load(urllib.request.urlopen(urllib.request.Request('https://itunes.apple.com/search?' + q, headers={'User-Agent': 'Mozilla/5.0'}), timeout=20))
            except Exception as e: err = str(e)[:60]; continue
            for x in r.get('results', []):
                a = x.get('trackName') if t == 'movie' else x.get('artistName') or x.get('collectionName')
                if n(a) in (n(nm), n(m['name'])) and x.get('previewUrl') and (t == 'series' or abs(int((x.get('releaseDate') or '0')[:4]) - int(yr or 0)) <= 1): hit = c; break
            if hit: break
        tot[t][0] += 1; tot[t][1] += bool(hit); out.append('%s | %s | %s | %s | %s' % (s, t, nm, yr, hit or err or '-'))
print('\n'.join(out)); print('filmes com vídeo: %d de %d' % (tot['movie'][1], tot['movie'][0])); print('séries com vídeo: %d de %d' % (tot['series'][1], tot['series'][0]))
