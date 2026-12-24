#!/usr/bin/env python3
"""Prova que a edição privada ficou igual: compara a APK privada da main com a APK privada deste ramo (mesma máquina, mesma chave de depuração).

Uso: provar_privada.py APK_MAIN APK_RAMO DEXDUMP
Ficheiros (manifesto, recursos, assets, bibliotecas): têm de ser os mesmos, byte a byte. Código (dex): compara-se classe a classe as instruções, sem
endereços, índices nem números de linha (assets/dexopt/ guarda somas do dex e muda com ele); só o BuildConfig pode diferir (o campo novo PUBLICA = false)."""
import hashlib, re, subprocess, sys, zipfile


def entradas(apk):
    with zipfile.ZipFile(apk) as z:
        return {n: hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if not re.match(r'classes\d*\.dex$|META-INF/|assets/dexopt/', n)}


def classes(apk, dexdump):
    saida, cls = {}, None
    with zipfile.ZipFile(apk) as z:
        import tempfile, os
        with tempfile.TemporaryDirectory() as d:
            for n in sorted(x for x in z.namelist() if re.match(r'classes\d*\.dex$', x)):
                p = z.extract(n, d)
                for l in subprocess.check_output([dexdump, '-d', p]).decode('utf-8', 'replace').splitlines():
                    m = re.match(r"\s*Class descriptor\s*:\s*'(.*)'", l)
                    if m:
                        cls = m.group(1)
                        saida[cls] = []
                        continue
                    if cls is None:
                        continue
                    if '|' in l and re.match(r'[0-9a-f]+:', l):
                        ins = l.split('|', 1)[1]
                        if ins.startswith('['):
                            continue
                        ins = re.sub(r'^[0-9a-f]{4}: ', '', ins)
                        ins = re.sub(r'\s*(//|/\*).*$', '', ins)
                        saida[cls].append(ins.replace('const-string/jumbo', 'const-string'))
                    elif re.match(r"\s*(name|type|access|value)\s*:", l):
                        saida[cls].append(l.strip())
    return saida


def main(a, b, dexdump):
    falhas = []
    ea, eb = entradas(a), entradas(b)
    for n in sorted(set(ea) | set(eb)):
        if ea.get(n) != eb.get(n):
            falhas.append('ficheiro diferente: ' + n)
    ca, cb = classes(a, dexdump), classes(b, dexdump)
    difs = sorted(c for c in set(ca) | set(cb) if ca.get(c) != cb.get(c))
    print('%d ficheiros e %d classes comparados; classes diferentes: %s' % (len(ea), len(ca), ', '.join(difs) or 'nenhuma'))
    for c in difs:
        if c != 'Lio/github/gabrielxyz404/gabiflix/BuildConfig;':
            falhas.append('classe diferente: ' + c)
            import difflib
            falhas.extend(list(difflib.unified_diff(ca.get(c, []), cb.get(c, []), lineterm='', n=2))[:30])
    if not ca:
        falhas.append('o dexdump não devolveu classes')
    for f in falhas:
        print(f)
    print('PRIVADA IGUAL' if not falhas else 'PRIVADA DIFERENTE')
    return 1 if falhas else 0


if __name__ == '__main__':
    sys.exit(main(*sys.argv[1:4]))
