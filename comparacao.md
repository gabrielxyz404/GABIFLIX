## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1365.0 | 1297.0 | -5% | ms |
| Arranque frio até ao Início utilizável | 1367.0 | 1300.0 | -5% | ms |
| Arranque quente (Activity nova, processo vivo) | 566.5 | 388.5 | -31% | ms |
| Arranque quente até ao Início utilizável | 571.0 | 392.5 | -31% | ms |
| Abrir a página de serviço (Displayed) | 271.5 | 320.5 | +18% | ms |
| Página de serviço: 1ª imagem do destaque | — | — |  | ms |
| Abrir a ficha (Displayed) | 189 | 206 | +9% | ms |
| Ficha: meta pronta | — | — |  | ms |
| Início, tecla segurada: quadros desenhados | 149 | 168 | +13% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 100.0 | +0% | % |
| Início, tecla segurada: tempo de quadro p50 | 61.0 | 65.0 | +7% | ms |
| Início, tecla segurada: p90 | 113.0 | 105.0 | -7% | ms |
| Início, tecla segurada: p95 | 125.0 | 109.0 | -13% | ms |
| Início, tecla segurada: p99 | 200.0 | 150.0 | -25% | ms |
| Início, tecla segurada: vsyncs perdidos | 65.0 | 80.0 | +23% |  |
| Início, tecla segurada: thread da tela lenta | 45.0 | 57.0 | +27% |  |
| Início, tecla segurada: envios de bitmap lentos | 4.0 | 3.0 | -25% |  |
| Início, tecla segurada: comandos de desenho lentos | 149.0 | 168.0 | +13% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 361 | 341 | -6% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 100.0 | 100.0 | +0% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 97.0 | 89.0 | -8% | ms |
| Página do serviço, filas com tecla segurada: p90 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p95 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 200.0 | +33% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 234.0 | 210.0 | -10% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 154.0 | 126.0 | -18% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 23.0 | 27.0 | +17% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 356.0 | 341.0 | -4% |  |
| Memória depois de 12 fichas: PSS total | 102796 | 99054 | -4% | KB |
| Memória depois de 12 fichas: heap Java | 13776 | 13480 | -2% | KB |
| Memória depois de 12 fichas: heap nativo | 67452 | 65556 | -3% | KB |
| Memória depois de 12 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 12 fichas: Views vivas | 469 | 358 | -24% |  |
| Memória depois de 12 fichas: ViewRootImpl | 4 | 4 | +0% |  |
| Memória depois de 12 fichas: Activities vivas | 4 | 4 | +0% |  |
| Memória depois de 12 fichas: AppContexts | 11 | 11 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 21 | 21 | +0% |  |
| Rede nas fichas: endereços distintos | 21 | 21 | +0% |  |
| Rede nas fichas: pedidos repetidos | 0 | 0 |  |  |
| StrictMode: violações na thread da tela | 60 | 60 | +0% |  |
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
| backdrop | — | 1.0 / 1.0 (12 img, RGB_565) |
| poster | 1.0 / 1.0 (5 img, RGB_565) | 6.0 / 1.0 (6 img, RGB_565) |
| spot | — | 1.0 / 1.0 (12 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {'tv.TvBase.onResume': 60}
- depois: {'tv.TvBase.onResume': 60}
- tipos antes: {'android.os.strictmode.DiskReadViolation': 60}; depois: {'android.os.strictmode.DiskReadViolation': 60}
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
| 04-servico-topo | 24.957% | 19.502 | x 60–1919, y 0–1079 |
| 05-servico-fila1 | 2.430% | 2.012 | x 296–507, y 640–931 |
| 06-servico-fila1-item3 | 2.426% | 2.003 | x 296–507, y 640–931 |
| 07-servico-fila2-item2 | 0.000% | 0.000 |  |
| 08-servico-fila3-item3 | 0.000% | 0.000 |  |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-netflix_inicio-fim | 0.000% | 0.000 |  |
| ficha-episodios | 0.048% | 0.337 | x 608–1001, y 118–870 |
| ficha-episodios-fim | 0.017% | 0.293 | x 616–1006, y 220–994 |
| ficha-serie | 0.000% | 0.000 |  |
| grade-aberta | 0.002% | 0.041 | x 720–749, y 1028–1069 |
| grade-fim | 47.488% | 36.401 | x 58–1919, y 0–1079 |
| overdraw-inicio | 0.000% | 0.000 |  |
| overdraw-servico | 0.000% | 0.000 |  |
| pesquisa-resultados | 0.010% | 0.023 | x 147–150, y 60–113 |
