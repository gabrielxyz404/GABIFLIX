## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 934 | 760 | -19% | ms |
| Arranque frio até ao Início utilizável | 935 | 762 | -19% | ms |
| Arranque quente (Activity nova, processo vivo) | 300 | 302 | +1% | ms |
| Arranque quente até ao Início utilizável | 300 | 302 | +1% | ms |
| Abrir a página de serviço (Displayed) | 235 | 208 | -11% | ms |
| Página de serviço: 1ª imagem do destaque | 348 | 315 | -9% | ms |
| Abrir a ficha (Displayed) | 168 | 151 | -10% | ms |
| Ficha: meta pronta | 178 | 171 | -4% | ms |
| Início, tecla segurada: quadros desenhados | 510 | 663 | +30% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 98.34 | -2% | % |
| Início, tecla segurada: tempo de quadro p50 | 53.0 | 36.0 | -32% | ms |
| Início, tecla segurada: p90 | 77.0 | 57.0 | -26% | ms |
| Início, tecla segurada: p95 | 85.0 | 61.0 | -28% | ms |
| Início, tecla segurada: p99 | 101.0 | 77.0 | -24% | ms |
| Início, tecla segurada: vsyncs perdidos | 242.0 | 148.0 | -39% |  |
| Início, tecla segurada: thread da tela lenta | 186.0 | 165.0 | -11% |  |
| Início, tecla segurada: envios de bitmap lentos | 8.0 | 13.0 | +62% |  |
| Início, tecla segurada: comandos de desenho lentos | 503.0 | 465.0 | -8% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 785 | 870 | +11% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.87 | 99.08 | -1% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 73.0 | 57.0 | -22% | ms |
| Página do serviço, filas com tecla segurada: p90 | 113.0 | 89.0 | -21% | ms |
| Página do serviço, filas com tecla segurada: p95 | 129.0 | 101.0 | -22% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 129.0 | -14% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 455.0 | 500.0 | +10% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 315.0 | 364.0 | +16% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 32.0 | 30.0 | -6% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 760.0 | 813.0 | +7% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 201 | 212 | +5% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 95.75 | -4% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 61.0 | 53.0 | -13% | ms |
| Página do serviço, 20 trocas de título: p90 | 97.0 | 77.0 | -21% | ms |
| Página do serviço, 20 trocas de título: p95 | 121.0 | 93.0 | -23% | ms |
| Página do serviço, 20 trocas de título: p99 | 133.0 | 105.0 | -21% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 120.0 | 103.0 | -14% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 76.0 | 80.0 | +5% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 8.0 | 8.0 | +0% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 199.0 | 186.0 | -7% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 254 | 278 | +9% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.13 | 92.81 | +1% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 105.0 | 93.0 | -11% | ms |
| Ficha, 20 descidas à segunda página: p90 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p95 | 200.0 | 150.0 | -25% | ms |
| Ficha, 20 descidas à segunda página: p99 | 200.0 | 150.0 | -25% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 148.0 | 164.0 | +11% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 90.0 | 105.0 | +17% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 6.0 | 2.0 | -67% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 234.0 | 258.0 | +10% |  |
| Memória depois de 50 fichas: PSS total | 154847 | 152053 | -2% | KB |
| Memória depois de 50 fichas: heap Java | 21252 | 21376 | +1% | KB |
| Memória depois de 50 fichas: heap nativo | 110380 | 109760 | -1% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 547 | 660 | +21% |  |
| Memória depois de 50 fichas: ViewRootImpl | 4 | 4 | +0% |  |
| Memória depois de 50 fichas: Activities vivas | 4 | 4 | +0% |  |
| Memória depois de 50 fichas: AppContexts | 11 | 11 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 50 | +0% |  |
| Rede nas fichas: endereços distintos | 34 | 34 | +0% |  |
| Rede nas fichas: pedidos repetidos | 16 | 16 | +0% |  |
| StrictMode: violações na thread da tela | 1 | 0 | -100% |  |
| Overdraw inicio: overdraw 1x | 31.98 | 29.39 | -8% | % do ecrã |
| Overdraw inicio: 2x | 12.77 | 9.0 | -30% | % do ecrã |
| Overdraw inicio: 3x | 46.35 | 0.12 | -100% | % do ecrã |
| Overdraw inicio: 4x+ | 2.84 | 19.81 | +598% | % do ecrã |
| Overdraw servico: overdraw 1x | 13.61 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 2x | 20.85 | 34.47 | +65% | % do ecrã |
| Overdraw servico: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 4x+ | 65.45 | 65.45 | +0% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 36.3 | 63.57 | +75% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 30.85 | 17.76 | -42% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |
| episodio | 1.0 / 1.0 (126 img, RGB_565) | 1.0 / 1.0 (115 img, RGB_565) |
| poster | 1.0 / 1.0 (136 img, RGB_565) | 1.0 / 1.0 (131 img, RGB_565) |
| spot | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {}
- depois: {}
- tipos antes: {'android.os.strictmode.UnbufferedIoViolation': 1}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]
- depois: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 0.032% | 0.267 | x 106–1051, y 870–984 |
| 02-inicio-servico3 | 0.032% | 0.257 | x 106–1051, y 870–984 |
| 03-inicio-continuar | 0.025% | 0.242 | x 185–1051, y 870–986 |
| 04-servico-topo | 0.000% | 0.329 |  |
| 05-servico-fila1 | 0.002% | 0.457 | x 1696–1919, y 27–436 |
| 06-servico-fila1-item3 | 0.000% | 0.049 |  |
| 07-servico-fila2-item2 | 0.001% | 0.051 | x 1791–1913, y 1059–1077 |
| 08-servico-fila3-item3 | 0.057% | 0.236 | x 1137–1919, y 640–951 |
| 09-ficha-serie | 0.000% | 0.021 |  |
| 10-ficha-filme | 0.000% | 0.007 |  |
| dpad-disney_inicio-fim | 0.000% | 0.049 |  |
| dpad-netflix_inicio-fim | 0.000% | 0.059 |  |
| ficha-episodios | 0.000% | 0.011 |  |
| ficha-episodios-fim | 0.004% | 0.195 | x 228–1814, y 291–473 |
| ficha-serie | 0.000% | 0.020 |  |
| grade-aberta | 0.000% | 0.047 |  |
| grade-fim | 50.410% | 38.413 | x 58–1919, y 0–1079 |
| overdraw-ficha | 52.233% | 16.546 | x 0–1919, y 480–1079 |
| overdraw-inicio | 97.569% | 28.719 | x 0–1919, y 0–1079 |
| overdraw-servico | 13.611% | 14.824 | x 0–671, y 0–419 |
| pesquisa-resultados | 0.012% | 0.141 | x 147–523, y 60–865 |
