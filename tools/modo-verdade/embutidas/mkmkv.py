# MKV sintético mínimo (4 faixas de texto: eng, por, spa forçada, fre; 300 falas) para provar a leitura das faixas embutidas. Uso: mkmkv.py saida.mkv
import struct
def vint(n):
    for l in range(1,9):
        if n < (1<<(7*l))-1:
            return ((1<<(7*l))|n).to_bytes(l,'big')
def el(idhex, payload):
    return bytes.fromhex(idhex)+vint(len(payload))+payload
def u(idhex,v): 
    b=v.to_bytes(max(1,(v.bit_length()+7)//8),'big'); return el(idhex,b)
def s(idhex,t): return el(idhex,t.encode())
def track(num,lang,codec="S_TEXT/UTF8",forced=False,name=""):
    p=u("D7",num)+u("83",17)+s("86",codec)+s("22B59C",lang)
    if name: p+=s("536E",name)
    if forced: p+=u("55AA",1)
    return el("AE",p)
tracks=el("1654AE6B", track(1,"eng")+track(2,"por")+track(3,"spa",forced=True)+track(4,"fre"))
info=el("1549A966",u("2AD7B1",1000000))
cp=b""
for i in range(300):
    t=10000+i*3000
    for tn in (1,2,4):
        cp+=el("BB",u("B3",t)+el("B7",u("F7",tn)+u("F1",0)))
    if i%3==0: cp+=el("BB",u("B3",t)+el("B7",u("F7",3)+u("F1",0)))
cues=el("1C53BB6B",cp)
seg=el("18538067",info+tracks+cues)
hdr=el("1A45DFA3",s("4282","matroska"))
import sys
open(sys.argv[1],"wb").write(hdr+seg)
