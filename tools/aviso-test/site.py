#!/usr/bin/env python3
"""Monta um site de prova para o emulador: a interface verdadeira, com sessão e perfil a fingir e sem pedidos para fora.
uso: site.py <repo> <pasta>   -> <pasta>/ui/{novo,antigo,semsessao}.html"""
import os, re, shutil, sys
repo, out = sys.argv[1], sys.argv[2]
for d in ('ui', 'data', 'images', 'fonts', 'favicons'):
    shutil.copytree(os.path.join(repo, d), os.path.join(out, d), dirs_exist_ok=True)
HEAD = """(function(){var f=window.fetch;window.fetch=function(u,o){var s=String(u&&u.url||u);
if(/^https?:/.test(s)&&s.indexOf(location.origin)!==0)return Promise.reject(new TypeError('sem rede na prova'));return f.call(window,u,o)};%s})();"""
SESSAO = "localStorage.setItem('fp.lang','pt');localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'marta@exemplo.pt'}));sessionStorage.setItem('fp.perfil','p1');localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Marta',avatar:'a1'}]));"
FORA = "localStorage.setItem('fp.lang','pt');localStorage.removeItem('fp.auth2');sessionStorage.removeItem('fp.perfil');"
html = open(os.path.join(repo, 'ui/index.html'), encoding='utf-8').read()
for nome, js, aviso in (('novo', SESSAO, True), ('antigo', SESSAO, False), ('semsessao', FORA, True)):
    open(os.path.join(out, 'ui', nome + '-stub.js'), 'w').write(HEAD % js)
    h = html.replace('<head>', '<head>\n<script src="%s-stub.js"></script>' % nome, 1)
    if not aviso:
        h = re.sub(r'<script defer src="js/aviso\.js[^>]*></script>\n', '', h)
    open(os.path.join(out, 'ui', nome + '.html'), 'w', encoding='utf-8').write(h)
