| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1456 ms | 1014 ms | -442 ms (-30 %) |
| ficha exibida, já com a app aberta (mediana) | 528 ms | 526 ms | -2 ms (-0 %) |
| dados prontos, já com a app aberta (mediana) | 621 ms | 521 ms | -100 ms (-16 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 101 ms | 102 ms | +1 ms (+1 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 101 ms | 102 ms | +1 ms (+1 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 13.6 % | 9.5 % | -4.1 % (-30 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2590 ms | 1877 ms | -713 ms (-28 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1216 ms | 517 ms | -699 ms (-57 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2514 ms | 1877 ms | -637 ms (-25 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1204 ms | 508 ms | -696 ms (-58 %) |
| memória (PSS total) | 47533 KB | 48736 KB | +1203 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1491, 1649, 1421, 1323] quente [590, 525, 568, 528, 477, 523, 670]
amostras depois: frio [988, 1039, 1115, 940] quente [1001, 465, 438, 503, 549, 350, 558, 592]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 556 / 651 / 20 ms | 583 / 662 / 20 ms | +27 ms (+4.9 %) |
| dados prontos: mediana / p90 / n | 602 / 719 / 20 ms | 628 / 705 / 20 ms | +26 ms (+4.3 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1832 / 1923 / 20 ms | 1136 / 1227 / 20 ms | -696 ms (-38.0 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
