| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2270 ms | 1422 ms | -848 ms (-37 %) |
| ficha exibida, já com a app aberta (mediana) | 649 ms | 565 ms | -84 ms (-13 %) |
| dados prontos, já com a app aberta (mediana) | 704 ms | 625 ms | -79 ms (-11 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 100 ms | 100 ms | +0 ms (+0 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 100 ms | 103 ms | +3 ms (+3 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 22.7 % | 22.7 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 5.0 % | 0.0 % | -5.0 % (-100 %) |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2995 ms | 2098 ms | -897 ms (-30 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1219 ms | 510 ms | -709 ms (-58 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2973 ms | 2085 ms | -888 ms (-30 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1236 ms | 516 ms | -720 ms (-58 %) |
| memória (PSS total) | 47905 KB | 52982 KB | +5077 KB (+11 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2282, 2258, 1959, 2342] quente [719, 631, 818, 476, 658, 543, 649]
amostras depois: frio [1435, 1462, 1408, 1392] quente [1334, 642, 583, 547, 718, 487, 466, 472]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 642 / 785 / 20 ms | 607 / 793 / 20 ms | -35 ms (-5.5 %) |
| dados prontos: mediana / p90 / n | 688 / 827 / 20 ms | 686 / 840 / 20 ms | -2 ms (-0.3 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1895 / 2033 / 20 ms | 1166 / 1464 / 20 ms | -729 ms (-38.5 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
