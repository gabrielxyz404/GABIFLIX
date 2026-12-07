| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1574 ms | 1076 ms | -498 ms (-32 %) |
| ficha exibida, já com a app aberta (mediana) | 614 ms | 536 ms | -78 ms (-13 %) |
| dados prontos, já com a app aberta (mediana) | 660 ms | 612 ms | -48 ms (-7 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 104 ms | 102 ms | -2 ms (-2 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 104 ms | 102 ms | -2 ms (-2 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 9.1 % | -9.1 % (-50 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2537 ms | 1839 ms | -698 ms (-28 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1213 ms | 518 ms | -695 ms (-57 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2539 ms | 1897 ms | -642 ms (-25 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1205 ms | 520 ms | -685 ms (-57 %) |
| memória (PSS total) | 48516 KB | 49732 KB | +1216 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1598, 1633, 1542, 1551] quente [621, 669, 614, 475, 534, 641, 536]
amostras depois: frio [1068, 1117, 1066, 1084] quente [1085, 520, 596, 553, 491, 409, 609, 435]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 630 / 720 / 20 ms | 601 / 651 / 20 ms | -29 ms (-4.6 %) |
| dados prontos: mediana / p90 / n | 694 / 844 / 20 ms | 638 / 724 / 20 ms | -56 ms (-8.1 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1905 / 2065 / 20 ms | 1118 / 1255 / 20 ms | -787 ms (-41.3 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
