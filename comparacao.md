## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 599 | 783 | +31% | ms |
| Arranque frio até ao Início utilizável | 600 | 785 | +31% | ms |
| Arranque quente (Activity nova, processo vivo) | 219 | 165 | -25% | ms |
| Arranque quente até ao Início utilizável | 219 | 184 | -16% | ms |
| Abrir a página de serviço (Displayed) | 169 | 192 | +14% | ms |
| Página de serviço: 1ª imagem do destaque | 236 | 255 | +8% | ms |
| Abrir a ficha (Displayed) | 106 | 131 | +24% | ms |
| Ficha: meta pronta | 121 | 123 | +2% | ms |
| Início, tecla segurada: quadros desenhados | 764 | 742 | -3% |  |
| Início, tecla segurada: quadros lentos | 92.02 | 91.91 | -0% | % |
| Início, tecla segurada: tempo de quadro p50 | 29.0 | 30.0 | +3% | ms |
| Início, tecla segurada: p90 | 46.0 | 48.0 | +4% | ms |
| Início, tecla segurada: p95 | 53.0 | 57.0 | +8% | ms |
| Início, tecla segurada: p99 | 73.0 | 69.0 | -5% | ms |
| Início, tecla segurada: vsyncs perdidos | 63.0 | 82.0 | +30% |  |
| Início, tecla segurada: thread da tela lenta | 87.0 | 107.0 | +23% |  |
| Início, tecla segurada: envios de bitmap lentos | 10.0 | 4.0 | -60% |  |
| Início, tecla segurada: comandos de desenho lentos | 363.0 | 381.0 | +5% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 998 | 1000 | +0% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 96.69 | 96.9 | +0% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 48.0 | 48.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p90 | 77.0 | 77.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p95 | 85.0 | 85.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p99 | 105.0 | 101.0 | -4% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 471.0 | 453.0 | -4% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 363.0 | 334.0 | -8% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 25.0 | 26.0 | +4% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 848.0 | 826.0 | -3% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 237 | 244 | +3% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 94.94 | 94.67 | -0% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 44.0 | 44.0 | +0% | ms |
| Página do serviço, 20 trocas de título: p90 | 69.0 | 69.0 | +0% | ms |
| Página do serviço, 20 trocas de título: p95 | 77.0 | 73.0 | -5% | ms |
| Página do serviço, 20 trocas de título: p99 | 97.0 | 89.0 | -8% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 84.0 | 100.0 | +19% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 61.0 | 76.0 | +25% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 5.0 | 2.0 | -60% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 173.0 | 184.0 | +6% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 304 | 299 | -2% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 93.42 | 93.31 | -0% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 73.0 | 81.0 | +11% | ms |
| Ficha, 20 descidas à segunda página: p90 | 121.0 | 117.0 | -3% | ms |
| Ficha, 20 descidas à segunda página: p95 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p99 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 149.0 | 153.0 | +3% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 100.0 | 89.0 | -11% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 2.0 | 3.0 | +50% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 283.0 | 278.0 | -2% |  |
| Memória depois de 50 fichas: PSS total | 142272 | 142473 | +0% | KB |
| Memória depois de 50 fichas: heap Java | 19300 | 19124 | -1% | KB |
| Memória depois de 50 fichas: heap nativo | 101356 | 101576 | +0% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 502 | 457 | -9% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 3 | +0% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 3 | +0% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 9 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 51 | +2% |  |
| Rede nas fichas: endereços distintos | 34 | 35 | +3% |  |
| Rede nas fichas: pedidos repetidos | 16 | 16 | +0% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 29.39 | 29.34 | -0% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 4.83 | -46% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 0.41 | +242% | % do ecrã |
| Overdraw inicio: 4x+ | 19.81 | 20.79 | +5% | % do ecrã |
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
| episodio | 1.0 / 1.0 (117 img, RGB_565) | 1.0 / 1.0 (113 img, RGB_565) |
| poster | 1.0 / 1.0 (125 img, RGB_565) | 1.0 / 1.0 (130 img, RGB_565) |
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
| 04-servico-topo | 22.585% | 19.123 | x 56–1919, y 0–851 |
| 05-servico-fila1 | 0.720% | 0.562 | x 56–1048, y 39–103 |
| 06-servico-fila1-item3 | 0.720% | 0.568 | x 56–1048, y 39–103 |
| 07-servico-fila2-item2 | 1.571% | 2.193 | x 56–1048, y 39–291 |
| 08-servico-fila3-item3 | 0.720% | 0.566 | x 56–1048, y 39–103 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | 30.708% | 24.846 | x 56–1919, y 37–1079 |
| dpad-netflix_inicio-fim | 0.719% | 0.556 | x 56–1048, y 39–103 |
| ficha-episodios | 0.000% | 0.000 |  |
| ficha-episodios-fim | 6.320% | 7.370 | x 583–1754, y 676–993 |
| ficha-serie | 0.000% | 0.000 |  |
| grade-aberta | 13.845% | 7.960 | x 56–1919, y 0–851 |
| grade-fim | 36.137% | 36.996 | x 56–1847, y 39–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 13.002% | 6.795 | x 78–1803, y 255–797 |
| overdraw-servico | 0.438% | 3.529 | x 60–647, y 47–103 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
