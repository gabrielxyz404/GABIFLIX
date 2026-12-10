// Mede o Bergamot WASM (pacote npm @browsermt/bergamot-translator) em Node com o modelo en-pt da Mozilla lido do disco, sem rede.
// Uso (a partir da pasta do pacote): node wasm-bench.mjs <pasta-do-modelo> <pasta-das-entradas-e-saidas>
// Entradas: entrada5min.txt (falas dos primeiros 5 min), entrada100.txt, entrada_total.txt (uma fala por linha). Escreve wasm.json e saida-*.txt.
import {readFileSync, readdirSync, writeFileSync} from 'node:fs';
import {join} from 'node:path';
import {performance} from 'node:perf_hooks';
import {LatencyOptimisedTranslator, TranslatorBacking} from './translator.js';

const [modelDir, ioDir] = process.argv.slice(2);
const find = (prefix) => { const f = readdirSync(modelDir).find(n => n.startsWith(prefix)); if (!f) throw new Error('falta ' + prefix + ' em ' + modelDir); return join(modelDir, f); };
const ab = (p) => { const b = readFileSync(p); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength); };

class LocalBacking extends TranslatorBacking {
    async loadModelRegistery() { return []; }                                  // sem rede: o registo não é usado
    getModels({from, to}) { return Promise.resolve([{from, to}]); }
    async loadTranslationModel() {
        return {model: ab(find('model.')), shortlist: ab(find('lex.')), vocabs: [ab(find('vocab.'))], qualityModel: undefined, config: {}};
    }
}

const mb = (kb) => Math.round(kb / 1024 * 10) / 10;
const res = {node: process.version, arch: process.arch, modelo_mb: {}};
for (const k of ['model.', 'lex.', 'vocab.']) res.modelo_mb[k] = mb(readFileSync(find(k)).length / 1024);
const translator = new LatencyOptimisedTranslator({}, new LocalBacking({}));
try {
    const t0 = performance.now();
    const w = await translator.translate({from: 'en', to: 'pt', text: 'Hello there.', html: false});   // carrega o WASM e o modelo
    res.carregar_modelo_e_1a_frase_ms = Math.round(performance.now() - t0);
    res.amostra_aquecimento = w.target.text;
    res.rss_depois_de_carregar_mb = mb(process.resourceUsage().maxRSS);
    res.corridas = {};
    for (const nome of ['5min', '100', '_total']) {
        const linhas = readFileSync(join(ioDir, 'entrada' + (nome === '_total' ? '_total' : nome) + '.txt'), 'utf8').split('\n').filter(l => l.trim());
        const t1 = performance.now();
        const r = await translator.translate({from: 'en', to: 'pt', text: linhas.join('\n'), html: false});
        const ms = Math.round(performance.now() - t1);
        const out = r.target.text.split('\n');
        writeFileSync(join(ioDir, `saida-wasm-${nome}.txt`), r.target.text);
        const palavras = linhas.join(' ').split(/\s+/).length;
        res.corridas[nome] = {falas: linhas.length, palavras, ms, por_100_falas_s: Math.round(ms / linhas.length * 100) / 1000, palavras_por_s: Math.round(palavras / (ms / 1000) * 10) / 10,
            linhas_na_saida: out.length, rss_pico_mb: mb(process.resourceUsage().maxRSS), primeira_linha_pt: out[0]};
        console.log(nome, JSON.stringify(res.corridas[nome]));
    }
    res.ok = true;
} catch (e) {
    res.ok = false; res.erro = String(e && e.stack || e).slice(0, 2000);
    console.error(res.erro);
} finally {
    writeFileSync(join(ioDir, 'wasm.json'), JSON.stringify(res, null, 1));
    console.log(JSON.stringify(res, null, 1));
    await translator.delete();
    process.exit(res.ok ? 0 : 1);
}
