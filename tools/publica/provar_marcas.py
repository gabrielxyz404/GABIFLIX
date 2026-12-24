#!/usr/bin/env python3
"""Falha (código 1) se a edição pública contiver um ficheiro ou um nome da lista publica/marcas.json.

Uso: provar_marcas.py CAMINHO... (pasta, APK/zip ou ficheiro). Lê os nomes de todos os ficheiros e o conteúdo dos de texto, do dex, do manifesto
binário e da tabela de recursos. Imagens, letras e bibliotecas nativas (.so, código de terceiros) só contam pelo nome.
"""
import json, os, re, struct, sys, zipfile

RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
L = json.load(open(os.path.join(RAIZ, 'publica', 'marcas.json'), encoding='utf-8'))
NOMES = re.compile('|'.join(L['ficheiros']), re.I)
TEXTO = re.compile('|'.join(L['palavras'] + L['enderecos']).encode(), re.I)
BINARIOS = ('.png', '.jpg', '.jpeg', '.webp', '.ico', '.woff', '.woff2', '.ttf', '.otf', '.so', '.bin', '.onnx')


def ficheiros(alvo):
    if os.path.isdir(alvo):
        for base, _, nomes in os.walk(alvo):
            for n in nomes:
                p = os.path.join(base, n)
                yield os.path.relpath(p, alvo).replace(os.sep, '/'), open(p, 'rb').read()
    elif zipfile.is_zipfile(alvo):
        with zipfile.ZipFile(alvo) as z:
            for n in z.namelist():
                yield n, z.read(n)
    else:
        yield os.path.basename(alvo), open(alvo, 'rb').read()


def textos_dex(d):
    """só a tabela de textos do dex: os índices e endereços binários davam falsos «hbo»"""
    n, off = struct.unpack_from('<II', d, 0x38)
    out = []
    for i in range(n):
        p = struct.unpack_from('<I', d, off + 4 * i)[0]
        while d[p] & 0x80:
            p += 1
        out.append(d[p + 1:d.index(b'\x00', p + 1)])
    return b'\n'.join(out)


def achados(alvo):
    total, maus = 0, []
    for nome, dados in ficheiros(alvo):
        total += 1
        if NOMES.search(nome):
            maus.append('%s: nome do ficheiro' % nome)
        if nome.lower().endswith(BINARIOS):
            continue
        vistos = set()
        # o manifesto binário e os recursos guardam texto em UTF-16: lê-se também assim
        leituras = [textos_dex(dados) if nome.endswith('.dex') and dados[:4] == b'dex\n' else dados]
        if nome.endswith(('.xml', '.arsc')):
            leituras.append(dados.replace(b'\x00', b''))
        for d in leituras:
            for m in TEXTO.finditer(d):
                t = m.group().lower()
                if t not in vistos:
                    vistos.add(t)
                    ctx = d[max(0, m.start() - 40):m.end() + 40].decode('utf-8', 'replace')
                    maus.append('%s: «%s» em: %s' % (nome, t.decode(), ' '.join(ctx.split())))
    return total, maus


def main(args):
    if not args:
        print(__doc__)
        return 2
    falhou = False
    for alvo in args:
        total, maus = achados(alvo)
        if not total:
            print('%s: vazio ou inexistente' % alvo)
            falhou = True
        print('%s: %d ficheiros vistos, %d achados' % (alvo, total, len(maus)))
        for x in maus[:200]:
            print('  ' + x)
        falhou = falhou or bool(maus)
    return 1 if falhou else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
