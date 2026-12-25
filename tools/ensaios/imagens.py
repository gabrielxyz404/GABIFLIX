# (só leitura) que fotos maiores há para os destaques de hoje, e que nitidez têm de facto
import json,urllib.request,urllib.parse,cv2,numpy as np
UA={'User-Agent':'Mozilla/5.0','Accept':'image/webp,*/*'}
def g(u,t=25):
    try: return urllib.request.urlopen(urllib.request.Request(u,headers=UA),timeout=t).read()
    except Exception as e: return str(e)[:60]
def img(u):
    b=g(u)
    if isinstance(b,str): return b
    a=cv2.imdecode(np.frombuffer(b,np.uint8),1)
    if a is None: return 'sem imagem'
    # detalhe real: energia de alta frequência depois de pôr todas à mesma altura
    k=cv2.cvtColor(cv2.resize(a,(1920,int(1920*a.shape[0]/a.shape[1])),interpolation=cv2.INTER_CUBIC),cv2.COLOR_BGR2GRAY)
    return f"{a.shape[1]}x{a.shape[0]} {len(b)//1024}KB detalhe={cv2.Laplacian(k,cv2.CV_64F).var():.0f}"
D=json.load(open('data/destaques.json')); out=[]
for s,m in D.items():
    i=m['id']; out.append(f"== {s} {m['name']} {i}"); b=m.get('background','')
    for z in ('s1440','s1920','s2560','s3840','original'):
        out.append(f"jw {z}: "+img(b.replace('s1440',z)+'.webp'))
    out.append("mh large: "+img(f"https://images.metahub.space/background/large/{i}/img"))
    c=g("https://v3-cinemeta.strem.io/meta/%s/%s.json"%(m['type'],i)); 
    q=g("https://tmdb.elfhosted.com/"+urllib.parse.quote(json.dumps({"language":"pt-PT"}))+"/meta/%s/%s.json"%(m['type'],i))
    try: j=json.loads(q)['meta']; out.append('tmdb addon bg: '+str(j.get('background'))+' poster: '+str(j.get('poster'))[:120])
    except Exception as e: out.append('tmdb addon: '+str(q)[:120]); j={}
    t=j.get('background') or ''
    if 'image.tmdb.org' in t:
        n=t.rsplit('/',1)[1]
        for z in ('w1280','original','w1920_and_h1080_bestv2','w1000_and_h1500_face','w600_and_h900_face'): out.append(f"tmdb {z}: "+img(f"https://image.tmdb.org/t/p/{z}/{n}"))
open('saida.txt','w').write('\n'.join(out)+'\n'); print('\n'.join(out))
