import json,glob,importlib,sys,os,statistics as S,collections,urllib.parse,concurrent.futures as C
sys.path.insert(0,'tools'); F=importlib.import_module('fotos-destaque'); import cv2,numpy as np
ms={}
for f in sorted(glob.glob('data/*-filas.json')):
    for r in json.load(open(f)).get('filas',[])[:6]:
        for m in (r.get('metas') or [])[:8]:
            if m.get('id','').startswith('tt') and m.get('poster'): ms.setdefault(m['id'],m)
ms=list(ms.values())[:160]
def med(u):
    try: b=F.pede(u); a=cv2.imdecode(np.frombuffer(b,np.uint8),0)
    except Exception as e: return None
    if a is None: return None
    h,w=a.shape; g=cv2.resize(a,(1080,round(1080*h/w)),interpolation=cv2.INTER_AREA if w>1080 else cv2.INTER_CUBIC)
    return w,h,len(b)//1024,round(cv2.Laplacian(g,cv2.CV_64F).var())
def um(m):
    p=m['poster']; o={}
    if 'justwatch.com/poster/' in p:
        b='/'.join(p.split('/')[:5])
        for s in ('s718','s1080','s1440'): o['jw-'+s]=med(f'{b}/{s}/img.webp')
    o['mh']=med(f"https://images.metahub.space/poster/large/{m['id']}/img")
    try:
        j=json.loads(F.pede('https://tmdb.elfhosted.com/'+urllib.parse.quote('{"language":"pt-PT"}')+f"/meta/{m['type']}/{m['id']}.json"))['meta'].get('poster') or ''
        if 'image.tmdb.org/t/p/' in j:
            for s in ('w1280','original'): o['tm-'+s]=med(f"https://image.tmdb.org/t/p/{s}/"+j.rsplit('/',1)[1])
    except Exception: pass
    return m['name'],o
R=list(C.ThreadPoolExecutor(5).map(um,ms)); print(len(ms),'titulos')
for k in ('jw-s718','jw-s1080','jw-s1440','mh','tm-w1280','tm-original'):
    v=[o[k] for _,o in R if o.get(k)]
    if v: print(k,len(v),'larg',sorted(x[0] for x in v)[len(v)//10],S.median(x[0] for x in v),'kb',S.median(x[2] for x in v),'det p10/med',sorted(x[3] for x in v)[len(v)//10],S.median(x[3] for x in v),'prop',S.median(round(x[1]/x[0],2) for x in v))
print('com alguma >=1000 px:',sum(any(x and x[0]>=1000 for x in o.values()) for _,o in R))
