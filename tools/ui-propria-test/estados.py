"""Auxiliares comuns das provas da UI própria (a comparação com a app antiga saiu com ela): sessão simulada e abrir uma rota de ui/."""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
from common import *

AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
MOVIE, SERIES = "tt0816692", "tt0944947"

def new_open(pg, hash_="#/"):
    pg.goto(BASE + "/ui/index.html" + hash_)
