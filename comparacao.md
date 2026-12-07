## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 953 | 805 | -16% | ms |
| Arranque frio até ao Início utilizável | 953 | 806 | -15% | ms |
| Arranque quente (Activity nova, processo vivo) | 281 | 216 | -23% | ms |
| Arranque quente até ao Início utilizável | 289 | 218 | -25% | ms |
| Abrir a página de serviço (Displayed) | 198 | 228 | +15% | ms |
| Página de serviço: 1ª imagem do destaque | 299 | 322 | +8% | ms |
| Abrir a ficha (Displayed) | 161 | 133 | -17% | ms |
| Ficha: meta pronta | 169 | 200 | +18% | ms |
| Início, tecla segurada: quadros desenhados | 511 | 657 | +29% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 98.02 | -2% | % |
| Início, tecla segurada: tempo de quadro p50 | 53.0 | 38.0 | -28% | ms |
| Início, tecla segurada: p90 | 85.0 | 61.0 | -28% | ms |
| Início, tecla segurada: p95 | 93.0 | 69.0 | -26% | ms |
| Início, tecla segurada: p99 | 117.0 | 93.0 | -21% | ms |
| Início, tecla segurada: vsyncs perdidos | 236.0 | 165.0 | -30% |  |
| Início, tecla segurada: thread da tela lenta | 165.0 | 166.0 | +1% |  |
| Início, tecla segurada: envios de bitmap lentos | 12.0 | 9.0 | -25% |  |
| Início, tecla segurada: comandos de desenho lentos | 510.0 | 496.0 | -3% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 772 | 854 | +11% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 98.83 | 99.3 | +0% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 73.0 | 61.0 | -16% | ms |
| Página do serviço, filas com tecla segurada: p90 | 113.0 | 93.0 | -18% | ms |
| Página do serviço, filas com tecla segurada: p95 | 125.0 | 105.0 | -16% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 129.0 | -14% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 409.0 | 464.0 | +13% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 279.0 | 346.0 | +24% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 32.0 | 30.0 | -6% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 708.0 | 817.0 | +15% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 195 | 206 | +6% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 95.63 | -4% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 65.0 | 57.0 | -12% | ms |
| Página do serviço, 20 trocas de título: p90 | 101.0 | 81.0 | -20% | ms |
| Página do serviço, 20 trocas de título: p95 | 113.0 | 89.0 | -21% | ms |
| Página do serviço, 20 trocas de título: p99 | 150.0 | 109.0 | -27% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 118.0 | 104.0 | -12% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 63.0 | 65.0 | +3% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 0.0 | 1.0 |  |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 192.0 | 182.0 | -5% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 80 | 274 | +242% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 1.25 | 92.7 | +7316% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 6.0 | 81.0 | +1250% | ms |
| Ficha, 20 descidas à segunda página: p90 | 9.0 | 150.0 | +1567% | ms |
| Ficha, 20 descidas à segunda página: p95 | 9.0 | 150.0 | +1567% | ms |
| Ficha, 20 descidas à segunda página: p99 | 81.0 | 200.0 | +147% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 0.0 | 127.0 |  |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 0.0 | 89.0 |  |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 0.0 | 2.0 |  |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 1.0 | 253.0 | +25200% |  |
| Memória depois de 50 fichas: PSS total | 107816 | 154399 | +43% | KB |
| Memória depois de 50 fichas: heap Java | 9816 | 21248 | +116% | KB |
| Memória depois de 50 fichas: heap nativo | 74252 | 110292 | +49% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 479 | 601 | +25% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 4 | +33% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 4 | +33% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 11 | +22% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 24 | 50 | +108% |  |
| Rede nas fichas: endereços distintos | 24 | 34 | +42% |  |
| Rede nas fichas: pedidos repetidos | 0 | 16 |  |  |
| StrictMode: violações na thread da tela | 250 | 0 | -100% |  |
| Overdraw inicio: overdraw 1x | 29.39 | 29.39 | +0% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 9.0 | +0% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 0.12 | +0% | % do ecrã |
| Overdraw inicio: 4x+ | 53.55 | 19.81 | -63% | % do ecrã |
| Overdraw servico: overdraw 1x | 9.94 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 2x | 13.84 | 34.47 | +149% | % do ecrã |
| Overdraw servico: 3x | 1.43 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 4x+ | 74.26 | 65.45 | -12% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 47.09 | 65.28 | +39% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 5.4 | 34.72 | +543% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | — | 1.0 / 1.0 (50 img, RGB_565) |
| episodio | — | 1.0 / 1.0 (107 img, RGB_565) |
| poster | 1.0 / 1.0 (13 img, RGB_565) | 1.0 / 1.0 (127 img, RGB_565) |
| spot | — | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {'tv.TvBase.onResume': 250}
- depois: {}
- tipos antes: {'android.os.strictmode.DiskReadViolation': 250}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: []
- depois: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 0.018% | 0.349 | x 1452–1698, y 266–381 |
| 02-inicio-servico3 | 0.000% | 0.065 |  |
| 03-inicio-continuar | 0.000% | 0.061 |  |
| 04-servico-topo | 27.489% | 25.717 | x 60–1919, y 0–1079 |
| 05-servico-fila1 | 2.431% | 2.469 | x 296–1919, y 27–931 |
| 06-servico-fila1-item3 | 2.426% | 2.051 | x 296–507, y 640–931 |
| 07-servico-fila2-item2 | 0.000% | 0.048 |  |
| 08-servico-fila3-item3 | 0.010% | 0.155 | x 806–1010, y 662–935 |
| 09-ficha-serie | 60.663% | 44.655 | x 0–1919, y 0–1079 |
| 10-ficha-filme | 40.454% | 34.994 | x 0–1919, y 0–1046 |
| dpad-disney_inicio-fim | 45.950% | 34.142 | x 56–1919, y 0–1079 |
| dpad-netflix_inicio-fim | 41.996% | 32.926 | x 56–1919, y 0–1079 |
| ficha-episodios | 60.509% | 71.599 | x 0–1919, y 0–1079 |
| ficha-episodios-fim | 63.174% | 52.867 | x 0–1919, y 0–1079 |
| ficha-serie | 60.660% | 44.729 | x 0–1919, y 0–1079 |
| grade-aberta | 0.083% | 0.631 | x 58–1805, y 591–1079 |
| grade-fim | 32.692% | 31.381 | x 58–1846, y 146–1079 |
| overdraw-ficha | 100.000% | 61.564 | x 0–1919, y 0–1079 |
| overdraw-inicio | 44.874% | 10.517 | x 0–1919, y 0–545 |
| overdraw-servico | 89.984% | 45.912 | x 0–1919, y 0–971 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
