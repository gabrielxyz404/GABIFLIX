## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 949 | 1207 | +27% | ms |
| Arranque frio até ao Início utilizável | 956 | 1207 | +26% | ms |
| Arranque quente (Activity nova, processo vivo) | 315 | 0 | -100% | ms |
| Arranque quente até ao Início utilizável | 315 | — |  | ms |
| Abrir a página de serviço (Displayed) | 281 | — |  | ms |
| Página de serviço: 1ª imagem do destaque | 439 | — |  | ms |
| Abrir a ficha (Displayed) | 191 | — |  | ms |
| Ficha: meta pronta | 223 | — |  | ms |
| Início, tecla segurada: quadros desenhados | 507 | 0 | -100% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 0.0 | -100% | % |
| Início, tecla segurada: tempo de quadro p50 | 48.0 | 4950.0 | +10212% | ms |
| Início, tecla segurada: p90 | 81.0 | 4950.0 | +6011% | ms |
| Início, tecla segurada: p95 | 89.0 | 4950.0 | +5462% | ms |
| Início, tecla segurada: p99 | 105.0 | 4950.0 | +4614% | ms |
| Início, tecla segurada: vsyncs perdidos | 202.0 | 0.0 | -100% |  |
| Início, tecla segurada: thread da tela lenta | 175.0 | 0.0 | -100% |  |
| Início, tecla segurada: envios de bitmap lentos | 11.0 | 0.0 | -100% |  |
| Início, tecla segurada: comandos de desenho lentos | 478.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 711 | 0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 100.0 | 0.0 | -100% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 73.0 | 4950.0 | +6681% | ms |
| Página do serviço, filas com tecla segurada: p90 | 113.0 | 4950.0 | +4281% | ms |
| Página do serviço, filas com tecla segurada: p95 | 125.0 | 4950.0 | +3860% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 4950.0 | +3200% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 410.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 291.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 46.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 693.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 180 | 0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 0.0 | -100% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 73.0 | 4950.0 | +6681% | ms |
| Página do serviço, 20 trocas de título: p90 | 97.0 | 4950.0 | +5003% | ms |
| Página do serviço, 20 trocas de título: p95 | 105.0 | 4950.0 | +4614% | ms |
| Página do serviço, 20 trocas de título: p99 | 125.0 | 4950.0 | +3860% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 112.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 73.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 9.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 176.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 253 | 0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.09 | 0.0 | -100% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 97.0 | 4950.0 | +5003% | ms |
| Ficha, 20 descidas à segunda página: p90 | 150.0 | 4950.0 | +3200% | ms |
| Ficha, 20 descidas à segunda página: p95 | 200.0 | 4950.0 | +2375% | ms |
| Ficha, 20 descidas à segunda página: p99 | 200.0 | 4950.0 | +2375% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 113.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 93.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 5.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 233.0 | 0.0 | -100% |  |
| Memória depois de 50 fichas: PSS total | 159478 | 66816 | -58% | KB |
| Memória depois de 50 fichas: heap Java | 21556 | 7320 | -66% | KB |
| Memória depois de 50 fichas: heap nativo | 110688 | 42032 | -62% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 625 | 131 | -79% |  |
| Memória depois de 50 fichas: ViewRootImpl | 4 | 2 | -50% |  |
| Memória depois de 50 fichas: Activities vivas | 4 | 2 | -50% |  |
| Memória depois de 50 fichas: AppContexts | 11 | 7 | -36% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 0 | -100% |  |
| Rede nas fichas: endereços distintos | 34 | 0 | -100% |  |
| Rede nas fichas: pedidos repetidos | 16 | 0 | -100% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 69.75 | 69.93 | +0% | % do ecrã |
| Overdraw inicio: 2x | 12.3 | 1.79 | -85% | % do ecrã |
| Overdraw inicio: 3x | 1.52 | 1.57 | +3% | % do ecrã |
| Overdraw inicio: 4x+ | 5.77 | 14.81 | +157% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 25.86 | 21.73 | -16% | % do ecrã |
| Overdraw servico: 3x | 0.0 | 0.27 |  | % do ecrã |
| Overdraw servico: 4x+ | 65.51 | 18.14 | -72% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 63.57 | 63.57 | +0% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 17.76 | 17.76 | +0% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | — |
| episodio | 1.0 / 1.0 (119 img, RGB_565) | — |
| poster | 1.0 / 1.0 (128 img, RGB_565) | — |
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
| 04-servico-topo | 28.369% | 26.321 | x 56–1919, y 0–1079 |
| 05-servico-fila1 | 16.905% | 18.615 | x 15–1919, y 39–1079 |
| 06-servico-fila1-item3 | 45.366% | 40.535 | x 56–1919, y 0–1079 |
| 07-servico-fila2-item2 | 50.720% | 47.560 | x 56–1919, y 0–1079 |
| 08-servico-fila3-item3 | 49.233% | 42.029 | x 56–1919, y 0–1079 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | só existe no antes | | |
| dpad-netflix_inicio-fim | 27.928% | 28.428 | x 56–1919, y 39–1079 |
| ficha-episodios | 62.309% | 56.236 | x 0–1919, y 0–829 |
| ficha-episodios-fim | 68.321% | 63.220 | x 0–1919, y 0–1046 |
| ficha-serie | 0.424% | 0.833 | x 888–1504, y 261–672 |
| grade-aberta | 46.416% | 42.270 | x 56–1919, y 0–1079 |
| grade-fim | 53.373% | 49.692 | x 56–1919, y 0–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 18.430% | 16.944 | x 78–1803, y 255–1037 |
| overdraw-servico | 99.137% | 55.657 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
