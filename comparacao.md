## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 618 | 877 | +42% | ms |
| Arranque frio até ao Início utilizável | 628 | 881 | +40% | ms |
| Arranque quente (Activity nova, processo vivo) | 222 | 253 | +14% | ms |
| Arranque quente até ao Início utilizável | 222 | 255 | +15% | ms |
| Abrir a página de serviço (Displayed) | 168 | 221 | +32% | ms |
| Página de serviço: 1ª imagem do destaque | 236 | 301 | +28% | ms |
| Abrir a ficha (Displayed) | 113 | 138 | +22% | ms |
| Ficha: meta pronta | 118 | 129 | +9% | ms |
| Início, tecla segurada: quadros desenhados | 785 | 639 | -19% |  |
| Início, tecla segurada: quadros lentos | 93.12 | 99.22 | +7% | % |
| Início, tecla segurada: tempo de quadro p50 | 30.0 | 36.0 | +20% | ms |
| Início, tecla segurada: p90 | 46.0 | 61.0 | +33% | ms |
| Início, tecla segurada: p95 | 53.0 | 65.0 | +23% | ms |
| Início, tecla segurada: p99 | 69.0 | 81.0 | +17% | ms |
| Início, tecla segurada: vsyncs perdidos | 65.0 | 151.0 | +132% |  |
| Início, tecla segurada: thread da tela lenta | 123.0 | 161.0 | +31% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 5.0 | -29% |  |
| Início, tecla segurada: comandos de desenho lentos | 387.0 | 495.0 | +28% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 999 | 933 | -7% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 97.0 | 98.18 | +1% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 48.0 | 53.0 | +10% | ms |
| Página do serviço, filas com tecla segurada: p90 | 77.0 | 85.0 | +10% | ms |
| Página do serviço, filas com tecla segurada: p95 | 85.0 | 93.0 | +9% | ms |
| Página do serviço, filas com tecla segurada: p99 | 105.0 | 113.0 | +8% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 445.0 | 492.0 | +11% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 334.0 | 360.0 | +8% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 28.0 | 31.0 | +11% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 830.0 | 825.0 | -1% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 241 | 231 | -4% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 93.78 | 96.1 | +2% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 44.0 | 48.0 | +9% | ms |
| Página do serviço, 20 trocas de título: p90 | 65.0 | 69.0 | +6% | ms |
| Página do serviço, 20 trocas de título: p95 | 73.0 | 77.0 | +5% | ms |
| Página do serviço, 20 trocas de título: p99 | 89.0 | 89.0 | +0% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 84.0 | 99.0 | +18% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 76.0 | 61.0 | -20% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 5.0 | 4.0 | -20% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 174.0 | 182.0 | +5% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 306 | 296 | -3% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 93.46 | 93.24 | -0% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 81.0 | 73.0 | -10% | ms |
| Ficha, 20 descidas à segunda página: p90 | 121.0 | 121.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p95 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p99 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 160.0 | 144.0 | -10% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 99.0 | 96.0 | -3% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 6.0 | 4.0 | -33% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 285.0 | 276.0 | -3% |  |
| Memória depois de 50 fichas: PSS total | 160175 | 144175 | -10% | KB |
| Memória depois de 50 fichas: heap Java | 21584 | 19320 | -10% | KB |
| Memória depois de 50 fichas: heap nativo | 111840 | 103580 | -7% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 660 | 516 | -22% |  |
| Memória depois de 50 fichas: ViewRootImpl | 4 | 3 | -25% |  |
| Memória depois de 50 fichas: Activities vivas | 4 | 3 | -25% |  |
| Memória depois de 50 fichas: AppContexts | 11 | 9 | -18% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 50 | +0% |  |
| Rede nas fichas: endereços distintos | 34 | 34 | +0% |  |
| Rede nas fichas: pedidos repetidos | 16 | 16 | +0% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 79.69 | 79.95 | +0% | % do ecrã |
| Overdraw inicio: 2x | 14.75 | 0.0 | -100% | % do ecrã |
| Overdraw inicio: 3x | 0.09 | 0.16 | +78% | % do ecrã |
| Overdraw inicio: 4x+ | 4.18 | 17.85 | +327% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 34.47 | 34.47 | +0% | % do ecrã |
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
| episodio | 1.0 / 1.0 (116 img, RGB_565) | 1.0 / 1.0 (112 img, RGB_565) |
| poster | 1.0 / 1.0 (133 img, RGB_565) | 1.0 / 1.0 (131 img, RGB_565) |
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
| 01-inicio-servico0 | 12.835% | 8.002 | x 78–1803, y 256–797 |
| 02-inicio-servico3 | 12.823% | 8.321 | x 96–1803, y 255–797 |
| 03-inicio-continuar | 12.384% | 7.856 | x 96–1803, y 255–780 |
| 04-servico-topo | 0.719% | 0.840 | x 56–1048, y 39–103 |
| 05-servico-fila1 | 0.721% | 0.992 | x 56–1919, y 27–436 |
| 06-servico-fila1-item3 | 0.720% | 0.568 | x 56–1048, y 39–103 |
| 07-servico-fila2-item2 | 1.571% | 2.193 | x 56–1048, y 39–291 |
| 08-servico-fila3-item3 | 0.720% | 0.566 | x 56–1048, y 39–103 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | 30.708% | 24.846 | x 56–1919, y 37–1079 |
| dpad-netflix_inicio-fim | 0.719% | 0.556 | x 56–1048, y 39–103 |
| ficha-episodios | 0.000% | 0.000 |  |
| ficha-episodios-fim | 0.000% | 0.000 |  |
| ficha-serie | 0.000% | 0.000 |  |
| grade-aberta | 1.367% | 0.802 | x 56–1048, y 32–104 |
| grade-fim | 48.364% | 39.704 | x 56–1919, y 0–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 15.768% | 17.933 | x 78–1803, y 255–1037 |
| overdraw-servico | 0.391% | 0.155 | x 60–647, y 41–103 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
