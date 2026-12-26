import json
c=json.load(open('data/fotos-cache.json')); L=[]
import glob
nm={}
for f in glob.glob('data/*-filas.json')+glob.glob('data/disney-*.json')+glob.glob('data/cine-*.json')+glob.glob('data/*-movie.json')+glob.glob('data/*-series.json'):
    j=json.load(open(f))
    if not isinstance(j,dict): continue
    for m in ([j.get('destaque')] if j.get('destaque') else [])+[x for y in j.get('filas',[]) for x in y['metas']]+j.get('metas',[]): nm[m['id']]=m['name']
q=sorted(((v['q'][2],v['q'][3],v['q'][0],v['q'][1],v['q'][4],nm.get(k,k),v['hl'].split('/')[2][:12],v.get('fr',0)) for k,v in c.items() if 'q' in v))
print('::notice::A total %d; <40 %d <100 %d <200 %d; larg %s; 4K %d; KB medio %d%%0A'%(len(q),sum(x[0]<40 for x in q),sum(x[0]<100 for x in q),sum(x[0]<200 for x in q),{w:sum(x[2]==w for x in q) for w in sorted({x[2] for x in q})},sum(x[3]>1400 for x in q),sum(x[4] for x in q)/len(q))+' | '.join('%s %s %sx%s n%s %s'%(x[5][:24],x[0],x[2],x[3],x[1],x[6]) for x in q[:62]))
for n in ('Top Gun: Maverick','Dune - Duna','Verity','O Padrinho'): print('::notice::B '+str([x for x in q if x[5].startswith(n)]))
