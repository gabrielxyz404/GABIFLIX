import json,sys,importlib; sys.path.insert(0,'tools'); B=importlib.import_module('build-sugestoes'); C=list(json.load(open('data/sugestoes-cache.json')).values()); n=len(C)
k=[c for c in C if c.get('cz')]; g=[c for c in k if c.get('bg')]
q=lambda v:[sorted(v)[int(len(v)*p)] for p in (.05,.1,.25,.5,.75)] if v else v
print('total',n,'cartaz',len(k),'larga',len(g),'| std',q([c['std'] for c in k]),'det',q([c['det'] for c in k]),'kb>900',sum(c['kb']>900 for c in k),'prop',sum(not 1.4<=c['prop']<=1.56 for c in k),'| bd',q([c['bd'] for c in g]),'ws',q([c['ws'] for c in g]))
for a in ((5,60,45,-.12),(9,60,45,-.12),(5,60,60,-.02),(5,60,45,-.05),(5,60,45,-.3),(0,40,30,-9)): print(a,sum(B.passa(c,*a) for c in C))
