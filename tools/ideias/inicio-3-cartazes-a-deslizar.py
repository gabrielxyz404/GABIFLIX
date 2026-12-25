import sys; sys.path.insert(0,'/tmp')
import r
from playwright.sync_api import sync_playwright
BT='<div class="bt"><b>▶&nbsp; Ver</b><i>＋&nbsp; Mais tarde</i></div>'
P='<div class="pt"><s class="on"></s><s></s><s></s><s></s><s></s></div>'
Q='<small>Porque viste <em>Doutor Estranho</em></small>'
def bg(n): return f'<div class="bg" style="background-image:url(/_{n}.jpg)"></div><div class="vu"></div>'
def tr(l,m,r,por,info,k): return f'<img class="c3 l" src="/_{l}.jpg"><img class="c3 r" src="/_{r}.jpg"><img class="c3 m" src="/_{m}.jpg"><div class="tx c" style="bottom:246px"><small>Porque viste <em>{por}</em></small><p>{info}</p></div>'+BT+'<div class="pt">'+''.join('<s class="on"></s>' if x==k else '<s></s>' for x in range(5))+'</div>'
D={6: tr('toscana','aranha','loki','Doutor Estranho','2021 · Filme · Ação',1), 7: tr('aranha','loki','pele','Doutor Estranho','2021 · Série · Fantasia',2)}
CSS='''.fp-ini-stage,.fp-ini-pager{display:none!important}.fp-ini-hero::before,.fp-ini-hero::after{display:none!important}
html,body,.fp-ini-first,.fp-ini-hero{background:#000!important}#mk{background:#000;position:absolute;inset:0;z-index:1;overflow:hidden;color:#fff;font-family:inherit}#mk img{display:block;object-fit:cover}
#mk .bg{position:absolute;inset:-60px;background-size:cover;background-position:center;filter:blur(46px) saturate(1.25);opacity:.62}
#mk .vu{position:absolute;inset:0;background:linear-gradient(180deg,#0a0a0f 0,rgba(10,10,15,.86) 90px,rgba(10,10,15,.28) 200px,rgba(10,10,15,.2) 45%,rgba(10,10,15,.75) 74%,#0a0a0f 88%)}
#mk .c1{position:absolute;left:50%;top:146px;width:246px;height:369px;margin-left:-123px;border-radius:20px;box-shadow:0 22px 50px rgba(0,0,0,.55),0 0 0 1px rgba(255,255,255,.12)}
#mk .tx{position:absolute;left:20px;right:20px;z-index:3}#mk .tx.c{text-align:center}#mk small{font-size:14px;font-weight:600;opacity:.85}#mk em{font-style:normal;color:#FF8A8A}#mk h3{margin:5px 0 4px;font:700 25px/1.12 Outfit,inherit;letter-spacing:-.01em}#mk p{margin:3px 0 0;font-size:14px;opacity:.72}#mk .s{margin-top:10px;font-size:14.5px;line-height:1.42;opacity:.86}
#mk .bt{position:absolute;left:20px;right:20px;top:660px;display:flex;gap:10px;z-index:3}#mk .bt b,#mk .bt i{height:50px;border-radius:15px;display:flex;align-items:center;justify-content:center;font:600 16px inherit;font-style:normal;font-size:16px}#mk .bt b{flex:1.35;background:#f4f3f8;color:#111}#mk .bt i{flex:1;background:rgba(255,255,255,.15)}
#mk .pt{position:absolute;left:0;right:0;top:718px;display:flex;gap:5px;justify-content:center;z-index:3}#mk .pt s{width:5px;height:5px;border-radius:9px;background:rgba(255,255,255,.35)}#mk .pt .on{width:18px;background:#fff}
#mk .f2{position:absolute;left:0;right:0;top:56px;height:618px;-webkit-mask-image:linear-gradient(180deg,transparent 0,rgba(0,0,0,.35) 60px,#000 150px,#000 74%,transparent 94%)}#mk .f2 img{width:412px;height:618px}
#mk .c3{position:absolute;border-radius:20px;box-shadow:0 0 0 1px rgba(255,255,255,.1)}#mk .m{width:282px;height:423px;left:65px;top:146px}#mk .l,#mk .r{width:236px;height:354px;top:181px;opacity:.42}#mk .l{left:-186px}#mk .r{right:-186px}
#mk .w4{position:absolute;left:0;right:0;top:158px}#mk .w4 img{width:412px;height:262px;border-radius:0;box-shadow:0 18px 44px rgba(0,0,0,.5),0 0 0 1px rgba(255,255,255,.12)}
#mk .c5{position:absolute;left:20px;top:150px;width:170px;height:255px;border-radius:18px;box-shadow:0 18px 44px rgba(0,0,0,.6),0 0 0 1px rgba(255,255,255,.14)}#mk .mn{position:absolute;left:20px;right:20px;top:512px;display:flex;gap:10px}#mk .mn img{width:66px;height:99px;border-radius:11px;opacity:.55}#mk .mn .on{opacity:1;box-shadow:0 0 0 2px #0a0a0f,0 0 0 4px #fff}'''
with sync_playwright() as p:
    b,pg=r.abre(p); pg.add_style_tag(content=CSS); pg.evaluate("document.querySelector('.fp-ini-now img').src='/_casa.jpg'")
    for k,h in D.items():
        pg.evaluate("h=>{let m=document.getElementById('mk');if(!m){m=document.createElement('div');m.id='mk';document.querySelector('.fp-ini-hero').appendChild(m)}m.innerHTML=h}",h); pg.wait_for_timeout(500); pg.screenshot(path=f'/tmp/i{k}.png')
    b.close()
