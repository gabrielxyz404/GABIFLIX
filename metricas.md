| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1495 ms | 1066 ms | -429 ms (-29 %) |
| ficha exibida, já com a app aberta (mediana) | 476 ms | 398 ms | -78 ms (-16 %) |
| dados prontos, já com a app aberta (mediana) | 574 ms | 408 ms | -166 ms (-29 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 76 ms | 80 ms | +4 ms (+5 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 76 ms | 80 ms | +4 ms (+5 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 13.6 % | 13.6 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2513 ms | 1871 ms | -642 ms (-26 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1205 ms | 616 ms | -589 ms (-49 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2491 ms | 1830 ms | -661 ms (-27 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1210 ms | 526 ms | -684 ms (-57 %) |
| memória (PSS total) | 47822 KB | 50047 KB | +2225 KB (+5 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1559, 1772, 1431, 1289] quente [525, 476, 521, 448, 443, 477, 401]
amostras depois: frio [1060, 1100, 1072, 989] quente [1026, 496, 476, 422, 348, 337, 334, 375]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 566 / 672 / 20 ms | 553 / 609 / 21 ms | -13 ms (-2.3 %) |
| dados prontos: mediana / p90 / n | 604 / 730 / 20 ms | 612 / 641 / 20 ms | +8 ms (+1.3 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1825 / 1934 / 20 ms | 1100 / 1164 / 20 ms | -725 ms (-39.7 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
