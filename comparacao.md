## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 920 | 1228 | +33% | ms |
| Arranque frio até ao Início utilizável | 921 | 1237 | +34% | ms |
| Arranque quente (Activity nova, processo vivo) | 297 | 0 | -100% | ms |
| Arranque quente até ao Início utilizável | 298 | — |  | ms |
| Abrir a página de serviço (Displayed) | 361 | — |  | ms |
| Página de serviço: 1ª imagem do destaque | 474 | — |  | ms |
| Abrir a ficha (Displayed) | 155 | — |  | ms |
| Ficha: meta pronta | 213 | — |  | ms |
| Início, tecla segurada: quadros desenhados | 581 | 0 | -100% |  |
| Início, tecla segurada: quadros lentos | 98.62 | 0.0 | -100% | % |
| Início, tecla segurada: tempo de quadro p50 | 42.0 | 4950.0 | +11686% | ms |
| Início, tecla segurada: p90 | 69.0 | 4950.0 | +7074% | ms |
| Início, tecla segurada: p95 | 77.0 | 4950.0 | +6329% | ms |
| Início, tecla segurada: p99 | 105.0 | 4950.0 | +4614% | ms |
| Início, tecla segurada: vsyncs perdidos | 184.0 | 0.0 | -100% |  |
| Início, tecla segurada: thread da tela lenta | 145.0 | 0.0 | -100% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 0.0 | -100% |  |
| Início, tecla segurada: comandos de desenho lentos | 505.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 735 | 0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.86 | 0.0 | -100% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 69.0 | 4950.0 | +7074% | ms |
| Página do serviço, filas com tecla segurada: p90 | 105.0 | 4950.0 | +4614% | ms |
| Página do serviço, filas com tecla segurada: p95 | 117.0 | 4950.0 | +4131% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 4950.0 | +3200% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 410.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 278.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 23.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 714.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 196 | 0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 99.49 | 0.0 | -100% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 65.0 | 4950.0 | +7515% | ms |
| Página do serviço, 20 trocas de título: p90 | 85.0 | 4950.0 | +5724% | ms |
| Página do serviço, 20 trocas de título: p95 | 93.0 | 4950.0 | +5223% | ms |
| Página do serviço, 20 trocas de título: p99 | 117.0 | 4950.0 | +4131% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 114.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 69.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 5.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 184.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 257 | 0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.22 | 0.0 | -100% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 93.0 | 4950.0 | +5223% | ms |
| Ficha, 20 descidas à segunda página: p90 | 150.0 | 4950.0 | +3200% | ms |
| Ficha, 20 descidas à segunda página: p95 | 150.0 | 4950.0 | +3200% | ms |
| Ficha, 20 descidas à segunda página: p99 | 200.0 | 4950.0 | +2375% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 118.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 99.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 5.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 237.0 | 0.0 | -100% |  |
| Memória depois de 50 fichas: PSS total | 149238 | 54419 | -64% | KB |
| Memória depois de 50 fichas: heap Java | 19236 | 6692 | -65% | KB |
| Memória depois de 50 fichas: heap nativo | 104004 | 30412 | -71% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 408 | 128 | -69% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 7 | -22% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 0 | -100% |  |
| Rede nas fichas: endereços distintos | 34 | 0 | -100% |  |
| Rede nas fichas: pedidos repetidos | 16 | 0 | -100% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 29.39 | 69.93 | +138% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 0.57 | -94% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 1.57 | +1208% | % do ecrã |
| Overdraw inicio: 4x+ | 19.81 | 14.79 | -25% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 32.04 | 21.23 | -34% | % do ecrã |
| Overdraw servico: 3x | 0.0 | 0.26 |  | % do ecrã |
| Overdraw servico: 4x+ | 65.45 | 73.33 | +12% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 63.57 | 63.57 | +0% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 17.76 | 17.76 | +0% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | — |
| episodio | 1.0 / 1.0 (116 img, RGB_565) | — |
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
| 01-inicio-servico0 | 12.867% | 8.194 | x 78–1803, y 256–984 |
| 02-inicio-servico3 | 26.673% | 19.154 | x 78–1919, y 2–984 |
| 03-inicio-continuar | 26.801% | 19.987 | x 78–1919, y 0–1043 |
| 04-servico-topo | 0.634% | 0.537 | x 56–721, y 38–103 |
| 05-servico-fila1 | 16.816% | 17.642 | x 15–1919, y 38–1079 |
| 06-servico-fila1-item3 | 45.249% | 39.403 | x 56–1919, y 0–1079 |
| 07-servico-fila2-item2 | 50.633% | 47.554 | x 56–1919, y 0–1079 |
| 08-servico-fila3-item3 | 49.151% | 42.026 | x 56–1919, y 0–1079 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | só existe no antes | | |
| dpad-netflix_inicio-fim | 48.989% | 46.252 | x 56–1919, y 0–1079 |
| ficha-episodios | 62.309% | 56.236 | x 0–1919, y 0–829 |
| ficha-episodios-fim | 68.331% | 63.227 | x 0–1919, y 0–1046 |
| ficha-serie | 0.424% | 0.833 | x 888–1504, y 261–672 |
| grade-aberta | 55.270% | 52.773 | x 56–1919, y 0–1079 |
| grade-fim | 51.137% | 48.874 | x 56–1919, y 0–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 97.569% | 39.410 | x 0–1919, y 0–1079 |
| overdraw-servico | 94.228% | 45.905 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
