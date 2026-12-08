| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1635 ms | 1092 ms | -543 ms (-33 %) |
| ficha exibida, já com a app aberta (mediana) | 597 ms | 533 ms | -64 ms (-11 %) |
| dados prontos, já com a app aberta (mediana) | 673 ms | 610 ms | -63 ms (-9 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 104 ms | 104 ms | +0 ms (+0 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 104 ms | 105 ms | +1 ms (+1 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 13.6 % | 18.2 % | +4.6 % (+34 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2759 ms | 1973 ms | -786 ms (-28 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1206 ms | 523 ms | -683 ms (-57 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2612 ms | 2006 ms | -606 ms (-23 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1205 ms | 530 ms | -675 ms (-56 %) |
| memória (PSS total) | 47692 KB | 48835 KB | +1143 KB (+2 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1954, 1746, 1386, 1524] quente [645, 597, 445, 644, 618, 429, 506]
amostras depois: frio [1118, 1063, 1138, 1067] quente [464, 565, 448, 533, 553, 567, 483]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 626 / 678 / 20 ms | 606 / 686 / 20 ms | -20 ms (-3.2 %) |
| dados prontos: mediana / p90 / n | 713 / 823 / 20 ms | 668 / 734 / 20 ms | -45 ms (-6.3 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1920 / 2047 / 20 ms | 1166 / 1227 / 20 ms | -754 ms (-39.3 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
