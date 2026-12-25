import json,urllib.request,urllib.parse,cv2,numpy as np,sys
sys.path.insert(0,'tools/ensaios'); from foco import caras,janela,J
UA={'User-Agent':'Mozilla/5.0','Accept':'image/avif,image/webp,*/*'}
urllib.request.urlretrieve('https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx','y.onnx')
def g(u,t=25):
    try: return urllib.request.urlopen(urllib.request.Request(u,headers=UA),timeout=t).read()
    except Exception as e: return str(e)[:40]
def img(u,cara=True):
    b=g(u)
    if isinstance(b,str): return b
    a=cv2.imdecode(np.frombuffer(b,np.uint8),1)
    if a is None: return 'nao abre %d %s'%(len(b),b[:12])
    k=cv2.cvtColor(cv2.resize(a,(1920,int(1920*a.shape[0]/a.shape[1])),interpolation=cv2.INTER_AREA if a.shape[1]>1920 else cv2.INTER_CUBIC),cv2.COLOR_BGR2GRAY)
    t=f"{a.shape[1]}x{a.shape[0]} {len(b)//1024}KB d={cv2.Laplacian(k,cv2.CV_64F).var():.0f}"
    if cara: fs=caras(a,'y.onnx'); s,x=janela(fs,J*(16/9)/(a.shape[1]/a.shape[0])); t+=f" caras={[(round(float(c[0]),2),round(float(c[1]),2),round(float(c[2]),2)) for c in fs][:5]} jan={s:.2f}@{x:.2f}"
    return t
D=json.load(open('data/destaques.json')); out=[]; prim=True
for s,m in D.items():
    i=m['id']; out.append(f"== {s} {m['name']} {i}"); b=m.get('background','')
    out.append("jw: "+img(b.replace('s1440','s1920')+'.webp')); out.append("mh: "+img(f"https://images.metahub.space/background/large/{i}/img"))
    j=json.loads(g("https://tmdb.elfhosted.com/"+urllib.parse.quote(json.dumps({"language":"pt-PT"}))+"/meta/%s/%s.json"%(m['type'],i)))['meta']; n=j['background'].rsplit('/',1)[1]
    out.append("tmdb: "+img(f"https://image.tmdb.org/t/p/original/{n}"))
    if prim or s in('hbo','prime'):
        prim=False
        for z in ('w1920','w2560','h1440','h1080','w2560_and_h1440_bestv2','w2560_and_h1440_multi_faces','w3840_and_h2160_multi_faces','w1920_and_h1080_multi_faces','w1440_and_h2160_bestv2','w1440_and_h2160_multi_faces','w1200_and_h1800_bestv2','w1000_and_h1500_bestv2'): out.append(f"  {z}: "+img(f"https://image.tmdb.org/t/p/{z}/{n}",False))
        for e in ('.webp','.avif'): out.append(f"  original{e}: "+img(f"https://image.tmdb.org/t/p/original/{n.replace('.jpg',e)}",False))
open('saida.txt','w').write('\n'.join(out)+'\n')
