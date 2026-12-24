// Prova cruzada do mapa de vistos: o que a TV (EpisodeFlow.java) escreve lê-se igual na web (store.js da pública) e ao contrário.
//   node tools/publica/provar_vistos.js             com o EpisodeFlow.java presente: corre os dois lados (precisa de java, javac e do org.json)
//   node tools/publica/provar_vistos.js --gravar    o mesmo, e grava os exemplos em publica/especificacao/vistos-vetores.json
// Sem o EpisodeFlow.java (pasta limpa) confere a web contra os exemplos gravados. Títulos inventados.
'use strict';
const fs = require('fs'), vm = require('vm'), path = require('path'), os = require('os'), zlib = require('zlib'), cp = require('child_process');
const RAIZ = path.join(__dirname, '../..');
const VETORES = path.join(RAIZ, 'publica/especificacao/vistos-vetores.json');
const JAVA = path.join(RAIZ, 'android/app/src/main/java/io/github/gabrielxyz404/gabiflix/EpisodeFlow.java');

function web() {
    const w = { addEventListener() {} };
    const FP = w.FP = { t: s => s, today: () => '2026-12-23', on() {}, emit() {}, lru: () => new Map(), ls: { get: () => null, set() {}, getJSON: (k, d) => d, setJSON() {}, del() {} }, api: { signedIn: () => false } };
    const c = vm.createContext({ window: w, FP, setTimeout, clearTimeout, Date, JSON, Math, Promise, Object, String, Array, Map, atob, btoa, console });
    for (const f of ['ui/js/continuar.js', 'publica/ui/js/store.js']) vm.runInContext(fs.readFileSync(path.join(RAIZ, f), 'utf8'), c, { filename: f });
    return FP.store.watched;
}
const W = web();

const serie = (temporadas, especiais = 0) => {
    const l = [];
    for (let i = 1; i <= especiais; i++) l.push({ id: `tt9:0:${i}`, season: 0, episode: i });
    temporadas.forEach((n, s) => { for (let e = 1; e <= n; e++) l.push({ id: `tt9:${s + 1}:${e}`, season: s + 1, episode: e }); });
    return l;
};
// a ordem do mapa: (temporada, episódio); a TV recebe os ids já por esta ordem
const ids = l => l.slice().sort((a, b) => a.season - b.season || a.episode - b.episode).map(v => v.id);
const porOrdem = (s, l) => ids(l).filter(i => s[i]);

const CASOS = [
    { nome: 'uma temporada', lista: serie([10]), marcar: ['tt9:1:3', 'tt9:1:1'] },
    { nome: 'primeiro e último', lista: serie([10]), marcar: ['tt9:1:1', 'tt9:1:10'] },
    { nome: 'com especiais', lista: serie([8, 6], 2), marcar: ['tt9:0:2', 'tt9:2:1', 'tt9:1:8'] },
    { nome: 'série longa', lista: serie([24, 24, 24]), marcar: ['tt9:1:1', 'tt9:2:13', 'tt9:3:24', 'tt9:1:9'] },
    { nome: 'saíram episódios novos depois', lista: serie([10]), depois: serie([10, 4]), marcar: ['tt9:1:2', 'tt9:1:10'] },
    { nome: 'a lista mudou antes da âncora (apareceu um especial)', lista: serie([10]), depois: serie([10], 1), marcar: ['tt9:1:2', 'tt9:1:5'], difere: true }
];

const temJava = fs.existsSync(JAVA);
let tv = null;
if (temJava) {
    const d = fs.mkdtempSync(path.join(os.tmpdir(), 'vistos-'));
    const jar = ['/usr/share/java/json.jar', process.env.ORG_JSON_JAR].filter(Boolean).find(f => fs.existsSync(f));
    if (!jar) throw new Error('falta o org.json (ORG_JSON_JAR)');
    cp.execFileSync('javac', ['-encoding', 'UTF-8', '-d', d, '-cp', jar, JAVA, path.join(__dirname, 'VistosTv.java')], { stdio: 'pipe' });
    tv = (op, texto, lista, id = '') => cp.execFileSync('java', ['-cp', d + ':' + jar, 'VistosTv'], { input: [op, texto || '', ids(lista).join(','), id].join('\t') + '\n', stdio: 'pipe' }).toString().replace(/\n$/, '');
}

let falhas = 0;
const ver = (nome, o, esperado) => { if (JSON.stringify(o) !== JSON.stringify(esperado)) { falhas++; console.log('FALHA ' + nome + ': deu ' + JSON.stringify(o) + ', esperado ' + JSON.stringify(esperado)); } };
const lerWeb = (texto, lista) => { const r = W.read(texto, lista); return r === null ? 'não lê' : porOrdem(r, lista); };

const gravados = temJava ? null : JSON.parse(fs.readFileSync(VETORES, 'utf8'));
const vetores = (temJava ? CASOS : gravados).map(c => {
    const lista = c.lista, depois = c.depois || lista, mapa = {};
    c.marcar.forEach(i => { mapa[i] = 1; });
    let textoTv = c.tv && c.tv.texto, textoWeb = c.web && c.web.texto, vistosTv = c.tv && c.tv.vistos, vistosWeb = c.web && c.web.vistos;
    if (temJava) {
        textoTv = null;
        c.marcar.forEach(i => { textoTv = tv('marca', textoTv, lista, i); });
        vistosTv = tv('ler', textoTv, depois).split(',').filter(Boolean);
        textoWeb = W.write(mapa, lista);
        vistosWeb = tv('ler', textoWeb, depois).split(',').filter(Boolean);
        // a TV tem de conseguir continuar o mapa que a web escreveu (enquanto a lista é a mesma)
        const mais = ids(lista).find(i => !mapa[i]), seguinte = tv('marca', textoWeb, lista, mais);
        ver(c.nome + ' (TV continua o da web)', tv('ler', seguinte, lista).split(',').filter(Boolean), porOrdem(Object.assign({ [mais]: 1 }, mapa), lista));
        ver(c.nome + ' (web continua o da TV)', lerWeb(W.write(Object.assign({ [mais]: 1 }, W.read(textoTv, lista)), lista), lista), porOrdem(Object.assign({ [mais]: 1 }, mapa), lista));
    }
    // diferença conhecida, só quando a lista mudou ANTES da âncora: a TV lê por posição (mostra os episódios ao lado); a web desloca os bits
    // lista mudada ANTES da âncora: a web segue o id da âncora e desloca os bits (continuam os mesmos episódios vistos)
    ver(c.nome + ' (web lê a TV)', lerWeb(textoTv, depois), c.difere ? porOrdem(mapa, depois) : vistosTv);
    ver(c.nome + ' (web lê a web)', lerWeb(textoWeb, depois), c.difere ? porOrdem(mapa, depois) : vistosWeb);
    // se o episódio da âncora deixou de existir, não mostra nada
    const ancora = textoWeb.replace(/:\d+:[^:]+$/, '');
    ver(c.nome + ' (sem o episódio da âncora)', lerWeb(textoWeb, depois.filter(v => v.id !== ancora)), 'não lê');
    const meu = W.write(mapa, lista), m = /^(.+):(\d+):([^:]+)$/.exec(meu), ult = ids(lista).reduce((u, i, n) => mapa[i] ? n : u, -1);
    ver(c.nome + ' (âncora = último visto)', [m[1], +m[2]], [ids(lista)[ult], ult + 1]);
    ver(c.nome + ' (zlib verdadeiro)', zlib.inflateSync(Buffer.from(m[3], 'base64')).length, (ult >> 3) + 1);
    return { nome: c.nome, lista, depois: c.depois, marcar: c.marcar, difere: c.difere, tv: { texto: textoTv, vistos: vistosTv }, web: { texto: textoWeb, vistos: vistosWeb } };
});
if (temJava && process.argv.includes('--gravar')) fs.writeFileSync(VETORES, '[\n' + vetores.map(v => ' ' + JSON.stringify(v)).join(',\n') + '\n]\n');
console.log(vetores.length + ' casos, ' + (temJava ? 'dois lados' : 'contra os exemplos gravados') + ': ' + (falhas ? falhas + ' FALHAS' : 'TUDO CERTO'));
process.exit(falhas ? 1 : 0);
