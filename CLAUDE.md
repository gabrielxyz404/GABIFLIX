# FramePlay

## Mapa do código (graphify)

Antes de procurar no código com grep/ficheiros, usa o mapa (gasta menos tokens e é mais rápido):

1. Uma vez por sessão: `python3 tools/graphify-mapa.py baixar` (lê o mapa do ramo `graphify-mapa` pela API do GitHub, sem git fetch, para `~/.cache/graphify-fp/`).
2. Consultas (poucas linhas `ficheiro:linha`): `def NOME`, `quem-chama NOME`, `chama NOME`, `importa FICHEIRO`, `vizinhos NOME --prof 2`, `caminho A B`, `resumo`. Depois abre só o ficheiro/linha indicado.

O mapa é gerado pelo workflow `graphify.yml` a cada push no main (ou à mão, em Actions). É só AST de código (ui/js, ui/css, ui/index.html, Java do Android, Swift do Mac, tools), sem LLM, sem dados nem ficheiros privados. Pode estar uns minutos atrás do main: confirma no ficheiro antes de editar.
