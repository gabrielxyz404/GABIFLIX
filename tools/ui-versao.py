#!/usr/bin/env python3
"""Põe em ui/index.html, em cada <link> e <script> da UI, ?v=<8 letras do conteúdo do ficheiro>.

O GitHub Pages serve tudo com max-age=600. Com um ?v=1 fixo, nos 10 minutos a seguir a uma publicação a app podia abrir o HTML novo com parte dos
scripts antigos (ou o contrário); com o endereço a mudar quando o ficheiro muda, cada ficheiro alterado é pedido de novo e os outros continuam em cache.
Sem argumentos reescreve o índice; com --check só verifica (sai com 1 se estiver desatualizado). Corre sem rede e dá sempre o mesmo resultado.
"""
import hashlib, os, re, sys

RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'ui')
INDICE = os.path.join(RAIZ, 'index.html')
PADRAO = re.compile(r'((?:href|src)="((?:css|js)/[^"?]+))\?v=[^"]*"')
# dicionários de línguas, pedidos pelo script em linha do índice ('js/i18n/en.js?v=...')
PADRAO_I18N = re.compile(r"((js/i18n/([a-z]+)\.js))\?v=[0-9a-f]*'")


def versao(rel):
    with open(os.path.join(RAIZ, rel), 'rb') as f:
        return hashlib.sha1(f.read()).hexdigest()[:8]


def main():
    so_verificar = '--check' in sys.argv[1:]
    with open(INDICE, encoding='utf-8', newline='') as f:
        antes = f.read()
    depois = PADRAO.sub(lambda m: '%s?v=%s"' % (m.group(1), versao(m.group(2))), antes)
    depois = PADRAO_I18N.sub(lambda m: "%s?v=%s'" % (m.group(1), versao(m.group(2)) if os.path.exists(os.path.join(RAIZ, m.group(2))) else '0'), depois)
    if depois == antes:
        print('ui/index.html: versões em dia')
        return 0
    if so_verificar:
        print('ui/index.html: versões desatualizadas (corre tools/ui-versao.py)')
        return 1
    with open(INDICE, 'w', encoding='utf-8', newline='') as f:
        f.write(depois)
    print('ui/index.html: versões atualizadas')
    return 0


if __name__ == '__main__':
    sys.exit(main())
