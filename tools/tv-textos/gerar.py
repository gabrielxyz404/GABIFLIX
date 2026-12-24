#!/usr/bin/env python3
"""Gera os textos da interface da TV: android/app/src/main/res/values/strings.xml (português, padrão) e values-en, -es, -fr, -de.
Cada texto é o recurso "t" + String.hashCode() (hexadecimal) do texto em português; o código chama Tr.t("texto em português") / Tr.f("formato %d", ...) (tv/Tr.java).
As traduções vivem em tools/tv-textos/traducoes.json ({ "texto em português": [en, es, fr, de] }); as chaves de tabelas que o código só traduz ao mostrar (separadores, géneros,
títulos de filas) estão em EXTRAS abaixo. Corre sem rede. --check só verifica (sai com 1 se faltar tradução ou os XML estiverem desatualizados).
Só a interface: títulos, sinopses, legendas e addons não passam por aqui."""
import glob, json, os, re, sys
RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
JAVA = os.path.join(RAIZ, 'android/app/src/main/java/io/github/gabrielxyz404/gabiflix')
RES = os.path.join(RAIZ, 'android/app/src/main/res')
LINGUAS = ['en', 'es', 'fr', 'de']
# textos traduzidos só ao mostrar (Tr.t(variavel)), por isso não aparecem como Tr.t("...") no código
EXTRAS = ['Início', 'Filmes', 'Séries', 'Nos cinemas', 'Clássicos', 'Tudo', 'Em alta em', 'Nos cinemas e lançamentos', 'Filmes fora dos streamings', 'Séries fora dos streamings', 'Pela ordem da história', 'Todos os filmes', 'Todas as séries',
          'Top 10 filmes hoje', 'Top 10 séries hoje', 'Top 10 hoje', 'Filmes brasileiros', 'Séries brasileiras', 'Adicionados recentemente', 'Filmes mais bem avaliados', 'Séries mais bem avaliadas', 'Séries para maratonar', 'Filmes até 90 minutos', 'Para ver em família', 'Vencedores de Óscares',
          'Crimes reais', 'Comédias românticas', 'Séries coreanas', 'Clássicos dos anos 80 e 90', 'Séries de uma temporada', 'Anos 2000', 'Séries espanholas', 'Séries turcas', 'Feito em Portugal', 'Suspense e mistério', 'Documentários', 'Reality shows', 'Continuar a ver', 'Adicionados há pouco', 'A–Z', 'Ano',
          'Marcar temporada como vista', 'Desmarcar temporada', 'Temporada marcada como vista', 'Temporada desmarcada', 'Com %s', 'Realizado por %s', '%1$d títulos com %2$s', '%1$d títulos realizados por %2$s',
          'Reality show', 'Ação e aventura', 'Animação', 'Comédia', 'Crime', 'Documentário', 'Drama', 'Família', 'Fantasia', 'História', 'Terror', 'Música e musical', 'Romance', 'Ficção científica', 'Desporto', 'Thriller e mistério', 'Guerra', 'Western',
          'Ação', 'Aventura', 'Biografia', 'Film-noir', 'Concursos', 'Música', 'Musical', 'Mistério', 'Notícias', 'Curta-metragem', 'Talk-show', 'Suspense', 'Adulto', 'Super-heróis', 'Infantil', 'Adolescentes', 'Novela', 'Guerra e política',
          'Ficção científica e fantasia', 'Telefilme', 'Anime', '%d título', '%d títulos', '%d título escolhido', '%d títulos escolhidos', 'Remover %d título?', 'Remover %d títulos?',
          'A sessão acabou. Entra outra vez.', 'E-mail ou palavra-passe errados.', 'Esta conta não está autorizada no FramePlay.', 'Demasiadas tentativas. Tenta daqui a 15 minutos.', 'Já existe uma conta com este e-mail. Usa «Entrar».', 'Esse código não serve. Confirma-o ou pede um novo.']

def java_hash(s):
    b = s.encode('utf-16-be'); h = 0
    for i in range(0, len(b), 2): h = (h * 31 + int.from_bytes(b[i:i + 2], 'big')) & 0xFFFFFFFF
    return h

def nome(pt):
    return 't%x' % java_hash(pt)

def esc(t):
    t = t.replace('\\', '\\\\').replace("'", "\\'").replace('"', '\\"').replace('&', '&amp;').replace('<', '&lt;').replace('\n', '\\n')
    return ('\\' + t) if t[:1] in ('@', '?', ' ') else t

def literais(src, i, so_primeiro):
    """textos literais da chamada que começa em src[i] (logo a seguir ao parêntese): todos, também os de um «cond ? "a" : "b"»; em Tr.f só os do 1.º argumento (o formato)"""
    out, nivel = [], 0
    for m in re.compile(r'"((?:[^"\\]|\\.)*)"|[(),]').finditer(src, i):
        t = m.group(0)
        if t == '(': nivel += 1
        elif t == ')':
            if not nivel: break
            nivel -= 1
        elif t == ',':
            if so_primeiro and not nivel: break
        elif not nivel: out.append(m.group(1).replace('\\"', '"'))
    return out

def usados():
    out = []
    for f in glob.glob(JAVA + '/**/*.java', recursive=True):
        if f.endswith('/Tr.java'): continue
        src = open(f, encoding='utf-8').read()
        textos = [k for m in re.finditer(r'Tr\.([tf])\(', src) for k in literais(src, m.end(), m.group(1) == 'f')]
        # mensagens de erro da conta: só são traduzidas ao mostrar (Tr.t(variavel)); uma nova sem tradução também falha
        if f.endswith('/ContaErro.java'): textos += [k for m in re.finditer(r'new ContaErro\(', src) for k in literais(src, m.end(), False)]
        out += [k for k in textos if k and k not in out]
    return out

def xml(ling, chaves, trad):
    l = ['<?xml version="1.0" encoding="utf-8"?>', '<!-- gerado por tools/tv-textos/gerar.py: não editar à mão -->', '<resources>']
    for k in chaves:
        v = k if ling is None else trad[k][LINGUAS.index(ling)]
        l.append('    <string name="%s" formatted="false">%s</string>' % (nome(k), esc(v)))
    l.append('</resources>')
    return '\n'.join(l) + '\n'

def main():
    trad = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'traducoes.json'), encoding='utf-8'))
    chaves = sorted(set(usados()) | set(EXTRAS))
    falta = [k for k in chaves if k not in trad or len(trad[k]) != len(LINGUAS) or not all(v.strip() for v in trad[k])]
    if falta:
        print('sem tradução:', *falta, sep='\n  '); return 1
    nomes = {}
    for k in chaves:
        if nome(k) in nomes: print('colisão de nomes:', k, nomes[nome(k)]); return 1
        nomes[nome(k)] = k
    erro = 0
    for ling, pasta in [(None, 'values')] + [(l, 'values-' + l) for l in LINGUAS]:
        dest = os.path.join(RES, pasta, 'strings.xml')
        novo = xml(ling, chaves, trad)
        if '--check' in sys.argv:
            if not os.path.exists(dest) or open(dest, encoding='utf-8').read() != novo: print('desatualizado:', pasta); erro = 1
        else:
            os.makedirs(os.path.dirname(dest), exist_ok=True); open(dest, 'w', encoding='utf-8').write(novo)
    print('%d textos, %s' % (len(chaves), 'verificado' if '--check' in sys.argv else 'gerados'))
    return erro

if __name__ == '__main__':
    sys.exit(main())
