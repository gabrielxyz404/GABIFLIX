## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1529 | 1061 | -31% | ms |
| Arranque frio até ao Início utilizável | 1530 | 1062 | -31% | ms |
| Arranque quente (Activity nova, processo vivo) | 326 | 285 | -13% | ms |
| Arranque quente até ao Início utilizável | 326 | 286 | -12% | ms |
| Abrir a página de serviço (Displayed) | 224 | 245 | +9% | ms |
| Página de serviço: 1ª imagem do destaque | 331 | 337 | +2% | ms |
| Abrir a ficha (Displayed) | 168 | 160 | -5% | ms |
| Ficha: meta pronta | 252 | 159 | -37% | ms |
| Início, tecla segurada: quadros desenhados | 463 | 496 | +7% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 100.0 | +0% | % |
| Início, tecla segurada: tempo de quadro p50 | 57.0 | 57.0 | +0% | ms |
| Início, tecla segurada: p90 | 85.0 | 85.0 | +0% | ms |
| Início, tecla segurada: p95 | 93.0 | 89.0 | -4% | ms |
| Início, tecla segurada: p99 | 121.0 | 117.0 | -3% | ms |
| Início, tecla segurada: vsyncs perdidos | 218.0 | 241.0 | +11% |  |
| Início, tecla segurada: thread da tela lenta | 143.0 | 159.0 | +11% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 7.0 | +0% |  |
| Início, tecla segurada: comandos de desenho lentos | 459.0 | 492.0 | +7% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 722 | 721 | -0% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.45 | 100.0 | +1% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 77.0 | 77.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p90 | 117.0 | 121.0 | +3% | ms |
| Página do serviço, filas com tecla segurada: p95 | 133.0 | 133.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 150.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 426.0 | 437.0 | +3% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 289.0 | 261.0 | -10% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 22.0 | 36.0 | +64% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 689.0 | 715.0 | +4% |  |
| Memória depois de 50 fichas: PSS total | 116042 | 107865 | -7% | KB |
| Memória depois de 50 fichas: heap Java | 14096 | 12960 | -8% | KB |
| Memória depois de 50 fichas: heap nativo | 78216 | 74528 | -5% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 512 | 362 | -29% |  |
| Memória depois de 50 fichas: ViewRootImpl | 4 | 4 | +0% |  |
| Memória depois de 50 fichas: Activities vivas | 4 | 4 | +0% |  |
| Memória depois de 50 fichas: AppContexts | 11 | 11 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 21 | 21 | +0% |  |
| Rede nas fichas: endereços distintos | 21 | 21 | +0% |  |
| Rede nas fichas: pedidos repetidos | 0 | 0 |  |  |
| StrictMode: violações na thread da tela | 250 | 0 | -100% |  |
| Overdraw inicio: overdraw 1x | 29.39 | 29.39 | +0% | % do ecrã |
| Overdraw inicio: 2x | 9.0 | 9.0 | +0% | % do ecrã |
| Overdraw inicio: 3x | 0.12 | 0.12 | +0% | % do ecrã |
| Overdraw inicio: 4x+ | 51.78 | 51.78 | +0% | % do ecrã |
| Overdraw servico: overdraw 1x | 9.86 | 13.47 | +37% | % do ecrã |
| Overdraw servico: 2x | 13.79 | 20.66 | +50% | % do ecrã |
| Overdraw servico: 3x | 2.44 | 0.06 | -98% | % do ecrã |
| Overdraw servico: 4x+ | 73.44 | 65.45 | -11% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | — | 1.0 / 1.0 (50 img, RGB_565) |
| poster | 1.0 / 1.0 (13 img, RGB_565) | 1.0 / 1.0 (11 img, RGB_565) |
| spot | — | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {'tv.TvBase.onResume': 250}
- depois: {}
- tipos antes: {'android.os.strictmode.DiskReadViolation': 250}; depois: {}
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
| 04-servico-topo | 24.014% | 20.059 | x 60–1919, y 0–1079 |
| 05-servico-fila1 | 2.426% | 2.443 | x 296–1919, y 27–931 |
| 06-servico-fila1-item3 | 2.421% | 2.004 | x 296–507, y 640–931 |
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
| grade-fim | 30.444% | 29.294 | x 58–1847, y 149–1079 |
| overdraw-inicio | 0.000% | 0.000 |  |
| overdraw-servico | 89.992% | 38.561 | x 0–1919, y 0–971 |
| pesquisa-resultados | 0.000% | 0.000 |  |
