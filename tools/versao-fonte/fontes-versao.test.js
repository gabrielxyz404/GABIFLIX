// Marcas de "outra versão" no nome da fonte (ui/js/fontes.js) contra os vetores de paridade com o Java/Swift (vectors.txt) e o desempate da ordenação.
// Uso: node --test tools/versao-fonte/fontes-versao.test.js   (Node 18+; sem dependências)
'use strict';
const test = require('node:test'), assert = require('node:assert/strict'), fs = require('fs'), path = require('path'), vm = require('vm');
const root = path.join(__dirname, '..', '..');
const win = { FP: {} };
for (const f of ['sources.js', 'fontes.js']) vm.runInNewContext(fs.readFileSync([path.join(root, process.env.FP_EDICAO === 'publica' ? 'publica/ui/js' : 'ui/js', f), path.join(root, 'ui/js', f)].find((p) => fs.existsSync(p)), 'utf8'), { window: win }, { filename: f });
const F = win.FP.fontes;
const stream = (name, desc) => ({ name, description: desc, url: 'https://x.test/' + name, addon: { name: 'A' } });

test('as marcas coincidem com os vetores do Java e do Swift', () => {
  const lines = fs.readFileSync(path.join(__dirname, 'vectors.txt'), 'utf8').split('\n').filter((l) => l.startsWith('marca '));
  assert.ok(lines.length >= 10);
  for (const l of lines) {
    const bar = l.lastIndexOf('|'), key = l.slice(6, bar), want = l.slice(bar + 1);
    const sep = key.lastIndexOf(' / ');
    assert.equal('[' + F.versionMark(key.slice(0, sep), key.slice(sep + 3)) + ']', want, key);
  }
});

test('desempate: a fonte de outra versão fica atrás quando o resto é igual; sem título nada muda', () => {
  const a = F.parse(stream('[RD+] Rocky IV', 'Rocky.IV.Rocky.vs.Drago.2021.1080p.BluRay.x264-GRP\n2.0 GB')), b = F.parse(stream('[RD+] Rocky IV', 'Rocky.IV.1985.1080p.BluRay.x264-OTHER\n2.0 GB'));
  F.setTitle('');
  const semTitulo = F.compareBest(b, a);
  F.setTitle('Rocky IV');
  assert.ok(F.compareBest(b, a) > 0, 'a de 1985 ganha');
  assert.ok(F.compareBest(a, b) < 0);
  assert.equal(F.best([a, b]), b);
  // a qualidade manda: uma fonte 4K de outra versão continua à frente de uma 1080p normal
  const c = F.parse(stream('[RD+] Rocky IV', 'Rocky.IV.Extended.2160p.BluRay.x265-GRP\n12 GB'));
  assert.ok(F.compareBest(c, b) > 0, 'a qualidade não muda');
  F.setTitle('');
  assert.equal(F.compareBest(b, a), semTitulo);
});
