## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1130 | 1186 | +5% | ms |
| Arranque frio até ao Início utilizável | 1130 | 1190 | +5% | ms |
| Arranque quente (Activity nova, processo vivo) | 380 | 467 | +23% | ms |
| Arranque quente até ao Início utilizável | 380 | 467 | +23% | ms |
| Abrir a página de serviço (Displayed) | 288 | 365 | +27% | ms |
| Página de serviço: 1ª imagem do destaque | 404 | 501 | +24% | ms |
| Abrir a ficha (Displayed) | 187 | 177 | -5% | ms |
| Ficha: meta pronta | 185 | 236 | +28% | ms |
| Início, tecla segurada: quadros desenhados | 495 | 502 | +1% |  |
| Início, tecla segurada: quadros lentos | 99.19 | 99.4 | +0% | % |
| Início, tecla segurada: tempo de quadro p50 | 53.0 | 53.0 | +0% | ms |
| Início, tecla segurada: p90 | 77.0 | 85.0 | +10% | ms |
| Início, tecla segurada: p95 | 85.0 | 93.0 | +9% | ms |
| Início, tecla segurada: p99 | 113.0 | 121.0 | +7% | ms |
| Início, tecla segurada: vsyncs perdidos | 214.0 | 212.0 | -1% |  |
| Início, tecla segurada: thread da tela lenta | 176.0 | 169.0 | -4% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 10.0 | +43% |  |
| Início, tecla segurada: comandos de desenho lentos | 469.0 | 486.0 | +4% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 691 | 686 | -1% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 100.0 | 100.0 | +0% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 77.0 | 77.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p90 | 117.0 | 117.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p95 | 133.0 | 150.0 | +13% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 398.0 | 389.0 | -2% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 255.0 | 265.0 | +4% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 41.0 | 42.0 | +2% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 684.0 | 677.0 | -1% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 180 | 179 | -1% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 100.0 | +0% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 73.0 | 73.0 | +0% | ms |
| Página do serviço, 20 trocas de título: p90 | 109.0 | 101.0 | -7% | ms |
| Página do serviço, 20 trocas de título: p95 | 121.0 | 109.0 | -10% | ms |
| Página do serviço, 20 trocas de título: p99 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 110.0 | 111.0 | +1% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 71.0 | 69.0 | -3% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 6.0 | 3.0 | -50% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 179.0 | 177.0 | -1% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 251 | 255 | +2% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.03 | 92.16 | +0% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 101.0 | 105.0 | +4% | ms |
| Ficha, 20 descidas à segunda página: p90 | 150.0 | 200.0 | +33% | ms |
| Ficha, 20 descidas à segunda página: p95 | 200.0 | 200.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p99 | 200.0 | 250.0 | +25% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 119.0 | 125.0 | +5% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 83.0 | 85.0 | +2% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 3.0 | 2.0 | -33% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 231.0 | 235.0 | +2% |  |
| Memória depois de 50 fichas: PSS total | 142026 | 143090 | +1% | KB |
| Memória depois de 50 fichas: heap Java | 19044 | 19268 | +1% | KB |
| Memória depois de 50 fichas: heap nativo | 102204 | 102316 | +0% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 467 | 517 | +11% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 3 | +0% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 3 | +0% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 9 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 51 | 50 | -2% |  |
| Rede nas fichas: endereços distintos | 34 | 33 | -3% |  |
| Rede nas fichas: pedidos repetidos | 17 | 17 | +0% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 79.69 | 29.33 | -63% | % do ecrã |
| Overdraw inicio: 2x | 12.41 | 4.83 | -61% | % do ecrã |
| Overdraw inicio: 3x | 0.1 | 0.39 | +290% | % do ecrã |
| Overdraw inicio: 4x+ | 5.75 | 21.38 | +272% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 32.4 | 26.11 | -19% | % do ecrã |
| Overdraw servico: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 4x+ | 65.45 | 65.45 | +0% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 63.57 | 63.57 | +0% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 17.76 | 17.76 | +0% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |
| episodio | 1.0 / 1.0 (122 img, RGB_565) | 1.0 / 1.0 (129 img, RGB_565) |
| poster | 1.0 / 1.0 (149 img, RGB_565) | 1.0 / 1.0 (135 img, RGB_565) |
| spot | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {}
- depois: {}
- tipos antes: {}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: [['v3-cinemeta.strem.io/catalog/series/top/genre=Thriller.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['v3-cinemeta.strem.io/catalog/series/top/genre=Action.json', 2], ['v3-cinemeta.strem.io/catalog/series/top/genre=Adventure.json', 2], ['v3-cinemeta.strem.io/meta/series/tt21097264.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2]]
- depois: [['v3-cinemeta.strem.io/catalog/series/top/genre=Thriller.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['v3-cinemeta.strem.io/catalog/series/top/genre=Action.json', 2], ['v3-cinemeta.strem.io/catalog/series/top/genre=Adventure.json', 2], ['v3-cinemeta.strem.io/meta/series/tt21097264.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2]]

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 14.269% | 8.977 | x 78–1803, y 256–1021 |
| 02-inicio-servico3 | 14.255% | 9.288 | x 96–1803, y 255–1021 |
| 03-inicio-continuar | 13.862% | 8.873 | x 96–1803, y 255–1026 |
| 04-servico-topo | 25.947% | 21.095 | x 56–1919, y 0–1079 |
| 05-servico-fila1 | 1.713% | 1.541 | x 50–1069, y 38–958 |
| 06-servico-fila1-item3 | 1.733% | 1.548 | x 56–1069, y 38–958 |
| 07-servico-fila2-item2 | 1.761% | 1.206 | x 56–1919, y 38–1079 |
| 08-servico-fila3-item3 | 38.629% | 28.600 | x 56–1919, y 0–971 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | 31.653% | 25.727 | x 56–1919, y 34–1079 |
| dpad-netflix_inicio-fim | 0.828% | 0.620 | x 56–1069, y 38–103 |
| ficha-episodios | 0.000% | 0.000 |  |
| ficha-episodios-fim | 0.000% | 0.000 |  |
| ficha-serie | 0.000% | 0.000 |  |
| grade-aberta | 33.320% | 28.251 | x 44–1839, y 32–1079 |
| grade-fim | 48.360% | 48.864 | x 44–1919, y 0–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 89.941% | 44.239 | x 0–1919, y 0–1037 |
| overdraw-servico | 29.791% | 7.678 | x 0–671, y 0–971 |
| pesquisa-resultados | 0.000% | 0.000 |  |
