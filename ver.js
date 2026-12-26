const fs=require('fs'),G=require('./tools/pesquisa-test/gerar-casos.js'),R=require('./ui/js/pesquisa-regra.js');
const s=JSON.parse(fs.readFileSync('data/search-index.json')),p=JSON.parse(fs.readFileSync('data/pesquisa-nomes.json'));
const idx=G.monta({t:s.t,n:p.n}),g=R.grupos(p.g),nm=new Map(s.t.map(r=>[r[0],r[2]]));
const out=[];let ms=0,mx=0;
const L=`spider man=homem aranha=uomo ragno=el hombre araña=homen aranha=spiderman
star wars=guerra das estrelas=guerra nas estrelas=krieg der sterne=la guerre des etoiles
james bond=007|harry potter=hary potter=harry poter
lord of the rings=o senhor dos aneis=il signore degli anelli=herr der ringe=el señor de los anillos=senhor dos aneis
iron man=homem de ferro|captain america=capitão américa=capitan america
fast and furious=velocidade furiosa=velozes e furiosos=a todo gas=fast & furious
snow white=branca de neve=blancanieves=schneewittchen=blanche neige=biancaneve
ice age=a idade do gelo=a era do gelo=l'era glaciale=l'age de glace
the smurfs=os estrunfes=los pitufos=die schlümpfe=les schtroumpfs=i puffi
home alone=sozinho em casa=esqueceram de mim=kevin allein zu haus=mamma ho perso l'aereo=maman j'ai raté l'avion=solo en casa
game of thrones=a guerra dos tronos=juego de tronos=il trono di spade=game of trones
money heist=la casa de papel=haus des geldes=la casa di carta
pirates of the caribbean=piratas das caraíbas=piratas do caribe=fluch der karibik=pirati dei caraibi
despicable me=gru o maldisposto=meu malvado favorito=cattivissimo me=moi moche et méchant=ich einfach unverbesserlich
how to train your dragon=como treinares o teu dragão=como treinar o seu dragão=dragons=dragon trainer
the hunger games=os jogos da fome=jogos vorazes=die tribute von panem=los juegos del hambre
beauty and the beast=a bela e o monstro=a bela e a fera=la bella y la bestia=die schöne und das biest
the lion king=o rei leão=el rey leon=der könig der löwen=le roi lion=il re leone
attack on titan=ataque dos titãs=l'attaque des titans=shingeki no kyojin
wonder woman=mulher maravilha|black panther=pantera negra|the godfather=o padrinho=o poderoso chefão=il padrino
batman|breaking bed=breaking bad|pokemon|friends|dark|casa|marvel|anna|devil|bella|la casa|dragon|alien|fera|homem|star|o rei|matrix|vingadores=avengers=los vengadores=les avengers|toy story|x men=x-men|transformers|carros=cars|simpsons=os simpsons=les simpson|ataque|o senhor|procurando nemo=finding nemo=à procura de nemo|vaiana=moana|divertidamente=inside out=divertida-mente|strenger things=stranger things`.split(/[\n|]/);
for(const l of L){let base,o=[];for(const q of l.split('=')){const t0=performance.now();const T=R.termos(G.norm(q),idx,g);const r=R.procurar(idx,T,60).map(e=>e.id);const t=performance.now()-t0;ms+=t;mx=Math.max(mx,t);
 if(!base){base=r;o.push(`${q} [${T.como}:${T.fora.join('/')}] ${r.length}: ${r.slice(0,5).map(i=>nm.get(i)).join(' · ')}`)}else{const d=r.filter(x=>!base.includes(x)).length+base.filter(x=>!r.includes(x)).length;o.push(d===0?`${q} =`:`${q} DIF ${d} [${T.como}:${T.fora.join('/')}] ${r.length}`)}}
 out.push(o.join(' ; '));}
out.push('ms max '+mx.toFixed(0));
const b=x=>x.replace(/%/g,'%25').replace(/\n/g,'%0A');for(let i=0,k=2;i<out.length;i+=10,k++)console.log('::notice::'+k+' '+b(out.slice(i,i+10).join('\n').slice(0,3900)));
