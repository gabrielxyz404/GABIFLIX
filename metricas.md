| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2340 ms | 1770 ms | -570 ms (-24 %) |
| ficha exibida, já com a app aberta (mediana) | 640 ms | 679 ms | +39 ms (+6 %) |
| dados prontos, já com a app aberta (mediana) | 802 ms | 719 ms | -83 ms (-10 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 108 ms | 104 ms | -4 ms (-4 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 109 ms | 104 ms | -5 ms (-5 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 18.2 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 5.0 % | +5.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3139 ms | 2544 ms | -595 ms (-19 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1234 ms | 556 ms | -678 ms (-55 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2982 ms | 2551 ms | -431 ms (-14 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1246 ms | 587 ms | -659 ms (-53 %) |
| memória (PSS total) | 49629 KB | 49905 KB | +276 KB (+1 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1671, 2593, 2425, 2255] quente [783, 705, 600, 835, 640, 511, 608]
amostras depois: frio [1842, 1810, 1730, 1260] quente [1719, 753, 687, 600, 667, 671, 777, 615]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 729 / 838 / 20 ms | 637 / 746 / 20 ms | -92 ms (-12.6 %) |
| dados prontos: mediana / p90 / n | 801 / 951 / 20 ms | 730 / 851 / 20 ms | -71 ms (-8.9 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 2006 / 2161 / 20 ms | 1246 / 1467 / 20 ms | -760 ms (-37.9 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
