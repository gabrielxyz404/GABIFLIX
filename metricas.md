| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1856 ms | 1254 ms | -602 ms (-32 %) |
| ficha exibida, já com a app aberta (mediana) | 667 ms | 473 ms | -194 ms (-29 %) |
| dados prontos, já com a app aberta (mediana) | 725 ms | 471 ms | -254 ms (-35 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 90 ms | 92 ms | +2 ms (+2 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 90 ms | 92 ms | +2 ms (+2 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 18.2 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2889 ms | 2043 ms | -846 ms (-29 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1217 ms | 562 ms | -655 ms (-54 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2823 ms | 1893 ms | -930 ms (-33 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1224 ms | 542 ms | -682 ms (-56 %) |
| memória (PSS total) | 48530 KB | 52066 KB | +3536 KB (+7 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2134, 2212, 1579, 1435] quente [667, 728, 718, 939, 613, 528, 577]
amostras depois: frio [1199, 1285, 1223, 1345] quente [1231, 552, 543, 395, 589, 383, 403, 393]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 614 / 769 / 20 ms | 582 / 734 / 21 ms | -32 ms (-5.2 %) |
| dados prontos: mediana / p90 / n | 674 / 786 / 20 ms | 648 / 753 / 20 ms | -26 ms (-3.9 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1878 / 1992 / 20 ms | 1152 / 1263 / 20 ms | -726 ms (-38.7 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
