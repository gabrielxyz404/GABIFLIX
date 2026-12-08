## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1569.0 | 1233.0 | -21% | ms |
| Arranque frio até ao Início utilizável | 1577.5 | 1235.0 | -22% | ms |
| Arranque quente (Activity nova, processo vivo) | 922.5 | 0.0 | -100% | ms |
| Arranque quente até ao Início utilizável | 955.0 | — |  | ms |
| Abrir a página de serviço (Displayed) | 281.0 | — |  | ms |
| Página de serviço: 1ª imagem do destaque | 415.5 | — |  | ms |
| Abrir a ficha (Displayed) | 212 | — |  | ms |
| Ficha: meta pronta | 210 | — |  | ms |
| Início, tecla segurada: quadros desenhados | 164 | 0 | -100% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 0.0 | -100% | % |
| Início, tecla segurada: tempo de quadro p50 | 69.0 | 4950.0 | +7074% | ms |
| Início, tecla segurada: p90 | 105.0 | 4950.0 | +4614% | ms |
| Início, tecla segurada: p95 | 113.0 | 4950.0 | +4281% | ms |
| Início, tecla segurada: p99 | 250.0 | 4950.0 | +1880% | ms |
| Início, tecla segurada: vsyncs perdidos | 80.0 | 0.0 | -100% |  |
| Início, tecla segurada: thread da tela lenta | 49.0 | 0.0 | -100% |  |
| Início, tecla segurada: envios de bitmap lentos | 2.0 | 0.0 | -100% |  |
| Início, tecla segurada: comandos de desenho lentos | 164.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 364 | 0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.45 | 0.0 | -100% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 89.0 | 4950.0 | +5462% | ms |
| Página do serviço, filas com tecla segurada: p90 | 133.0 | 4950.0 | +3622% | ms |
| Página do serviço, filas com tecla segurada: p95 | 150.0 | 4950.0 | +3200% | ms |
| Página do serviço, filas com tecla segurada: p99 | 200.0 | 4950.0 | +2375% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 224.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 143.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 13.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 354.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 77 | 0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 0.0 | -100% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 77.0 | 4950.0 | +6329% | ms |
| Página do serviço, 20 trocas de título: p90 | 121.0 | 4950.0 | +3991% | ms |
| Página do serviço, 20 trocas de título: p95 | 133.0 | 4950.0 | +3622% | ms |
| Página do serviço, 20 trocas de título: p99 | 150.0 | 4950.0 | +3200% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 48.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 28.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 0.0 | 0.0 |  |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 77.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 24 | 0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 4.17 | 0.0 | -100% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 7.0 | 4950.0 | +70614% | ms |
| Ficha, 20 descidas à segunda página: p90 | 10.0 | 4950.0 | +49400% | ms |
| Ficha, 20 descidas à segunda página: p95 | 10.0 | 4950.0 | +49400% | ms |
| Ficha, 20 descidas à segunda página: p99 | 97.0 | 4950.0 | +5003% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 1.0 | 0.0 | -100% |  |
| Memória depois de 12 fichas: PSS total | 117826 | 53654 | -54% | KB |
| Memória depois de 12 fichas: heap Java | 12708 | 6740 | -47% | KB |
| Memória depois de 12 fichas: heap nativo | 84340 | 29660 | -65% | KB |
| Memória depois de 12 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 12 fichas: Views vivas | 475 | 131 | -72% |  |
| Memória depois de 12 fichas: ViewRootImpl | 4 | 2 | -50% |  |
| Memória depois de 12 fichas: Activities vivas | 4 | 2 | -50% |  |
| Memória depois de 12 fichas: AppContexts | 11 | 7 | -36% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 22 | 0 | -100% |  |
| Rede nas fichas: endereços distintos | 22 | 0 | -100% |  |
| Rede nas fichas: pedidos repetidos | 0 | 0 |  |  |
| StrictMode: violações na thread da tela | 60 | 0 | -100% |  |
| Overdraw inicio: overdraw 1x | 29.39 | 69.37 | +136% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 12.34 | +37% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 1.57 | +1208% | % do ecrã |
| Overdraw inicio: 4x+ | 53.55 | 4.38 | -92% | % do ecrã |
| Overdraw servico: overdraw 1x | 9.39 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 2x | 14.4 | 21.79 | +51% | % do ecrã |
| Overdraw servico: 3x | 1.69 | 0.25 | -85% | % do ecrã |
| Overdraw servico: 4x+ | 74.27 | 18.35 | -75% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 47.09 | 63.57 | +35% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 5.4 | 17.76 | +229% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| poster | 1.0 / 1.0 (5 img, RGB_565) | — |

### StrictMode: de onde vêm as violações

- antes: {'tv.TvBase.onResume': 60}
- depois: {}
- tipos antes: {'android.os.strictmode.DiskReadViolation': 60}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: []
- depois: []

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 14.284% | 9.303 | x 78–1803, y 242–1021 |
| 02-inicio-servico3 | 28.165% | 19.992 | x 78–1919, y 0–1021 |
| 03-inicio-continuar | 32.031% | 21.982 | x 78–1919, y 0–1043 |
| 04-servico-topo | 3.818% | 3.394 | x 56–1069, y 38–1079 |
| 05-servico-fila1 | 41.869% | 40.266 | x 15–1919, y 0–1079 |
| 06-servico-fila1-item3 | 43.285% | 30.846 | x 56–1919, y 0–1079 |
| 07-servico-fila2-item2 | 49.350% | 40.562 | x 56–1919, y 0–1079 |
| 08-servico-fila3-item3 | 48.679% | 42.553 | x 56–1919, y 0–1079 |
| 09-ficha-serie | 60.663% | 44.655 | x 0–1919, y 0–1079 |
| 10-ficha-filme | 40.454% | 34.994 | x 0–1919, y 0–1046 |
| dpad-netflix_inicio-fim | 51.337% | 47.682 | x 15–1919, y 0–1079 |
| ficha-episodios | 66.667% | 60.305 | x 0–1919, y 0–1079 |
| ficha-episodios-fim | 76.899% | 67.586 | x 0–1919, y 0–1079 |
| ficha-serie | 60.663% | 44.655 | x 0–1919, y 0–1079 |
| grade-aberta | 56.099% | 49.744 | x 56–1919, y 0–1079 |
| grade-fim | 50.064% | 52.445 | x 56–1919, y 0–1079 |
| overdraw-ficha | 73.880% | 41.662 | x 0–1919, y 0–1079 |
| overdraw-inicio | 95.916% | 42.251 | x 0–1919, y 0–1079 |
| overdraw-servico | 92.008% | 43.496 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
