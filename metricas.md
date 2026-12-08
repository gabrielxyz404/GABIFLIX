| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2126 ms | 1418 ms | -708 ms (-33 %) |
| ficha exibida, já com a app aberta (mediana) | 670 ms | 620 ms | -50 ms (-7 %) |
| dados prontos, já com a app aberta (mediana) | 784 ms | 640 ms | -144 ms (-18 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 102 ms | 107 ms | +5 ms (+5 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 102 ms | 108 ms | +6 ms (+6 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 18.2 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 5.0 % | 15.0 % | +10.0 % (+200 %) |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3235 ms | 2238 ms | -997 ms (-31 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1259 ms | 559 ms | -700 ms (-56 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 3109 ms | 2130 ms | -979 ms (-31 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1235 ms | 554 ms | -681 ms (-55 %) |
| memória (PSS total) | 48569 KB | 53295 KB | +4726 KB (+10 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2350, 2377, 1871, 1903] quente [788, 582, 685, 548, 640, 670, 743]
amostras depois: frio [1388, 1444, 1392, 1447] quente [1410, 592, 682, 687, 627, 614, 551, 553]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 698 / 803 / 20 ms | 714 / 810 / 20 ms | +16 ms (+2.3 %) |
| dados prontos: mediana / p90 / n | 798 / 889 / 20 ms | 788 / 943 / 20 ms | -10 ms (-1.3 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 2002 / 2096 / 20 ms | 1334 / 1435 / 20 ms | -668 ms (-33.4 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
