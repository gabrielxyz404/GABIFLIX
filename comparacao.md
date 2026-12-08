## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1029 | 1120 | +9% | ms |
| Arranque frio até ao Início utilizável | 1032 | 1134 | +10% | ms |
| Arranque quente (Activity nova, processo vivo) | 341 | 429 | +26% | ms |
| Arranque quente até ao Início utilizável | 341 | 429 | +26% | ms |
| Abrir a página de serviço (Displayed) | 267 | 273 | +2% | ms |
| Página de serviço: 1ª imagem do destaque | 372 | 385 | +3% | ms |
| Abrir a ficha (Displayed) | 166 | 176 | +6% | ms |
| Ficha: meta pronta | 180 | 167 | -7% | ms |
| Início, tecla segurada: quadros desenhados | 583 | 572 | -2% |  |
| Início, tecla segurada: quadros lentos | 98.97 | 98.6 | -0% | % |
| Início, tecla segurada: tempo de quadro p50 | 44.0 | 42.0 | -5% | ms |
| Início, tecla segurada: p90 | 65.0 | 73.0 | +12% | ms |
| Início, tecla segurada: p95 | 73.0 | 81.0 | +11% | ms |
| Início, tecla segurada: p99 | 93.0 | 109.0 | +17% | ms |
| Início, tecla segurada: vsyncs perdidos | 197.0 | 174.0 | -12% |  |
| Início, tecla segurada: thread da tela lenta | 143.0 | 130.0 | -9% |  |
| Início, tecla segurada: envios de bitmap lentos | 10.0 | 9.0 | -10% |  |
| Início, tecla segurada: comandos de desenho lentos | 511.0 | 496.0 | -3% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 756 | 760 | +1% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.74 | 100.0 | +0% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 69.0 | 69.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p90 | 105.0 | 105.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p95 | 117.0 | 113.0 | -3% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 438.0 | 443.0 | +1% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 296.0 | 296.0 | +0% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 39.0 | 31.0 | -21% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 738.0 | 744.0 | +1% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 191 | 195 | +2% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 98.95 | 98.46 | -0% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 61.0 | 65.0 | +7% | ms |
| Página do serviço, 20 trocas de título: p90 | 89.0 | 89.0 | +0% | ms |
| Página do serviço, 20 trocas de título: p95 | 101.0 | 97.0 | -4% | ms |
| Página do serviço, 20 trocas de título: p99 | 125.0 | 113.0 | -10% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 110.0 | 126.0 | +15% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 63.0 | 69.0 | +10% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 2.0 | 3.0 | +50% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 178.0 | 188.0 | +6% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 255 | 257 | +1% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.16 | 92.61 | +0% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 89.0 | 89.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p90 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p95 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p99 | 200.0 | 200.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 112.0 | 117.0 | +4% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 86.0 | 88.0 | +2% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 3.0 | 5.0 | +67% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 235.0 | 237.0 | +1% |  |
| Memória depois de 50 fichas: PSS total | 141532 | 159048 | +12% | KB |
| Memória depois de 50 fichas: heap Java | 19204 | 21404 | +11% | KB |
| Memória depois de 50 fichas: heap nativo | 101532 | 114692 | +13% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 467 | 639 | +37% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 4 | +33% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 4 | +33% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 11 | +22% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 50 | +0% |  |
| Rede nas fichas: endereços distintos | 34 | 34 | +0% |  |
| Rede nas fichas: pedidos repetidos | 16 | 16 | +0% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 29.39 | 69.38 | +136% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 12.62 | +40% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 1.59 | +1225% | % do ecrã |
| Overdraw inicio: 4x+ | 19.81 | 4.03 | -80% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 32.04 | 32.16 | +0% | % do ecrã |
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
| episodio | 1.0 / 1.0 (114 img, RGB_565) | 1.0 / 1.0 (120 img, RGB_565) |
| poster | 1.0 / 1.0 (129 img, RGB_565) | 1.0 / 1.0 (130 img, RGB_565) |
| spot | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {}
- depois: {}
- tipos antes: {}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]
- depois: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 12.834% | 7.943 | x 78–1803, y 256–797 |
| 02-inicio-servico3 | 12.817% | 8.262 | x 96–1803, y 255–797 |
| 03-inicio-continuar | 12.383% | 7.796 | x 96–1803, y 255–780 |
| 04-servico-topo | 23.484% | 16.997 | x 56–1919, y 0–800 |
| 05-servico-fila1 | 0.720% | 0.563 | x 56–1048, y 39–103 |
| 06-servico-fila1-item3 | 0.720% | 0.568 | x 56–1048, y 39–103 |
| 07-servico-fila2-item2 | 0.719% | 0.564 | x 56–1048, y 39–103 |
| 08-servico-fila3-item3 | 0.720% | 0.566 | x 56–1048, y 39–103 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | 29.727% | 25.229 | x 56–1919, y 37–1079 |
| dpad-netflix_inicio-fim | 0.719% | 0.557 | x 56–1048, y 39–103 |
| ficha-episodios | 0.000% | 0.000 |  |
| ficha-episodios-fim | 0.000% | 0.000 |  |
| ficha-serie | 0.000% | 0.000 |  |
| grade-aberta | 1.367% | 0.801 | x 56–1048, y 32–104 |
| grade-fim | 4.093% | 6.244 | x 56–1096, y 39–472 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 94.860% | 33.320 | x 0–1919, y 0–1079 |
| overdraw-servico | 0.487% | 1.085 | x 56–647, y 38–103 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
