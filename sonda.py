import json,sys,urllib.request,cv2,numpy as np,random,concurrent.futures as C
sys.path.insert(0,'tools'); import importlib; F=importlib.import_module('fotos-destaque')
def d(u):
    try: b=F.pede(u); a=cv2.imdecode(np.frombuffer(b,np.uint8),1); return f'{a.shape[1]}x{a.shape[0]} {len(b)//1024}K'
    except Exception as e: return str(e)[:20]
L=json.load(open('data/sugestoes-cache.json')); r=random.Random(3)
O=[]
t=[v['bg'].rsplit('/',1)[1] for v in L.values() if v.get('bg') and 'tmdb' in v['bg']]
for n in r.sample(t,9): O.append(n[:9]+' '+' | '.join(s+' '+d(f'https://image.tmdb.org/t/p/{s}/{n}') for s in('w1280','w1920','w2560','original')))
c=[v['cz'].rsplit('/',1)[1] for v in L.values() if v.get('cz')]
for n in r.sample(c,6): O.append('P '+n[:9]+' '+' | '.join(s+' '+d(f'https://image.tmdb.org/t/p/{s}/{n}') for s in('w1280','w1600','w1920','original')))
D=json.load(open('data/netflix-movie.json'))['metas']
for m in r.sample([x for x in D[:300] if 'justwatch' in x.get('background','')] or [{'id':'tt0111161','background':'https://images.justwatch.com/backdrop/319970131/s1440/img'}]*6,6):
    b='/'.join(m['background'].split('/')[:5]); O.append('J '+' | '.join(s+' '+d(b+'/'+s+'/img.webp') for s in('s1440','s1920','s2560','s3840'))+' | MH '+' '.join(s+' '+d(f"https://images.metahub.space/background/{s}/{m['id']}/img") for s in('medium','large')))
print('::notice::1 '+'%0A'.join(O).replace('\n',' '))
# estado de hoje: o que cada página larga mostra (primeiros 6 de cada lista), medido
import glob,os
al={}
for f in sorted(glob.glob('data/*.json')):
    n=os.path.basename(f)[:-5]
    if not (n.endswith(('-movie','-series','-filas')) or n in('disney-marvel','disney-natgeo','disney-pixar','disney-disney','disney-starwars','cine-cinemas')): continue
    j=json.load(open(f)); ms=([j.get('destaque')]+(j['filas'][0]['metas'] if j.get('filas') else []))[:6] if n.endswith('-filas') else j.get('metas',[])[:6]
    for m in ms:
        if m: al.setdefault(m['id'],(n,m))
def um(x):
    n,m=x; u=m.get('background') or f"https://images.metahub.space/background/medium/{m['id']}/img"
    try:
        a=cv2.imdecode(np.frombuffer(F.pede(u),np.uint8),1); h,w=a.shape[:2]; g=cv2.cvtColor(cv2.resize(a,(1920,round(1920*h/w)),interpolation=cv2.INTER_CUBIC),cv2.COLOR_BGR2GRAY); return n,m['name'],w,round(float(cv2.Laplacian(g,cv2.CV_64F).var()))
    except Exception as e: return n,m['name'],0,-1
with C.ThreadPoolExecutor(12) as p: R=list(p.map(um,al.values()))
R.sort(key=lambda x:x[3]); ds=[x[3] for x in R]
print('::notice::2 total %d, sem foto %d, <45 %d, <100 %d, <200 %d; larguras %s%%0A'%(len(R),sum(x<0 for x in ds),sum(0<=x<45 for x in ds),sum(0<=x<100 for x in ds),sum(0<=x<200 for x in ds),{k:sum(x[2]==k for x in R) for k in sorted({x[2] for x in R})})+' | '.join(f'{a} {b[:22]} {w} {q}' for a,b,w,q in R[:75]))
