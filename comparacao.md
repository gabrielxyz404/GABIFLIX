## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1538 | 1149 | -25% | ms |
| Arranque frio até ao Início utilizável | 1539 | 1153 | -25% | ms |
| Arranque quente (Activity nova, processo vivo) | 455 | 308 | -32% | ms |
| Arranque quente até ao Início utilizável | 455 | 308 | -32% | ms |
| Abrir a página de serviço (Displayed) | 267 | 317 | +19% | ms |
| Página de serviço: 1ª imagem do destaque | 376 | 424 | +13% | ms |
| Abrir a ficha (Displayed) | 174 | 177 | +2% | ms |
| Ficha: meta pronta | 172 | 163 | -5% | ms |
| Início, tecla segurada: quadros desenhados | 430 | 441 | +3% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 100.0 | +0% | % |
| Início, tecla segurada: tempo de quadro p50 | 57.0 | 57.0 | +0% | ms |
| Início, tecla segurada: p90 | 93.0 | 89.0 | -4% | ms |
| Início, tecla segurada: p95 | 109.0 | 97.0 | -11% | ms |
| Início, tecla segurada: p99 | 150.0 | 117.0 | -22% | ms |
| Início, tecla segurada: vsyncs perdidos | 191.0 | 204.0 | +7% |  |
| Início, tecla segurada: thread da tela lenta | 133.0 | 145.0 | +9% |  |
| Início, tecla segurada: envios de bitmap lentos | 8.0 | 7.0 | -12% |  |
| Início, tecla segurada: comandos de desenho lentos | 430.0 | 441.0 | +3% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 657 | 630 | -4% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.85 | 100.0 | +0% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 85.0 | 85.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p90 | 133.0 | 133.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p95 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 390.0 | 397.0 | +2% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 237.0 | 245.0 | +3% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 33.0 | 35.0 | +6% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 639.0 | 626.0 | -2% |  |
| Memória depois de 50 fichas: PSS total | 116849 | 111319 | -5% | KB |
| Memória depois de 50 fichas: heap Java | 14828 | 13268 | -11% | KB |
| Memória depois de 50 fichas: heap nativo | 78364 | 77900 | -1% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 548 | 445 | -19% |  |
| Memória depois de 50 fichas: ViewRootImpl | 4 | 4 | +0% |  |
| Memória depois de 50 fichas: Activities vivas | 4 | 4 | +0% |  |
| Memória depois de 50 fichas: AppContexts | 11 | 11 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 21 | 21 | +0% |  |
| Rede nas fichas: endereços distintos | 21 | 21 | +0% |  |
| Rede nas fichas: pedidos repetidos | 0 | 0 |  |  |
| StrictMode: violações na thread da tela | 250 | 100 | -60% |  |
| Overdraw inicio: overdraw 1x | 29.39 | 29.39 | +0% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 9.0 | +0% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 0.12 | +0% | % do ecrã |
| Overdraw inicio: 4x+ | 51.78 | 51.78 | +0% | % do ecrã |
| Overdraw servico: overdraw 1x | 9.86 | 9.86 | +0% | % do ecrã |
| Overdraw servico: 2x | 13.79 | 13.79 | +0% | % do ecrã |
| Overdraw servico: 3x | 2.44 | 2.44 | +0% | % do ecrã |
| Overdraw servico: 4x+ | 73.44 | 73.44 | +0% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | — | 1.0 / 1.0 (50 img, RGB_565) |
| poster | 1.0 / 1.0 (13 img, RGB_565) | 1.0 / 1.0 (9 img, RGB_565) |
| spot | — | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {'tv.TvBase.onResume': 250}
- depois: {'tv.TvBase.onResume': 100}
- tipos antes: {'android.os.strictmode.DiskReadViolation': 250}; depois: {'android.os.strictmode.DiskReadViolation': 100}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: []
- depois: []

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 0.000% | 0.000 |  |
| 02-inicio-servico3 | 0.000% | 0.000 |  |
| 03-inicio-continuar | 0.000% | 0.000 |  |
| 04-servico-topo | 22.947% | 17.436 | x 60–1919, y 0–1079 |
| 05-servico-fila1 | 2.431% | 2.442 | x 296–1919, y 27–931 |
| 06-servico-fila1-item3 | 2.426% | 2.003 | x 296–507, y 640–931 |
| 07-servico-fila2-item2 | 0.000% | 0.007 |  |
| 08-servico-fila3-item3 | 0.010% | 0.117 | x 806–1010, y 662–935 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | 46.455% | 36.598 | x 56–1919, y 0–1079 |
| dpad-netflix_inicio-fim | 41.785% | 37.160 | x 56–1919, y 0–1079 |
| ficha-episodios | 0.000% | 0.000 |  |
| ficha-episodios-fim | 0.000% | 0.000 |  |
| ficha-serie | 0.000% | 0.000 |  |
| grade-aberta | 0.000% | 0.000 |  |
| grade-fim | 31.276% | 31.331 | x 58–1844, y 149–1079 |
| overdraw-inicio | 0.000% | 0.000 |  |
| overdraw-servico | 14.339% | 8.693 | x 1160–1919, y 0–729 |
| pesquisa-resultados | 0.000% | 0.000 |  |
