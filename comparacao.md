## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 966 | 1201 | +24% | ms |
| Arranque frio até ao Início utilizável | 966 | 1206 | +25% | ms |
| Arranque quente (Activity nova, processo vivo) | 358 | 0 | -100% | ms |
| Arranque quente até ao Início utilizável | 358 | — |  | ms |
| Abrir a página de serviço (Displayed) | 257 | — |  | ms |
| Página de serviço: 1ª imagem do destaque | 365 | — |  | ms |
| Abrir a ficha (Displayed) | 192 | — |  | ms |
| Ficha: meta pronta | 242 | — |  | ms |
| Início, tecla segurada: quadros desenhados | 553 | 0 | -100% |  |
| Início, tecla segurada: quadros lentos | 98.92 | 0.0 | -100% | % |
| Início, tecla segurada: tempo de quadro p50 | 44.0 | 4950.0 | +11150% | ms |
| Início, tecla segurada: p90 | 69.0 | 4950.0 | +7074% | ms |
| Início, tecla segurada: p95 | 77.0 | 4950.0 | +6329% | ms |
| Início, tecla segurada: p99 | 109.0 | 4950.0 | +4441% | ms |
| Início, tecla segurada: vsyncs perdidos | 181.0 | 0.0 | -100% |  |
| Início, tecla segurada: thread da tela lenta | 152.0 | 0.0 | -100% |  |
| Início, tecla segurada: envios de bitmap lentos | 12.0 | 0.0 | -100% |  |
| Início, tecla segurada: comandos de desenho lentos | 496.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 739 | 0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.86 | 0.0 | -100% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 65.0 | 4950.0 | +7515% | ms |
| Página do serviço, filas com tecla segurada: p90 | 105.0 | 4950.0 | +4614% | ms |
| Página do serviço, filas com tecla segurada: p95 | 117.0 | 4950.0 | +4131% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 4950.0 | +3200% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 417.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 285.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 35.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 729.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 198 | 0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 99.49 | 0.0 | -100% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 65.0 | 4950.0 | +7515% | ms |
| Página do serviço, 20 trocas de título: p90 | 89.0 | 4950.0 | +5462% | ms |
| Página do serviço, 20 trocas de título: p95 | 97.0 | 4950.0 | +5003% | ms |
| Página do serviço, 20 trocas de título: p99 | 129.0 | 4950.0 | +3737% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 122.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 83.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 3.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 188.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 256 | 0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.19 | 0.0 | -100% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 97.0 | 4950.0 | +5003% | ms |
| Ficha, 20 descidas à segunda página: p90 | 150.0 | 4950.0 | +3200% | ms |
| Ficha, 20 descidas à segunda página: p95 | 150.0 | 4950.0 | +3200% | ms |
| Ficha, 20 descidas à segunda página: p99 | 200.0 | 4950.0 | +2375% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 113.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 99.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 7.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 236.0 | 0.0 | -100% |  |
| Memória depois de 50 fichas: PSS total | 149739 | 52627 | -65% | KB |
| Memória depois de 50 fichas: heap Java | 19360 | 6688 | -65% | KB |
| Memória depois de 50 fichas: heap nativo | 105336 | 28704 | -73% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 467 | 128 | -73% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 7 | -22% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 0 | -100% |  |
| Rede nas fichas: endereços distintos | 34 | 0 | -100% |  |
| Rede nas fichas: pedidos repetidos | 16 | 0 | -100% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 29.39 | 69.93 | +138% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 1.79 | -80% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 1.57 | +1208% | % do ecrã |
| Overdraw inicio: 4x+ | 19.81 | 14.81 | -25% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 32.04 | 21.27 | -34% | % do ecrã |
| Overdraw servico: 3x | 0.0 | 0.38 |  | % do ecrã |
| Overdraw servico: 4x+ | 65.45 | 28.27 | -57% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 63.57 | 63.57 | +0% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 17.76 | 17.76 | +0% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | — |
| episodio | 1.0 / 1.0 (123 img, RGB_565) | — |
| poster | 1.0 / 1.0 (134 img, RGB_565) | — |
| spot | 1.0 / 1.0 (50 img, RGB_565) | — |

### StrictMode: de onde vêm as violações

- antes: {}
- depois: {}
- tipos antes: {}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]
- depois: []

Erros do próprio teste: antes []; depois ["D-pad: todas as filas da página do serviço: RuntimeError('a página do serviço não abriu')"]
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 12.881% | 8.318 | x 78–1803, y 256–984 |
| 02-inicio-servico3 | 26.708% | 19.279 | x 78–1919, y 2–984 |
| 03-inicio-continuar | 26.835% | 20.112 | x 78–1919, y 0–1043 |
| 04-servico-topo | 25.615% | 24.182 | x 56–1919, y 0–854 |
| 05-servico-fila1 | 41.792% | 41.273 | x 15–1919, y 0–1079 |
| 06-servico-fila1-item3 | 43.147% | 31.827 | x 56–1919, y 0–1079 |
| 07-servico-fila2-item2 | 45.778% | 41.928 | x 56–1919, y 0–1079 |
| 08-servico-fila3-item3 | 43.594% | 34.363 | x 56–1919, y 0–1079 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | só existe no antes | | |
| dpad-netflix_inicio-fim | 48.986% | 46.239 | x 56–1919, y 0–1079 |
| ficha-episodios | 62.309% | 56.236 | x 0–1919, y 0–829 |
| ficha-episodios-fim | 68.305% | 63.201 | x 0–1919, y 0–1046 |
| ficha-serie | 0.424% | 0.833 | x 888–1504, y 261–672 |
| grade-aberta | 54.916% | 52.596 | x 56–1919, y 0–1079 |
| grade-fim | 54.925% | 51.663 | x 56–1919, y 0–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 97.569% | 40.447 | x 0–1919, y 0–1079 |
| overdraw-servico | 99.319% | 57.010 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.000% | 0.005 | x 539–539, y 615–615 |
