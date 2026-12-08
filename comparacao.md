## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 984 | 923 | -6% | ms |
| Arranque frio até ao Início utilizável | 985 | 923 | -6% | ms |
| Arranque quente (Activity nova, processo vivo) | 207 | 0 | -100% | ms |
| Arranque quente até ao Início utilizável | 207 | — |  | ms |
| Abrir a página de serviço (Displayed) | 194 | — |  | ms |
| Página de serviço: 1ª imagem do destaque | 319 | — |  | ms |
| Abrir a ficha (Displayed) | 170 | — |  | ms |
| Ficha: meta pronta | 174 | — |  | ms |
| Início, tecla segurada: quadros desenhados | 499 | 0 | -100% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 0.0 | -100% | % |
| Início, tecla segurada: tempo de quadro p50 | 57.0 | 4950.0 | +8584% | ms |
| Início, tecla segurada: p90 | 77.0 | 4950.0 | +6329% | ms |
| Início, tecla segurada: p95 | 85.0 | 4950.0 | +5724% | ms |
| Início, tecla segurada: p99 | 109.0 | 4950.0 | +4441% | ms |
| Início, tecla segurada: vsyncs perdidos | 241.0 | 0.0 | -100% |  |
| Início, tecla segurada: thread da tela lenta | 174.0 | 0.0 | -100% |  |
| Início, tecla segurada: envios de bitmap lentos | 8.0 | 0.0 | -100% |  |
| Início, tecla segurada: comandos de desenho lentos | 492.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 760 | 0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.87 | 0.0 | -100% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 73.0 | 4950.0 | +6681% | ms |
| Página do serviço, filas com tecla segurada: p90 | 109.0 | 4950.0 | +4441% | ms |
| Página do serviço, filas com tecla segurada: p95 | 121.0 | 4950.0 | +3991% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 4950.0 | +3200% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 449.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 327.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 28.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 742.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 206 | 0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 0.0 | -100% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 65.0 | 4950.0 | +7515% | ms |
| Página do serviço, 20 trocas de título: p90 | 93.0 | 4950.0 | +5223% | ms |
| Página do serviço, 20 trocas de título: p95 | 109.0 | 4950.0 | +4441% | ms |
| Página do serviço, 20 trocas de título: p99 | 125.0 | 4950.0 | +3860% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 127.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 72.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 1.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 203.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 80 | 0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 1.25 | 0.0 | -100% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 6.0 | 4950.0 | +82400% | ms |
| Ficha, 20 descidas à segunda página: p90 | 8.0 | 4950.0 | +61775% | ms |
| Ficha, 20 descidas à segunda página: p95 | 9.0 | 4950.0 | +54900% | ms |
| Ficha, 20 descidas à segunda página: p99 | 89.0 | 4950.0 | +5462% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 1.0 | 0.0 | -100% |  |
| Memória depois de 50 fichas: PSS total | 103851 | 54334 | -48% | KB |
| Memória depois de 50 fichas: heap Java | 9780 | 6732 | -31% | KB |
| Memória depois de 50 fichas: heap nativo | 70584 | 30176 | -57% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 437 | 131 | -70% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 7 | -22% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 22 | 0 | -100% |  |
| Rede nas fichas: endereços distintos | 22 | 0 | -100% |  |
| Rede nas fichas: pedidos repetidos | 0 | 0 |  |  |
| StrictMode: violações na thread da tela | 250 | 0 | -100% |  |
| Overdraw inicio: overdraw 1x | 29.39 | 29.33 | -0% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 4.83 | -46% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 0.39 | +225% | % do ecrã |
| Overdraw inicio: 4x+ | 53.55 | 21.38 | -60% | % do ecrã |
| Overdraw servico: overdraw 1x | 9.39 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 2x | 14.4 | 26.13 | +81% | % do ecrã |
| Overdraw servico: 3x | 1.69 | 0.24 | -86% | % do ecrã |
| Overdraw servico: 4x+ | 74.27 | 72.42 | -2% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 47.09 | 63.57 | +35% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 5.4 | 17.76 | +229% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| poster | 1.0 / 1.0 (13 img, RGB_565) | — |

### StrictMode: de onde vêm as violações

- antes: {'tv.TvBase.onResume': 250}
- depois: {}
- tipos antes: {'android.os.strictmode.DiskReadViolation': 250}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: []
- depois: []

Erros do próprio teste: antes []; depois ["D-pad: todas as filas da página do serviço: RuntimeError('a página do serviço não abriu')"]
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 14.383% | 9.418 | x 78–1803, y 256–1021 |
| 02-inicio-servico3 | 28.169% | 20.025 | x 78–1919, y 0–1021 |
| 03-inicio-continuar | 32.002% | 21.971 | x 78–1919, y 0–1043 |
| 04-servico-topo | 3.814% | 3.526 | x 56–1069, y 38–1079 |
| 05-servico-fila1 | 41.241% | 36.358 | x 15–1919, y 0–1079 |
| 06-servico-fila1-item3 | 37.848% | 29.626 | x 56–1919, y 0–1079 |
| 07-servico-fila2-item2 | 52.115% | 40.710 | x 56–1919, y 0–1079 |
| 08-servico-fila3-item3 | 48.267% | 39.016 | x 56–1919, y 0–1079 |
| 09-ficha-serie | 60.663% | 44.655 | x 0–1919, y 0–1079 |
| 10-ficha-filme | 40.454% | 34.994 | x 0–1919, y 0–1046 |
| dpad-disney_inicio-fim | só existe no antes | | |
| dpad-netflix_inicio-fim | 48.170% | 38.803 | x 56–1919, y 0–1079 |
| ficha-episodios | 66.707% | 60.241 | x 0–1919, y 0–1079 |
| ficha-episodios-fim | 75.871% | 63.701 | x 0–1919, y 0–1079 |
| ficha-serie | 61.032% | 44.760 | x 0–1919, y 0–1079 |
| grade-aberta | 55.063% | 53.309 | x 56–1919, y 0–1079 |
| grade-fim | 50.411% | 54.010 | x 56–1919, y 0–1079 |
| overdraw-ficha | 73.880% | 41.662 | x 0–1919, y 0–1079 |
| overdraw-inicio | 59.184% | 18.046 | x 0–1919, y 0–1019 |
| overdraw-servico | 67.045% | 36.323 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
