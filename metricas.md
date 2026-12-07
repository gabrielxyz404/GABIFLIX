| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2290 ms | 1630 ms | -660 ms (-29 %) |
| ficha exibida, já com a app aberta (mediana) | 620 ms | 653 ms | +33 ms (+5 %) |
| dados prontos, já com a app aberta (mediana) | 749 ms | 700 ms | -49 ms (-7 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 100 ms | 100 ms | +0 ms (+0 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 100 ms | 100 ms | +0 ms (+0 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 18.2 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2973 ms | 2296 ms | -677 ms (-23 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1227 ms | 560 ms | -667 ms (-54 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2953 ms | 2490 ms | -463 ms (-16 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1233 ms | 654 ms | -579 ms (-47 %) |
| memória (PSS total) | 47663 KB | 49252 KB | +1589 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2241, 2289, 2295, 2290] quente [883, 629, 598, 620, 529, 542, 740]
amostras depois: frio [1560, 1717, 1641, 1619] quente [1628, 691, 658, 693, 544, 648, 611, 589]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 672 / 790 / 20 ms | 658 / 789 / 20 ms | -14 ms (-2.1 %) |
| dados prontos: mediana / p90 / n | 752 / 851 / 20 ms | 747 / 881 / 20 ms | -5 ms (-0.7 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1960 / 2056 / 20 ms | 1287 / 1491 / 20 ms | -673 ms (-34.3 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
