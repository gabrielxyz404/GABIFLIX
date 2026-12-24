#!/usr/bin/env python3
"""Prova de publica/PROVENIENCIA.md: compara o repositório com o Stremio (ficheiros iguais, sequências de símbolos, caminhos SVG, regras CSS, textos).
Uso: proveniencia.py <histórico completo do projecto> <pasta com os clones stremio-web, stremio-icons, stremio-translations> <pasta com `git archive 9c92ce0a5` extraído>
Corre-se à mão, na raiz do repositório; não vai para nenhuma app."""
import subprocess, re, sys, os, json, glob, collections
WT = os.getcwd()
H, UP, BASE = sys.argv[1:4]
OB = BASE + '/9f991f0e5de35babe83e7d632d2521e8a22855cb'
OLD = BASE

# ---- ficheiros iguais byte a byte
def git(d,*a): return subprocess.run(['git','-C',d]+list(a),capture_output=True).stdout.decode('utf-8','replace')
ROOT='9c92ce0a5f7422e8e3a58e9475537872fa7924f8'
# 1. blobs
up={}
for r in ('stremio-web','stremio-icons','stremio-translations'):
    for l in git(UP+'/'+r,'rev-list','--all','--objects').splitlines():
        p=l.split(' ',1)
        if len(p)==2 and p[1]: up.setdefault(p[0],r+':'+p[1])
base={}
for l in git(H,'ls-tree','-r',ROOT).splitlines():
    meta,path=l.split('\t',1); base[meta.split()[2]]=path
emptyblob='e69de29bb2d1d6434b8b29ae775ad8c2e48c5391'
cur=[]
for l in git(WT,'ls-tree','-r','HEAD').splitlines():
    meta,path=l.split('\t',1)
    if path.startswith('data/'): continue
    cur.append((path,meta.split()[2]))
print('## ficheiros actuais (sem data/):',len(cur))
for p,s in cur:
    if s!=emptyblob and (s in up or s in base): print('IGUAL',p,'| upstream',up.get(s,'-'),'| base',base.get(s,'-'))

# ---- código, ícones, CSS
ls=subprocess.run(['git','-C',WT,'ls-files'],capture_output=True,text=True).stdout.split('\n')
SKIP=('data/','tools/','privado/','.github/','mac/tests','windows/Testes','android/app/src/test','LICENSE')
EXT=('.js','.css','.java','.swift','.cs','.html','.xml','.json','.svg','.mjs','.webmanifest')
cur=[p for p in ls if p.endswith(EXT) and not p.startswith(SKIP)]
def rd(p): return open(p,encoding='utf-8',errors='replace').read()
# corpo upstream: código actual do Stremio (web+icons) e o pacote compilado que o projecto trazia
upf=[]
for d in (UP+'/stremio-web/src',UP+'/stremio-icons/icons',OB+'/scripts',OB+'/styles'):
    for r,_,f in os.walk(d):
        upf+= [os.path.join(r,n) for n in f if n.endswith(('.js','.jsx','.ts','.tsx','.less','.css','.svg','.html'))]
upf+=[OLD+'/index.html',OLD+'/service-worker.js',OLD+'/manifest.json']
TOK=re.compile(r'[A-Za-z_$][\w$]*|\d+(?:\.\d+)?|[^\sA-Za-z_$0-9]')
COM=re.compile(r'/\*.*?\*/|(?<![:\\"\'])//[^\n]*',re.S)
def toks(s): return TOK.findall(COM.sub(' ',s))
K=25
upk=set(); upd={}
for f in upf:
    s=rd(f); t=toks(s)
    for i in range(len(t)-K+1): upk.add(hash(tuple(t[i:i+K])))
print('## corpo upstream:',len(upf),'ficheiros,',len(upk),'sequências de',K,'símbolos')
print('## JS/CSS/Java/...: sequências de 25 símbolos iguais (ficheiro, símbolos, cobertos, %)')
res=[]
for p in cur:
    s=rd(WT+'/'+p); t=toks(s); cov=bytearray(len(t)); ex=[]
    for i in range(len(t)-K+1):
        if hash(tuple(t[i:i+K])) in upk:
            if not cov[i]: ex.append(' '.join(t[i:i+K])[:150])
            for j in range(i,i+K): cov[j]=1
    n=sum(cov)
    if n: res.append((n,p,len(t),ex))
for n,p,tot,ex in sorted(res,reverse=True)[:25]: print(f'{p} {tot} {n} {100*n/tot:.1f}%  | {ex[0]}')
print('ficheiros vistos',len(cur),'com coincidências',len(res))
# caminhos SVG
PATH=re.compile(r'[Mm]\s*-?[\d.]+[\s,]*-?[\d.]+[MmLlHhVvCcSsQqTtAaZz\d\s.,\-]{30,}')
def norm(x): return re.sub(r'[\s,]+','',x)
upp=''.join(norm(rd(f))+'|' for f in upf)
print('## caminhos SVG (ficheiro, total, iguais a um do Stremio)')
tot=0; hit=[]
for p in cur+[x for x in ls if x.startswith('ui/img')]:
    for m in PATH.findall(rd(WT+'/'+p)):
        tot+=1
        if norm(m) in upp: hit.append((p,m[:120]))
print('caminhos',tot,'iguais',len(hit))
for h in hit: print(' ',h)
# CSS por regra
def rules(css):
    css=re.sub(r'/\*.*?\*/',' ',css,flags=re.S); out=[]
    for m in re.finditer(r'([^{}]+)\{([^{}]*)\}',css):
        d=[]
        for x in m.group(2).split(';'):
            if ':' in x:
                a,b=x.split(':',1); b=re.sub(r'\s+','',b.lower()); b=re.sub(r'(?<![\d])0\.','.',b); d.append(a.strip().lower()+':'+b)
        out.append((m.group(1).strip(),frozenset(d)))
    return out
old=rules(rd(OB+'/styles/main.css'))
olds=collections.defaultdict(list)
for sel,d in old:
    if len(d)>=4: olds[d].append(sel)
for f in upf:
    if f.endswith('.less'):
        for sel,d in rules(rd(f)):
            if len(d)>=4: olds[d].append(sel)
print('## regras CSS com 4+ declarações exactamente iguais às do Stremio')
T=0; per=collections.Counter(); exs=[]
for p in cur:
    if p.endswith('.css'):
        for sel,d in rules(rd(WT+'/'+p)):
            if len(d)>=4:
                T+=1
                if d in olds: per[p]+=1; exs.append((p,sel[:60],len(d),olds[d][0][:60],sorted(d)))
print('regras de 4+',T,'iguais',len(exs),dict(per))
for e in sorted(exs,key=lambda x:-x[2])[:12]: print(' ',e)
# classes CSS e nomes de keyframes
def cls(s): return set(re.findall(r'\.([a-zA-Z][\w-]{3,})',s))
oc=cls(rd(OB+'/styles/main.css'))
oc={re.sub(r'-[A-Za-z0-9_-]{5}$','',c) for c in oc}|oc
mine=set()
for p in cur:
    if p.endswith('.css'): mine|=cls(rd(WT+'/'+p))
print('## classes CSS',len(mine),'com o mesmo nome que no Stremio',len(mine&oc),sorted(mine&oc)[:60])

# ---- traduções
up=set()
for f in glob.glob(UP+'/stremio-translations/*.json'):
    try: up|={v.strip() for v in json.load(open(f)).values() if isinstance(v,str)}
    except Exception: pass
STR=re.compile(r"'((?:[^'\\\n]|\\.)*)'|\"((?:[^\"\\\n]|\\.)*)\"")
for l in ('en','es','fr','de'):
    s=open(f'{WT}/ui/js/i18n/{l}.js',encoding='utf-8').read()
    pairs=re.findall(r"(?:'(?:[^'\\]|\\.)*'|\"(?:[^\"\\]|\\.)*\")\s*:\s*(?:'((?:[^'\\]|\\.)*)'|\"((?:[^\"\\]|\\.)*)\")",s)
    vals=[(a or b).replace("\\'","'") for a,b in pairs]
    ig=[v for v in vals if v.strip() in up]
    longos=[v for v in ig if len(v)>=30]
    print(l,'textos',len(vals),'iguais a um do Stremio',len(ig),'com 30+ letras',len(longos),longos[:8])
