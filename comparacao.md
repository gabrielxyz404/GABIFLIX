## Métricas (emulador Android TV 1080p, pouca RAM) — antes (base) e depois (nova)

Sistema: {'sdk': '30', 'abi': 'x86', 'ram_kb': '1512528', 'heap': '192m', 'tamanho': 'Physical size: 1920x1080', 'densidade': 'Physical density: 320', 'cpus': '2'}

| Medida | Antes | Depois | Variação | Unidade |
|---|---|---|---|---|
| Arranque frio (am start -W) | 1225 | 843 | -31% | ms |
| Arranque frio até ao Início utilizável | 1238 | 844 | -32% | ms |
| Arranque quente (Activity nova, processo vivo) | 475 | 261 | -45% | ms |
| Arranque quente até ao Início utilizável | 475 | 274 | -42% | ms |
| Abrir a página de serviço (Displayed) | 266 | 259 | -3% | ms |
| Página de serviço: 1ª imagem do destaque | 356 | 353 | -1% | ms |
| Abrir a ficha (Displayed) | 191 | 157 | -18% | ms |
| Ficha: meta pronta | 169 | 169 | +0% | ms |
| Início, tecla segurada: quadros desenhados | 476 | 638 | +34% |  |
| Início, tecla segurada: quadros lentos | 100.0 | 98.9 | -1% | % |
| Início, tecla segurada: tempo de quadro p50 | 57.0 | 38.0 | -33% | ms |
| Início, tecla segurada: p90 | 85.0 | 61.0 | -28% | ms |
| Início, tecla segurada: p95 | 93.0 | 69.0 | -26% | ms |
| Início, tecla segurada: p99 | 117.0 | 93.0 | -21% | ms |
| Início, tecla segurada: vsyncs perdidos | 231.0 | 154.0 | -33% |  |
| Início, tecla segurada: thread da tela lenta | 164.0 | 154.0 | -6% |  |
| Início, tecla segurada: envios de bitmap lentos | 7.0 | 8.0 | +14% |  |
| Início, tecla segurada: comandos de desenho lentos | 473.0 | 499.0 | +5% |  |
| Página do serviço, filas com tecla segurada: quadros desenhados | 697 | 850 | +22% |  |
| Página do serviço, filas com tecla segurada: quadros lentos | 100.0 | 99.29 | -1% | % |
| Página do serviço, filas com tecla segurada: tempo de quadro p50 | 77.0 | 61.0 | -21% | ms |
| Página do serviço, filas com tecla segurada: p90 | 117.0 | 93.0 | -21% | ms |
| Página do serviço, filas com tecla segurada: p95 | 133.0 | 105.0 | -21% | ms |
| Página do serviço, filas com tecla segurada: p99 | 150.0 | 133.0 | -11% | ms |
| Página do serviço, filas com tecla segurada: vsyncs perdidos | 424.0 | 458.0 | +8% |  |
| Página do serviço, filas com tecla segurada: thread da tela lenta | 278.0 | 339.0 | +22% |  |
| Página do serviço, filas com tecla segurada: envios de bitmap lentos | 29.0 | 37.0 | +28% |  |
| Página do serviço, filas com tecla segurada: comandos de desenho lentos | 686.0 | 815.0 | +19% |  |
| Página do serviço, 20 trocas de título: quadros desenhados | 188 | 205 | +9% |  |
| Página do serviço, 20 trocas de título: quadros lentos | 100.0 | 96.59 | -3% | % |
| Página do serviço, 20 trocas de título: tempo de quadro p50 | 69.0 | 61.0 | -12% | ms |
| Página do serviço, 20 trocas de título: p90 | 109.0 | 85.0 | -22% | ms |
| Página do serviço, 20 trocas de título: p95 | 125.0 | 93.0 | -26% | ms |
| Página do serviço, 20 trocas de título: p99 | 150.0 | 117.0 | -22% | ms |
| Página do serviço, 20 trocas de título: vsyncs perdidos | 113.0 | 112.0 | -1% |  |
| Página do serviço, 20 trocas de título: thread da tela lenta | 72.0 | 75.0 | +4% |  |
| Página do serviço, 20 trocas de título: envios de bitmap lentos | 1.0 | 3.0 | +200% |  |
| Página do serviço, 20 trocas de título: comandos de desenho lentos | 186.0 | 181.0 | -3% |  |
| Ficha, 20 descidas à segunda página: quadros desenhados | 239 | 266 | +11% |  |
| Ficha, 20 descidas à segunda página: quadros lentos | 92.05 | 92.48 | +0% | % |
| Ficha, 20 descidas à segunda página: tempo de quadro p50 | 121.0 | 89.0 | -26% | ms |
| Ficha, 20 descidas à segunda página: p90 | 200.0 | 150.0 | -25% | ms |
| Ficha, 20 descidas à segunda página: p95 | 200.0 | 150.0 | -25% | ms |
| Ficha, 20 descidas à segunda página: p99 | 250.0 | 200.0 | -20% | ms |
| Ficha, 20 descidas à segunda página: vsyncs perdidos | 134.0 | 123.0 | -8% |  |
| Ficha, 20 descidas à segunda página: thread da tela lenta | 75.0 | 94.0 | +25% |  |
| Ficha, 20 descidas à segunda página: envios de bitmap lentos | 1.0 | 2.0 | +100% |  |
| Ficha, 20 descidas à segunda página: comandos de desenho lentos | 219.0 | 246.0 | +12% |  |
| Memória depois de 50 fichas: PSS total | 150777 | 154208 | +2% | KB |
| Memória depois de 50 fichas: heap Java | 19300 | 21464 | +11% | KB |
| Memória depois de 50 fichas: heap nativo | 106556 | 109676 | +3% | KB |
| Memória depois de 50 fichas: gráficos | 0 | 0 |  | KB |
| Memória depois de 50 fichas: Views vivas | 447 | 684 | +53% |  |
| Memória depois de 50 fichas: ViewRootImpl | 3 | 4 | +33% |  |
| Memória depois de 50 fichas: Activities vivas | 3 | 4 | +33% |  |
| Memória depois de 50 fichas: AppContexts | 9 | 11 | +22% |  |
| Rede nas fichas: pedidos de rede (catálogos/Cinemeta) | 50 | 50 | +0% |  |
| Rede nas fichas: endereços distintos | 34 | 34 | +0% |  |
| Rede nas fichas: pedidos repetidos | 16 | 16 | +0% |  |
| StrictMode: violações na thread da tela | 0 | 0 |  |  |
| Overdraw inicio: overdraw 1x | 31.98 | 79.69 | +149% | % do ecrã |
| Overdraw inicio: 2x | 14.09 | 12.41 | -12% | % do ecrã |
| Overdraw inicio: 3x | 46.35 | 0.1 | -100% | % do ecrã |
| Overdraw inicio: 4x+ | 2.65 | 5.75 | +117% | % do ecrã |
| Overdraw servico: overdraw 1x | 13.47 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 2x | 18.6 | 34.47 | +85% | % do ecrã |
| Overdraw servico: 3x | 0.06 | 0.0 | -100% | % do ecrã |
| Overdraw servico: 4x+ | 65.45 | 65.45 | +0% | % do ecrã |
| Overdraw ficha: overdraw 1x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 2x | 36.3 | 63.57 | +75% | % do ecrã |
| Overdraw ficha: 3x | 0.0 | 0.0 |  | % do ecrã |
| Overdraw ficha: 4x+ | 30.85 | 17.76 | -42% | % do ecrã |

### Imagens descodificadas contra o tamanho no ecrã (razão de pixéis; 1,0 = exato)

| Tipo | Antes (média / máx.) | Depois (média / máx.) |
|---|---|---|
| backdrop | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |
| episodio | 1.0 / 1.0 (115 img, RGB_565) | 1.0 / 1.0 (112 img, RGB_565) |
| poster | 1.0 / 1.0 (125 img, RGB_565) | 1.0 / 1.0 (127 img, RGB_565) |
| spot | 1.0 / 1.0 (50 img, RGB_565) | 1.0 / 1.0 (50 img, RGB_565) |

### StrictMode: de onde vêm as violações

- antes: {}
- depois: {}
- tipos antes: {}; depois: {}
- fugas de Activity antes: []; depois: []

### Pedidos repetidos (antes / depois)

- antes: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]
- depois: [['v3-cinemeta.strem.io/catalog/series/top/genre=Drama.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/59.json', 2], ['v3-cinemeta.strem.io/meta/series/tt37433759.json', 2], ['v3-cinemeta.strem.io/meta/series/tt5622316.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/66.json', 2], ['v3-cinemeta.strem.io/meta/series/tt12324366.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/61.json', 2], ['v3-cinemeta.strem.io/meta/series/tt36475261.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/75.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39395275.json', 2], ['gabrielxyz404.github.io/GABIFLIX/data/desc/54.json', 2], ['v3-cinemeta.strem.io/meta/series/tt39443954.json', 2]]

Erros do próprio teste: antes []; depois []
Fatais: antes 0; depois 0

## Aspeto: diferença de pixéis entre as capturas antes/depois (um pixel conta se algum canal difere mais de 24/255)

| Captura | Pixéis diferentes | Diferença média | Caixa da diferença |
|---|---|---|---|
| 01-inicio-servico0 | 0.000% | 0.075 |  |
| 02-inicio-servico3 | 0.000% | 0.065 |  |
| 03-inicio-continuar | 0.000% | 0.061 |  |
| 04-servico-topo | 0.000% | 0.330 |  |
| 05-servico-fila1 | 0.002% | 0.454 | x 1696–1919, y 27–436 |
| 06-servico-fila1-item3 | 0.000% | 0.049 |  |
| 07-servico-fila2-item2 | 0.000% | 0.041 |  |
| 08-servico-fila3-item3 | 0.000% | 0.038 |  |
| 09-ficha-serie | 0.000% | 0.021 |  |
| 10-ficha-filme | 0.000% | 0.007 |  |
| dpad-disney_inicio-fim | 27.090% | 18.047 | x 61–1919, y 0–971 |
| dpad-netflix_inicio-fim | 23.739% | 18.746 | x 60–1919, y 0–971 |
| ficha-episodios | 0.000% | 0.011 |  |
| ficha-episodios-fim | 0.000% | 0.002 |  |
| ficha-serie | 0.000% | 0.020 |  |
| grade-aberta | 0.000% | 0.047 |  |
| grade-fim | 36.053% | 39.559 | x 58–1847, y 149–1079 |
| overdraw-ficha | 52.233% | 16.546 | x 0–1919, y 480–1079 |
| overdraw-inicio | 84.334% | 19.476 | x 0–1919, y 0–1079 |
| overdraw-servico | 17.553% | 17.355 | x 0–671, y 0–971 |
| pesquisa-resultados | 0.000% | 0.000 |  |
