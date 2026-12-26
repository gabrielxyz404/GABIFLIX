import {obras} from './tools/build-marcas.mjs'; import {sparql} from './tools/build-catalogs.mjs';
const W=async p=>(await fetch('https://en.wikipedia.org/w/api.php?'+new URLSearchParams({format:'json',formatversion:'2',redirects:'1',...p}),{headers:{'user-agent':'FramePlay/1.0'}})).json();
const b=x=>x.replace(/%/g,'%25').replace(/\n/g,'%0A');
const d=await W({action:'parse',page:'List of films based on Marvel Comics publications',prop:'wikitext'}); const t=d.parse.wikitext, l=obras(t);
const alvo=/Venom|Incredible Hulk|X2|Morbius|Elektra|Big Hero|The Marvels|Last Stand|Across/;
console.log('::notice::1 '+b(l.filter(x=>alvo.test(x)).join(' | ')+'\n--\n'+t.split('\n').filter(x=>alvo.test(x)).slice(0,14).map(x=>x.slice(0,200)).join('\n')));
const q=await W({action:'query',titles:'Venom (2018 film)|The Incredible Hulk (film)|X2 (film)|Morbius (film)|Big Hero 6 (film)|The Marvels',prop:'pageprops',ppprop:'wikibase_item'});
const ids=q.query.pages.map(p=>p.pageprops&&p.pageprops.wikibase_item).filter(Boolean);
const r=await sparql(`SELECT ?item ?imdb ?en ?c WHERE { VALUES ?item { ${ids.map(x=>'wd:'+x).join(' ')} } ?item wdt:P345 ?imdb ; wdt:P31 ?c . OPTIONAL{?item rdfs:label ?en FILTER(LANG(?en)="en")} }`);
console.log('::notice::2 '+b(JSON.stringify(q.query.pages.map(p=>[p.title,p.pageprops]))+'\n'+r.map(x=>[x.item.value.split('/').pop(),x.imdb.value,x.en&&x.en.value,x.c.value.split('/').pop()].join(' ')).join('\n')));
for(const s of ['List of programs broadcast by National Geographic','National Geographic original programming','National Geographic Documentary Films','National Geographic Partners films','Nat Geo Wild programs','MegaStructures']){const z=await W({action:'query',list:'search',srsearch:s,srlimit:'8'});console.log('::notice::3 '+b(s+' => '+z.query.search.map(x=>x.title).join(' | ')))}
const n=await W({action:'parse',page:'Nat Geo Wild',prop:'wikitext'}); console.log('::notice::4 '+b((n.parse.wikitext.match(/.*\[\[.*\]\].*/g)||[]).slice(10,40).join('\n').slice(0,2500)));
