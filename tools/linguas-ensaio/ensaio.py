#!/usr/bin/env python3
# Ensaio: sinopse/nome localizados. Fontes públicas sem chave. Uso: ensaio.py <pasta_saida>
import json, sys, time, urllib.request, urllib.parse, concurrent.futures as cf
OUT = sys.argv[1]
T = [('movie','tt0133093','The Matrix'),('movie','tt0111161','The Shawshank Redemption'),('movie','tt1375666','Inception'),('movie','tt0468569','The Dark Knight'),
('movie','tt0110912','Pulp Fiction'),('movie','tt0816692','Interstellar'),('movie','tt0245429','Spirited Away'),('movie','tt0317248','City of God'),
('movie','tt6751668','Parasite'),('movie','tt1160419','Dune'),('movie','tt15398776','Oppenheimer'),('movie','tt1517268','Barbie'),
('movie','tt4154796','Avengers: Endgame'),('movie','tt0109830','Forrest Gump'),('movie','tt0114709','Toy Story'),('movie','tt2380307','Coco'),
('movie','tt0137523','Fight Club'),('movie','tt0120737','The Lord of the Rings: The Fellowship of the Ring'),('movie','tt0167260','The Lord of the Rings: The Return of the King'),('movie','tt8097030','Turning Red'),
('series','tt0168366','Pokemon'),('series','tt0903747','Breaking Bad'),('series','tt0944947','Game of Thrones'),('series','tt4574334','Stranger Things'),
('series','tt0386676','The Office'),('series','tt2861424','Rick and Morty'),('series','tt11126994','Arcane'),('series','tt0388629','One Piece'),
('series','tt2560140','Attack on Titan'),('series','tt5071412','Ozark')]
LG = {'es':'es-ES','fr':'fr-FR','de':'de-DE','en':'en-US'}
def get(u, data=None, hdr=None):
    t=time.time()
    try:
        rq=urllib.request.Request(u, data=data, headers=dict({'user-agent':'Mozilla/5.0'}, **(hdr or {})))
        b=urllib.request.urlopen(rq, timeout=40).read()
        return json.loads(b), round(time.time()-t,2), None
    except Exception as e:
        return None, round(time.time()-t,2), str(e)[:120]
def cine(ty, tt): return get(f'https://v3-cinemeta.strem.io/meta/{ty}/{tt}.json')
TM_BASES = {
 'baby': 'https://94c8cb9f702d-tmdb-addon.baby-beamup.club',
 'elf': 'https://tmdb.elfhosted.com',
 'stremio': 'https://tmdb-addon.strem.io',
}
def tm_url(base, form, lg, ty, tt):
    cfg = json.dumps({'language':LG[lg]}, separators=(',',':')) if form=='json' else f'language={LG[lg]}'
    return f'{base}/{urllib.parse.quote(cfg, safe="=")}/meta/{ty}/{tt}.json'
JW='https://apis.justwatch.com/graphql'
Q='''query S($c: Country!, $l: Language!, $q: String!){ popularTitles(country:$c, first:5, filter:{searchQuery:$q}){ edges{ node{ objectType content(country:$c, language:$l){ title originalTitle shortDescription externalIds{imdbId} } } } } }'''
def jw(c, l, name, tt):
    time.sleep(0.6)
    for _ in range(4):
        d,t,e = get(JW, json.dumps({'query':Q,'variables':{'c':c,'l':l,'q':name}}).encode(), {'content-type':'application/json'})
        if e and '429' in e: time.sleep(6); continue
        break
    if e or not d: return None,t,e or 'vazio'
    if d.get('errors'): return None,t,json.dumps(d['errors'])[:150]
    for x in d['data']['popularTitles']['edges']:
        ct=x['node']['content']
        if (ct.get('externalIds') or {}).get('imdbId')==tt: return ct,t,None
    return None,t,'nao encontrado'
res={'probe':{}, 'rows':[]}
# sonda de formas de URL do addon TMDB com 1 título
for b,u in TM_BASES.items():
    for f in ('json','kv'):
        d,t,e=get(tm_url(u,f,'es','movie','tt0133093'))
        m=(d or {}).get('meta') or {}
        res['probe'][f'{b}-{f}']={'t':t,'err':e,'name':m.get('name'),'desc':(m.get('description') or '')[:80]}
print(json.dumps(res['probe'],ensure_ascii=False,indent=1))
good=None
for k,v in res['probe'].items():
    if v['desc'] and not v['err']: good=k; break
def work(it):
    ty,tt,nm=it; r={'tt':tt,'name':nm,'ty':ty}
    d,t,e=cine(ty,tt); m=(d or {}).get('meta') or {}
    r['cine']={'t':t,'err':e,'name':m.get('name'),'desc':m.get('description'),'eps':len(m.get('videos') or [])}
    if good:
        b,f=good.split('-')
        for lg in LG:
            d,t,e=get(tm_url(TM_BASES[b],f,lg,ty,tt)); m=(d or {}).get('meta') or {}
            vs=m.get('videos') or []
            r['tmdb_'+lg]={'t':t,'err':e,'name':m.get('name'),'desc':m.get('description'),'eps':len(vs),'ep1':(vs[0].get('overview') or vs[0].get('description') or '')[:100] if vs else None,'ep1name':(vs[0].get('name') or vs[0].get('title')) if vs else None}
    for lg,c in (('es','ES'),('fr','FR'),('de','DE'),('en','GB')):
        ct,t,e=jw(c,lg,nm,tt)
        r['jw_'+lg]={'t':t,'err':e,'name':(ct or {}).get('title'),'desc':(ct or {}).get('shortDescription')}
    return r
with cf.ThreadPoolExecutor(2) as ex: res['rows']=list(ex.map(work,T))
json.dump(res,open(OUT+'/bruto.json','w'),ensure_ascii=False)
# resumo
def stat(k):
    n=ok=0; ts=[]; same=0
    for r in res['rows']:
        x=r.get(k)
        if x is None: continue
        n+=1
        if x.get('desc'): ok+=1
        ts.append(x['t'])
        if x.get('desc') and r['cine'].get('desc') and x['desc'].strip()==r['cine']['desc'].strip(): same+=1
    return f'{k}: com sinopse {ok}/{n}, tempo medio {sum(ts)/max(1,len(ts)):.2f}s, igual ao ingles do Cinemeta {same}'
with open(OUT+'/resumo.txt','w') as f:
    f.write('probe: '+json.dumps(res['probe'],ensure_ascii=False)+'\n')
    for k in ['cine']+['tmdb_'+l for l in LG]+['jw_'+l for l in LG]: f.write(stat(k)+'\n')
    f.write('\nexemplos (Pokemon, Matrix, Arcane)\n')
    for r in res['rows']:
        if r['tt'] in ('tt0168366','tt0133093','tt11126994'):
            for k,v in r.items():
                if isinstance(v,dict): f.write(f"{r['tt']} {k} nome={v.get('name')} err={v.get('err')} desc={(v.get('desc') or '')[:110]!r} eps={v.get('eps')} ep1={v.get('ep1name')}|{v.get('ep1')}\n")
print(open(OUT+'/resumo.txt').read())
