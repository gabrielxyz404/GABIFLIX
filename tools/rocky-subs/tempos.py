import json, re, sys, gzip, io, urllib.request
BASE="https://opensubtitles-v3.strem.io"
def get(u):
    r=urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":"Mozilla/5.0"}),timeout=60); b=r.read()
    if b[:2]==b'\x1f\x8b': b=gzip.decompress(b)
    return b
out={}
for imdb in sys.argv[1:]:
    its=json.loads(get(f"{BASE}/subtitles/movie/{imdb}.json"))["subtitles"]
    for it in its:
        if it.get("lang") not in ("por","pob","eng"): continue
        try: raw=get(it["url"])
        except Exception as e: continue
        for enc in ("utf-8","cp1252","latin-1"):
            try: s=raw.decode(enc); break
            except: pass
        cues=[]
        for m in re.finditer(r'(\d+):(\d+):(\d+)[,.](\d+)\s*-->\s*(\d+):(\d+):(\d+)[,.](\d+)',s):
            a=[int(x) for x in m.groups()]
            cues.append([a[0]*3600+a[1]*60+a[2]+a[3]/1000, a[4]*3600+a[5]*60+a[6]+a[7]/1000])
        key=f"{imdb}|{it.get('lang')}|{it.get('id')}|{it.get('m')}|{it.get('fpsMilli','')}|{(it.get('movieReleaseName') or it.get('subtitleFileName') or '')[:70]}"
        out[key]=cues
        print("LEG",key,len(cues),cues[-1][0] if cues else 0,flush=True)
json.dump(out,open("tempos.json","w"))
