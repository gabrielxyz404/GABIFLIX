## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1005 | 855 | -15% | ms |
| Arranque frio até ao Início utilizável | 1021 | 867 | -15% | ms |
| Arranque quente (Activity nova, processo vivo) | 306 | 0 | -100% | ms |
| Arranque quente até ao Início utilizável | 306 | — |  | ms |
| Abrir a página de serviço (Displayed) | 198 | — |  | ms |
| Página de serviço: 1ª imagem do destaque | 302 | — |  | ms |
| Abrir a ficha (Displayed) | 166 | — |  | ms |
| Ficha: meta pronta | 175 | — |  | ms |
| Início, tecla segurada: quadros desenhados | 505 | 0 | -100% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 0.0 | -100% | % |
| Início, tecla segurada: tempo de quadro p50 | 53.0 | 4950.0 | +9240% | ms |
| Início, tecla segurada: p90 | 77.0 | 4950.0 | +6329% | ms |
| Início, tecla segurada: p95 | 85.0 | 4950.0 | +5724% | ms |
| Início, tecla segurada: p99 | 97.0 | 4950.0 | +5003% | ms |
| Início, tecla segurada: vsyncs perdidos | 238.0 | 0.0 | -100% |  |
| Início, tecla segurada: thread da tela lenta | 172.0 | 0.0 | -100% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 0.0 | -100% |  |
| Início, tecla segurada: comandos de desenho lentos | 496.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 742 | 0 | -100% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.6 | 0.0 | -100% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 73.0 | 4950.0 | +6681% | ms |
| Página do serviço, filas com tecla segurada: p90 | 105.0 | 4950.0 | +4614% | ms |
| Página do serviço, filas com tecla segurada: p95 | 121.0 | 4950.0 | +3991% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 4950.0 | +3200% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 445.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 302.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 26.0 | 0.0 | -100% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 721.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 200 | 0 | -100% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 0.0 | -100% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 65.0 | 4950.0 | +7515% | ms |
| Página do serviço, 20 trocas de título: p90 | 97.0 | 4950.0 | +5003% | ms |
| Página do serviço, 20 trocas de título: p95 | 109.0 | 4950.0 | +4441% | ms |
| Página do serviço, 20 trocas de título: p99 | 125.0 | 4950.0 | +3860% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 125.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 81.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 4.0 | 0.0 | -100% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 195.0 | 0.0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 80 | 0 | -100% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 2.5 | 0.0 | -100% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 7.0 | 4950.0 | +70614% | ms |
| Ficha, 20 descidas à segunda página: p90 | 8.0 | 4950.0 | +61775% | ms |
| Ficha, 20 descidas à segunda página: p95 | 10.0 | 4950.0 | +49400% | ms |
| Ficha, 20 descidas à segunda página: p99 | 65.0 | 4950.0 | +7515% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 2.0 | 0.0 | -100% |  |
| Memória depois de 50 fichas: PSS total | 105436 | 54563 | -48% | KB |
| Memória depois de 50 fichas: heap Java | 10032 | 6892 | -31% | KB |
| Memória depois de 50 fichas: heap nativo | 72060 | 30592 | -58% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 344 | 131 | -62% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 2 | -33% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 7 | -22% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 22 | 0 | -100% |  |
| Rede nas fichas: endereços distintos | 22 | 0 | -100% |  |
| Rede nas fichas: pedidos repetidos | 0 | 0 |  |  |
| StrictMode: violações na thread da tela | 250 | 0 | -100% |  |
| Overdraw inicio: overdraw 1x | 29.39 | 69.37 | +136% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 11.72 | +30% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 1.58 | +1217% | % do ecrã |
| Overdraw inicio: 4x+ | 53.55 | 6.19 | -88% | % do ecrã |
| Overdraw servico: overdraw 1x | 9.39 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 2x | 14.4 | 21.29 | +48% | % do ecrã |
| Overdraw servico: 3x | 1.69 | 0.25 | -85% | % do ecrã |
| Overdraw servico: 4x+ | 74.27 | 14.53 | -80% | % do ecrã |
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
| 04-servico-topo | 3.820% | 3.685 | x 56–1919, y 27–1079 |
| 05-servico-fila1 | 16.913% | 17.095 | x 15–1919, y 27–1079 |
| 06-servico-fila1-item3 | 45.368% | 38.379 | x 56–1919, y 0–1079 |
| 07-servico-fila2-item2 | 52.411% | 47.095 | x 56–1919, y 0–1079 |
| 08-servico-fila3-item3 | 47.021% | 37.769 | x 56–1919, y 0–1079 |
| 09-ficha-serie | 60.663% | 44.655 | x 0–1919, y 0–1079 |
| 10-ficha-filme | 40.454% | 34.994 | x 0–1919, y 0–1046 |
| dpad-disney_inicio-fim | só existe no antes | | |
| dpad-netflix_inicio-fim | 49.742% | 40.170 | x 56–1919, y 0–1079 |
| ficha-episodios | 66.667% | 60.305 | x 0–1919, y 0–1079 |
| ficha-episodios-fim | 75.976% | 63.373 | x 0–1919, y 0–1079 |
| ficha-serie | 61.032% | 44.760 | x 0–1919, y 0–1079 |
| grade-aberta | 54.700% | 53.132 | x 56–1919, y 0–1079 |
| grade-fim | 55.269% | 61.549 | x 56–1919, y 0–1079 |
| overdraw-ficha | 73.880% | 41.662 | x 0–1919, y 0–1079 |
| overdraw-inicio | 93.778% | 41.389 | x 0–1919, y 0–1079 |
| overdraw-servico | 93.249% | 41.835 | x 0–1919, y 0–1079 |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
