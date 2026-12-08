## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 943 | 978 | +4% | ms |
| Arranque frio até ao Início utilizável | 944 | 982 | +4% | ms |
| Arranque quente (Activity nova, processo vivo) | 299 | 399 | +33% | ms |
| Arranque quente até ao Início utilizável | 299 | 399 | +33% | ms |
| Abrir a página de serviço (Displayed) | 232 | 262 | +13% | ms |
| Página de serviço: 1ª imagem do destaque | 320 | 352 | +10% | ms |
| Abrir a ficha (Displayed) | 135 | 153 | +13% | ms |
| Ficha: meta pronta | 146 | 158 | +8% | ms |
| Início, tecla segurada: quadros desenhados | 639 | 639 | +0% |  |
| Início, tecla segurada: quadros lentos | 98.75 | 98.44 | -0% | % |
| Início, tecla segurada: tempo de quadro p50 | 38.0 | 40.0 | +5% | ms |
| Início, tecla segurada: p90 | 61.0 | 65.0 | +7% | ms |
| Início, tecla segurada: p95 | 69.0 | 69.0 | +0% | ms |
| Início, tecla segurada: p99 | 93.0 | 89.0 | -4% | ms |
| Início, tecla segurada: vsyncs perdidos | 153.0 | 183.0 | +20% |  |
| Início, tecla segurada: thread da tela lenta | 126.0 | 154.0 | +22% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 7.0 | +0% |  |
| Início, tecla segurada: comandos de desenho lentos | 484.0 | 503.0 | +4% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 846 | 827 | -2% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 99.53 | 99.52 | -0% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 61.0 | 61.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p90 | 93.0 | 93.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: p95 | 105.0 | 109.0 | +4% | ms |
| Página do serviço, filas com tecla segurada: p99 | 129.0 | 129.0 | +0% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 465.0 | 459.0 | -1% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 327.0 | 294.0 | -10% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 31.0 | 36.0 | +16% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 810.0 | 793.0 | -2% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 208 | 208 | +0% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 96.63 | 97.6 | +1% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 61.0 | 61.0 | +0% | ms |
| Página do serviço, 20 trocas de título: p90 | 89.0 | 81.0 | -9% | ms |
| Página do serviço, 20 trocas de título: p95 | 101.0 | 89.0 | -12% | ms |
| Página do serviço, 20 trocas de título: p99 | 113.0 | 121.0 | +7% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 113.0 | 119.0 | +5% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 76.0 | 83.0 | +9% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 2.0 | 8.0 | +300% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 187.0 | 191.0 | +2% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 266 | 271 | +2% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.48 | 92.62 | +0% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 85.0 | 85.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p90 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p95 | 150.0 | 150.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: p99 | 200.0 | 200.0 | +0% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 123.0 | 125.0 | +2% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 84.0 | 88.0 | +5% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 0.0 | 0.0 |  |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 245.0 | 251.0 | +2% |  |
| Memória depois de 50 fichas: PSS total | 141146 | 144668 | +2% | KB |
| Memória depois de 50 fichas: heap Java | 19200 | 19188 | -0% | KB |
| Memória depois de 50 fichas: heap nativo | 101116 | 104036 | +3% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 508 | 523 | +3% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 3 | +0% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 3 | +0% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 9 | +0% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 53 | 52 | -2% |  |
| Rede nas fichas: endereços distintos | 34 | 33 | -3% |  |
| Rede nas fichas: pedidos repetidos | 19 | 19 | +0% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 79.69 | 69.37 | -13% | % do ecrã |
| Overdraw inicio: 2x | 12.41 | 11.72 | -6% | % do ecrã |
| Overdraw inicio: 3x | 0.1 | 1.58 | +1480% | % do ecrã |
| Overdraw inicio: 4x+ | 5.75 | 6.19 | +8% | % do ecrã |
| Overdraw servico: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 2x | 34.47 | 32.54 | -6% | % do ecrã |
| Overdraw servico: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw servico: 4x+ | 65.45 | 65.45 | +0% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 63.57 | 63.57 | +0% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 17.76 | 17.76 | +0% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |
| episodio | 1.0 / 1.0 (114 img, RGB_565) | 1.0 / 1.0 (112 img, RGB_565) |
| poster | 1.0 / 1.0 (129 img, RGB_565) | 1.0 / 1.0 (134 img, RGB_565) |
| spot | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {}
- depois: {}
- tipos antes: {}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 3], ['v3-cinemeta.strem.io/catalog/series/top/genre=Thriller.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['v3-cinemeta.strem.io/catalog/series/top/genre=Adventure.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/64.json', 2], ['v3-cinemeta.strem.io/meta/series/tt21097264.json', 2]]
- depois: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 3], ['v3-cinemeta.strem.io/catalog/series/top/genre=Thriller.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['v3-cinemeta.strem.io/catalog/series/top/genre=Adventure.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/64.json', 2], ['v3-cinemeta.strem.io/meta/series/tt21097264.json', 2]]

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 14.269% | 8.977 | x 78–1803, y 256–1021 |
| 02-inicio-servico3 | 14.255% | 9.288 | x 96–1803, y 255–1021 |
| 03-inicio-continuar | 13.862% | 8.873 | x 96–1803, y 255–1026 |
| 04-servico-topo | 25.851% | 21.018 | x 56–1919, y 0–1079 |
| 05-servico-fila1 | 1.714% | 1.542 | x 50–1069, y 38–958 |
| 06-servico-fila1-item3 | 1.733% | 1.548 | x 56–1069, y 38–958 |
| 07-servico-fila2-item2 | 2.937% | 3.062 | x 56–1069, y 38–292 |
| 08-servico-fila3-item3 | 0.829% | 0.624 | x 56–1069, y 38–103 |
| 09-ficha-serie | 0.000% | 0.000 |  |
| 10-ficha-filme | 0.000% | 0.000 |  |
| dpad-disney_inicio-fim | 30.725% | 26.205 | x 56–1919, y 34–1079 |
| dpad-netflix_inicio-fim | 0.829% | 0.624 | x 56–1069, y 38–103 |
| ficha-episodios | 0.000% | 0.000 |  |
| ficha-episodios-fim | 0.004% | 0.193 | x 228–1814, y 291–473 |
| ficha-serie | 0.000% | 0.000 |  |
| grade-aberta | 45.774% | 35.318 | x 44–1919, y 0–1079 |
| grade-fim | 58.411% | 49.216 | x 44–1919, y 0–1079 |
| overdraw-ficha | 0.000% | 0.000 |  |
| overdraw-inicio | 88.659% | 15.364 | x 0–1919, y 0–1079 |
| overdraw-servico | 8.542% | 6.029 | x 48–671, y 44–971 |
| pesquisa-resultados | 0.018% | 0.085 | x 147–1827, y 60–1076 |
