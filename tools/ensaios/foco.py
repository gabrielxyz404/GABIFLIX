import cv2,numpy as np
J=0.614*9/16   # largura da janela do telemóvel (412x671) numa foto 16:9
def caras(a,m='/tmp/yn/y.onnx'):
    h,w=a.shape[:2]; k=960/w; b=cv2.resize(a,(960,int(h*k)),interpolation=cv2.INTER_AREA)
    d=cv2.FaceDetectorYN.create(m,'',(b.shape[1],b.shape[0]),0.6,0.3,50); _,f=d.detect(b); H,W=b.shape[:2]
    return [] if f is None else [(x/W,y/H,l/W,al/H,float(c[-1])) for c in f for x,y,l,al in [c[:4]]]
def janela(fs,larg):
    """melhor x (0..1) da janela: soma das caras inteiras lá dentro, com mais peso às grandes; as cortadas descontam"""
    best=(-9,.5)
    for i in range(101):
        x0=i/100*(1-larg); x1=x0+larg; s=0
        for x,y,l,a,c in fs:
            p=(l*a)**.5*c; dentro=max(0,min(x1,x+l)-max(x0,x))/l
            if dentro>=.98: s+=p*(1-.35*abs((x+l/2-x0)/larg-.5)*2)
            elif dentro>.02: s-=p*.8*min(1,dentro*2 if dentro<.5 else 1)
        if s>best[0]+1e-9: best=(s,i/100)
    return best
