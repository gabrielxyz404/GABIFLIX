## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 694 | 768 | +11% | ms |
| Arranque frio até ao Início utilizável | 710 | 769 | +8% | ms |
| Arranque quente (Activity nova, processo vivo) | 268 | 0 | -100% | ms |
| Arranque quente até ao Início utilizável | 268 | — |  | ms |
| Abrir a página de serviço (Displayed) | 226 | — |  | ms |
| Página de serviço: 1ª imagem do destaque | 321 | — |  | ms |
| Abrir a ficha (Displayed) | 141 | — |  | ms |
| Ficha: meta pronta | 138 | — |  | ms |
| Início, tecla segurada: quadros desenhados | 701 | 0 | -100% |  |
| Início, tecla segurada: quadros lentos | 95.29 | 0.0 | -100% | % |
| Início, tecla segurada: tempo de quadro p50 | 32.0 | 4950.0 | +15369% | ms |
| Início, tecla segurada: p90 | 53.0 | 4950.0 | +9240% | ms |
| Início, tecla segurada: p95 | 61.0 | 4950.0 | +8015% | ms |
| Início, tecla segurada: p99 | 77.0 | 4950.0 | +6329% | ms |
| Início, tecla segurada: vsyncs perdidos | 94.0 | 0.0 | -100% |  |
| Início, tecla segurada: thread da tela lenta | 123.0 | 0.0 | -100% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 0.0 | -100% |  |
| Início, tecla segurada: comandos de desenho lentos | 421.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 947 | 0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 97.78 | 0.0 | -100% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 53.0 | 4950.0 | +9240% | ms |
| Página do serviço, filas com tecla segurada: p90 | 85.0 | 4950.0 | +5724% | ms |
| Página do serviço, filas com tecla segurada: p95 | 93.0 | 4950.0 | +5223% | ms |
| Página do serviço, filas com tecla segurada: p99 | 113.0 | 4950.0 | +4281% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 478.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 356.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 28.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 848.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 212 | 0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 97.17 | 0.0 | -100% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 53.0 | 4950.0 | +9240% | ms |
| Página do serviço, 20 trocas de título: p90 | 77.0 | 4950.0 | +6329% | ms |
| Página do serviço, 20 trocas de título: p95 | 97.0 | 4950.0 | +5003% | ms |
| Página do serviço, 20 trocas de título: p99 | 113.0 | 4950.0 | +4281% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 108.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 74.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 5.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 186.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 293 | 0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 93.17 | 0.0 | -100% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 85.0 | 4950.0 | +5724% | ms |
| Ficha, 20 descidas à segunda página: p90 | 133.0 | 4950.0 | +3622% | ms |
| Ficha, 20 descidas à segunda página: p95 | 150.0 | 4950.0 | +3200% | ms |
| Ficha, 20 descidas à segunda página: p99 | 150.0 | 4950.0 | +3200% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 149.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 83.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 1.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 273.0 | 0.0 | -100% |  |
| Memória depois de 50 fichas: PSS total | 165065 | 67820 | -59% | KB |
| Memória depois de 50 fichas: heap Java | 21636 | 7984 | -63% | KB |
| Memória depois de 50 fichas: heap nativo | 116620 | 42800 | -63% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 660 | 128 | -81% |  |
| Memória depois de 50 fichas: ViewRootImpl | 4 | 2 | -50% |  |
| Memória depois de 50 fichas: Activities vivas | 4 | 2 | -50% |  |
| Memória depois de 50 fichas: AppContexts | 11 | 7 | -36% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 0 | -100% |  |
| Rede nas fichas: endereços distintos | 34 | 0 | -100% |  |
| Rede nas fichas: pedidos repetidos | 16 | 0 | -100% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 69.75 | 29.59 | -58% | % do ecrã |
| Overdraw inicio: 2x | 12.3 | 0.0 | -100% | % do ecrã |
| Overdraw inicio: 3x | 1.52 | 0.82 | -46% | % do ecrã |
| Overdraw inicio: 4x+ | 5.77 | 23.92 | +315% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 34.47 | 26.08 | -24% | % do ecrã |
| Overdraw servico: 3x | 0.0 | 0.26 |  | % do ecrã |
| Overdraw servico: 4x+ | 65.45 | 72.42 | +11% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 63.57 | 63.57 | +0% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 17.76 | 17.76 | +0% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | — |
| episodio | 1.0 / 1.0 (118 img, RGB_565) | — |
| poster | 1.0 / 1.0 (130 img, RGB_565) | — |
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
| 01-inicio-servico0 | 5.329% | 3.979 | x 78–1803, y 249–984 |
| 02-inicio-servico3 | 19.183% | 14.925 | x 78–1919, y 2–984 |
| 03-inicio-continuar | 19.280% | 15.755 | x 78–1919, y 0–1043 |
| 04-servico-topo | 23.515% | 16.965 | x 56–1919, y 0–800 |
| 05-servico-fila1 | 41.783% | 41.245 | x 15–1919, y 0–1079 |
| 06-servico-fila1-item3 | 43.096% | 31.757 | x 56–1919, y 0–1079 |
| 07-servico-fila2-item2 | 45.699% | 41.884 | x 56–1919, y 0–1079 |
| 08-servico-fila3-item3 | 43.595% | 34.319 | x 56–1919, y 0–1079 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | só existe no antes | | |
| dpad-netflix_inicio-fim | 27.725% | 28.299 | x 56–1919, y 36–1079 |
| ficha-episodios | 62.309% | 56.236 | x 0–1919, y 0–829 |
| ficha-episodios-fim | 68.338% | 63.232 | x 0–1919, y 0–1046 |
| ficha-serie | 0.424% | 0.833 | x 888–1504, y 261–672 |
| grade-aberta | 55.162% | 52.654 | x 56–1919, y 0–1079 |
| grade-fim | 50.745% | 43.889 | x 56–1919, y 0–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 91.976% | 35.088 | x 0–1919, y 0–1079 |
| overdraw-servico | 93.847% | 38.297 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.000% | 0.000 |  |
