| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1902 ms | 1696 ms | -206 ms (-11 %) |
| ficha exibida, já com a app aberta (mediana) | 601 ms | 606 ms | +5 ms (+1 %) |
| dados prontos, já com a app aberta (mediana) | 647 ms | 646 ms | -1 ms (-0 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 100 ms | 102 ms | +2 ms (+2 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 100 ms | 105 ms | +5 ms (+5 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 22.7 % | +4.5 % (+25 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 5.0 % | 0.0 % | -5.0 % (-100 %) |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3013 ms | 2796 ms | -217 ms (-7 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1252 ms | 615 ms | -637 ms (-51 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2984 ms | 2567 ms | -417 ms (-14 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1243 ms | 645 ms | -598 ms (-48 %) |
| memória (PSS total) | 48240 KB | 50510 KB | +2270 KB (+5 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2412, 2181, 1624, 1622] quente [664, 673, 601, 577, 730, 525, 551]
amostras depois: frio [1676, 1734, 1628, 1716] quente [1615, 780, 485, 590, 623, 564, 705, 548]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 694 / 789 / 20 ms | 676 / 811 / 20 ms | -18 ms (-2.6 %) |
| dados prontos: mediana / p90 / n | 754 / 917 / 20 ms | 749 / 870 / 20 ms | -5 ms (-0.7 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1960 / 2123 / 20 ms | 1344 / 1477 / 20 ms | -616 ms (-31.4 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
