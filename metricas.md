| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2190 ms | 1782 ms | -408 ms (-19 %) |
| ficha exibida, já com a app aberta (mediana) | 799 ms | 728 ms | -71 ms (-9 %) |
| dados prontos, já com a app aberta (mediana) | 898 ms | 805 ms | -93 ms (-10 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 128 ms | 127 ms | -1 ms (-1 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 128 ms | 127 ms | -1 ms (-1 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 27.3 % | 27.3 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 5.0 % | 15.0 % | +10.0 % (+200 %) |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3180 ms | 2560 ms | -620 ms (-19 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1240 ms | 614 ms | -626 ms (-50 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 3186 ms | 2719 ms | -467 ms (-15 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1257 ms | 598 ms | -659 ms (-52 %) |
| memória (PSS total) | 48647 KB | 50422 KB | +1775 KB (+4 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2296, 2166, 2166, 2215] quente [883, 799, 853, 675, 646, 727, 817]
amostras depois: frio [1741, 1882, 1637, 1824] quente [1760, 644, 797, 745, 698, 710, 672, 872]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 804 / 922 / 20 ms | 752 / 862 / 20 ms | -52 ms (-6.5 %) |
| dados prontos: mediana / p90 / n | 885 / 966 / 20 ms | 846 / 1018 / 20 ms | -39 ms (-4.4 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 2092 / 2173 / 20 ms | 1496 / 1671 / 20 ms | -596 ms (-28.5 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
