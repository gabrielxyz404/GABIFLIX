import sys, numpy as np
from PIL import Image
a=np.asarray(Image.open(sys.argv[1]).convert("RGB"),dtype=np.int16); b=np.asarray(Image.open(sys.argv[2]).convert("RGB"),dtype=np.int16)
h=min(a.shape[0],b.shape[0]); w=min(a.shape[1],b.shape[1]); d=(np.abs(a[:h,:w]-b[:h,:w]).max(axis=2)>24)
step=int(sys.argv[3]) if len(sys.argv)>3 else 60
for y in range(0,h,step):
    blk=d[y:y+step]; n=blk.sum()
    if n>20:
        xs=np.where(blk.any(axis=0))[0]; print(f"y {y}-{y+step}: {n} px  x {xs.min()}-{xs.max()}")
