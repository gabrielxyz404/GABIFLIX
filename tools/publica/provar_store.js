// Correções do store.js: manifesto normalizado (campos fixos) e mapa de vistos com a âncora deslocada. Uso: node tools/publica/provar_store.js
'use strict';
const fs=require('fs'),vm=require('vm'),assert=require('assert');const R=require('path').join(__dirname,'../..')+'/';
const w={addEventListener(){}};const FP=w.FP={t:s=>s,today:()=>'2026-12-24',on(){},emit(){},lru:()=>new Map(),ls:{get:()=>null,set(){},getJSON:(k,d)=>d,setJSON(){},del(){}},api:{signedIn:()=>false}};
const c=vm.createContext({window:w,FP,setTimeout,clearTimeout,Date,JSON,Math,Promise,Object,String,Array,Map,atob,btoa,console});
vm.runInContext(fs.readFileSync(R+'publica/ui/js/store.js','utf8'),c);
const n=x=>JSON.parse(JSON.stringify(FP.normManifest(x)));
assert.deepStrictEqual(n({id:'x',version:'1.0.0',name:'N',lixo:1}),{id:'x',version:'1.0.0',name:'N',contactEmail:null,description:null,logo:null,background:null,types:[],resources:[],idPrefixes:null,catalogs:[],addonCatalogs:[],behaviorHints:{adult:false,p2p:false,configurable:false,configurationRequired:false,epgProvider:false}});
const m=n({id:'x',version:'1',name:'N',behaviorHints:{configurable:1,outra:true},catalogs:[{id:'a',type:'movie',extra:[{name:'search',isRequired:true,x:1}],genres:['z']},{id:'b',type:'series',extraSupported:['search','genre'],extraRequired:['genre'],genres:['Drama']}],addonCatalogs:[{id:'c',type:'all',extraSupported:['q']}]});
assert.deepStrictEqual(m.catalogs[0],{id:'a',type:'movie',name:null,extra:[{name:'search',isRequired:true,options:[],optionsLimit:1}]});
assert.deepStrictEqual(m.catalogs[1].extra,[{name:'search',isRequired:false,options:[],optionsLimit:1},{name:'genre',isRequired:true,options:['Drama'],optionsLimit:1}]);
assert.deepStrictEqual(m.addonCatalogs[0],{id:'c',type:'all',name:null,extraRequired:[],extraSupported:[]});
assert.strictEqual(m.behaviorHints.configurable,true);
assert.deepStrictEqual(n(n(m)),n(m));
// âncora deslocada: um especial antes; âncora desaparecida
const v=[1,2,3,4].map(e=>({id:'t:1:'+e,season:1,episode:e})), sp=[{id:'t:0:1',season:0,episode:1}].concat(v);
const txt=FP.store.watched.write({'t:1:1':1,'t:1:3':1},v);
assert.deepStrictEqual(Object.keys(FP.store.watched.read(txt,sp)).sort(),['t:1:1','t:1:3']);
assert.strictEqual(FP.store.watched.read(txt,v.filter(x=>x.id!=='t:1:3')),null);
console.log('store: TUDO CERTO');
