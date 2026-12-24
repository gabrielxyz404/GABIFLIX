#!/usr/bin/env python3
"""tools/textos/leitor.txt -> android/app/src/main/assets/leitor-textos.json (o mesmo ficheiro vai no telemóvel, na TV, no Mac e no Windows).
Confere que cada linha tem as cinco línguas com os mesmos {} e que não há repetidos. Com --conferir só diz se o JSON está em dia (CI)."""
import json, os, sys
AQUI = os.path.dirname(os.path.abspath(__file__)); SAIDA = os.path.join(AQUI, '../../android/app/src/main/assets/leitor-textos.json')
t, erros = {}, []
for n, l in enumerate(open(os.path.join(AQUI, 'leitor.txt'), encoding='utf-8'), 1):
    l = l.rstrip('\n')
    if not l or l.startswith('#'): continue
    c = [x.replace('\\n', '\n') for x in l.split('|')]
    if len(c) != 5 or not all(c): erros.append('linha %d: faltam línguas (%d de 5)' % (n, len(c))); continue
    if len({x.count('{}') for x in c}) != 1: erros.append('linha %d: os {} não batem' % n)
    if c[0] in t: erros.append('linha %d: repetida: %s' % (n, c[0]))
    t[c[0]] = c[1:]
if erros: sys.exit('\n'.join(erros))
s = json.dumps({'linguas': ['en', 'es', 'fr', 'de'], 'textos': t}, ensure_ascii=False, indent=0, separators=(',', ':')) + '\n'
if '--conferir' in sys.argv: sys.exit(0 if os.path.exists(SAIDA) and open(SAIDA, encoding='utf-8').read() == s else 'leitor-textos.json desatualizado: correr tools/textos/gerar.py')
open(SAIDA, 'w', encoding='utf-8').write(s); print(len(t), 'textos')
