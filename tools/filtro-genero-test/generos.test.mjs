// node --test tools/filtro-genero-test/generos.test.mjs
// Os três sítios que conhecem os géneros (gerador, site e TV) têm de concordar: mesmos números, mesmos nomes (generos.json; a TV confere em GenresFixtureTest).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { GENRE_IDS, toMeta, clean } from '../build-catalogs.mjs';

const fx = JSON.parse(readFileSync(new URL('./generos.json', import.meta.url), 'utf8'));

test('o gerador usa os números do ficheiro de referência', () => assert.deepEqual(GENRE_IDS, fx.ids));

test('o site usa os mesmos nomes, pela mesma ordem', () => {
    const js = readFileSync(new URL('../../ui/js/v-service.js', import.meta.url), 'utf8');
    const m = js.match(/var GENRE_NAMES = \[([^\]]*)\]/);
    assert.ok(m, 'GENRE_NAMES não encontrado em v-service.js');
    assert.deepEqual(JSON.parse('[' + m[1].replace(/'/g, '"') + ']'), fx.nomes);
});

const node = genres => ({ objectType: 'MOVIE', content: { title: 'T', externalIds: { imdbId: 'tt1234567' }, posterUrl: '/poster/1/{profile}/x', genres }, offersBR: [], offersPT: [] });

test('toMeta: números por ordem, sem repetidos, sem géneros desconhecidos (eur)', () => {
    assert.deepEqual(toMeta(node([{ shortName: 'trl' }, { shortName: 'act' }, { shortName: 'eur' }, { shortName: 'act' }, null]))._g, [0, 15]);
    assert.deepEqual(toMeta(node(null))._g, []);
    assert.deepEqual(toMeta(node([]))._g, []);
});

test('clean: "g" só nos catálogos completos e só quando há géneros', () => {
    const m = toMeta(node([{ shortName: 'cmy' }])), vazio = toMeta(node([]));
    assert.deepEqual(clean([m], true)[0].g, [2]);
    assert.equal('g' in clean([m])[0], false);
    assert.equal('g' in clean([vazio], true)[0], false);
    assert.equal(Object.keys(clean([m], true)[0]).some(k => k.startsWith('_')), false);
});
