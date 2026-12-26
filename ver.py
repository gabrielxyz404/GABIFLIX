import json,gzip
d=json.load(open('data/pesquisa-nomes.json')); 
b=lambda s: s.replace('%','%25').replace('\n','%0A')
print('::notice::2 '+b('gz %d\n'%(len(gzip.compress(open('data/pesquisa-nomes.json','rb').read()))//1024)+'\n'.join(k+' '+d['n'].get(k,'-') for k in ['tt6320628','tt0145487','tt6468322','tt0944947','tt0903747','tt0099785','tt0468569'])))
q=['spider man','star wars','batman','harry potter','james bond','iron man','fast','shrek','toy story','lord of the rings','avengers','x men','money heist','snow white','ice age','smurfs','asterix']
o=[]
for x in q:
    for g in d['g']:
        if x in g[0][0] or x in g[0][:3]: o.append('%s :: %s :: %d'%(x,' , '.join(g[0])+' || '+', '.join(g[1]),len(g[2])))
print('::notice::3 '+b('\n'.join(o)[:3800]))
print('::notice::4 '+b('\n'.join(', '.join(g[0][:7])+' || '+', '.join(g[1][:4])+' #%d'%len(g[2]) for g in d['g'][:55])[:3900]))
print('::notice::5 '+b('\n'.join(', '.join(g[0][:7])+' || '+', '.join(g[1][:4])+' #%d'%len(g[2]) for g in d['g'][300:2000:25])[:3900]))
s=sorted((g for g in d['g']),key=lambda g:len(min(g[0],key=len)))
print('::notice::6 '+b('\n'.join(', '.join(g[0][:7])+' || '+', '.join(g[1][:4])+' #%d'%len(g[2]) for g in s[:70])[:3900]))
