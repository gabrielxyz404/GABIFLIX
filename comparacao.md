## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1895.0 | 1371.5 | -28% | ms |
| Arranque frio até ao Início utilizável | 1904.0 | 1373.5 | -28% | ms |
| Arranque quente (Activity nova, processo vivo) | 0.0 | 0.0 |  | ms |
| Arranque quente até ao Início utilizável | — | — |  | ms |
| Abrir a página de serviço (Displayed) | — | — |  | ms |
| Página de serviço: 1ª imagem do destaque | — | — |  | ms |
| Abrir a ficha (Displayed) | — | — |  | ms |
| Ficha: meta pronta | — | — |  | ms |
| Início, tecla segurada: quadros desenhados | 0 | 0 |  |  |
| Início, tecla segurada: quadros lentos | 0.0 | 0.0 |  | % |
| Início, tecla segurada: tempo de quadro p50 | 4950.0 | 4950.0 | +0% | ms |
| Início, tecla segurada: p90 | 4950.0 | 4950.0 | +0% | ms |
| Início, tecla segurada: p95 | 4950.0 | 4950.0 | +0% | ms |
| Início, tecla segurada: p99 | 4950.0 | 4950.0 | +0% | ms |
| Início, tecla segurada: vsyncs perdidos | 0.0 | 0.0 |  |  |
| Início, tecla segurada: thread da tela lenta | 0.0 | 0.0 |  |  |
| Início, tecla segurada: envios de bitmap lentos | 0.0 | 0.0 |  |  |
| Início, tecla segurada: comandos de desenho lentos | 0.0 | 0.0 |  |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 0 | 0 |  |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 0.0 | 0.0 |  | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 4950.0 | 4950.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p90 | 4950.0 | 4950.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p95 | 4950.0 | 4950.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p99 | 4950.0 | 4950.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 0.0 | 0.0 |  |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 0.0 | 0.0 |  |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 0.0 | 0.0 |  |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 0.0 | 0.0 |  |  |
| Memória depois de 12 fichas: PSS total | 58875 | 67213 | +14% | KB |
| Memória depois de 12 fichas: heap Java | 6840 | 7964 | +16% | KB |
| Memória depois de 12 fichas: heap nativo | 32860 | 39352 | +20% | KB |
| Memória depois de 12 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 12 fichas: Views vivas | 210 | 120 | -43% |  |
| Memória depois de 12 fichas: ViewRootImpl | 2 | 2 | +0% |  |
| Memória depois de 12 fichas: Activities vivas | 2 | 2 | +0% |  |
| Memória depois de 12 fichas: AppContexts | 7 | 7 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 0 | 0 |  |  |
| Rede nas fichas: endereços distintos | 0 | 0 |  |  |
| Rede nas fichas: pedidos repetidos | 0 | 0 |  |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 29.39 | 29.28 | -0% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 12.9 | +43% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 0.09 | -25% | % do ecrã |
| Overdraw inicio: 4x+ | 51.78 | 47.47 | -8% | % do ecrã |
| Overdraw servico: overdraw 1x | 11.41 | 9.99 | -12% | % do ecrã |
| Overdraw servico: 2x | 13.22 | 11.6 | -12% | % do ecrã |
| Overdraw servico: 3x | 0.43 | 0.59 | +37% | % do ecrã |
| Overdraw servico: 4x+ | 51.48 | 73.23 | +42% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|

### StrictMode: de onde vêm as violações

- antes: {}
- depois: {}
- tipos antes: {}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: []
- depois: []

Erros do próprio teste: antes []; depois ["D-pad: ficha, botões e painel de episódios: RuntimeError('ficha não abriu')"]
Fatais: antes 0; depois 1

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 60.967% | 37.755 | x 78–1919, y 0–1047 |
| 02-inicio-servico3 | 60.967% | 37.755 | x 78–1919, y 0–1047 |
| 03-inicio-continuar | 60.967% | 37.755 | x 78–1919, y 0–1047 |
| 04-servico-topo | 23.140% | 17.680 | x 60–1919, y 0–1079 |
| 05-servico-fila1 | 23.140% | 17.680 | x 60–1919, y 0–1079 |
| 06-servico-fila1-item3 | 23.140% | 17.680 | x 60–1919, y 0–1079 |
| 07-servico-fila2-item2 | 23.140% | 17.680 | x 60–1919, y 0–1079 |
| 08-servico-fila3-item3 | 23.140% | 17.680 | x 60–1919, y 0–1079 |
| 09-ficha-serie | só existe no antes | | |
| 10-ficha-filme | só existe no antes | | |
| dpad-netflix_inicio-fim | 23.140% | 17.680 | x 60–1919, y 0–1079 |
| ficha-episodios | só existe no antes | | |
| ficha-episodios-fim | só existe no antes | | |
| ficha-serie | só existe no antes | | |
| grade-aberta | 24.957% | 19.502 | x 60–1919, y 0–1079 |
| grade-fim | 24.957% | 19.502 | x 60–1919, y 0–1079 |
| overdraw-inicio | 45.476% | 7.059 | x 0–1919, y 546–1037 |
| overdraw-servico | 91.196% | 23.425 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
