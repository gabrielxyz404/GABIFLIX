| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1425 ms | 1204 ms | -221 ms (-16 %) |
| ficha exibida, já com a app aberta (mediana) | 478 ms | 614 ms | +136 ms (+28 %) |
| dados prontos, já com a app aberta (mediana) | 599 ms | 644 ms | +45 ms (+8 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 87 ms | 88 ms | +1 ms (+1 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 87 ms | 88 ms | +1 ms (+1 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 13.6 % | 18.2 % | +4.6 % (+34 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 1877 ms | 2009 ms | +132 ms (+7 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 544 ms | 548 ms | +4 ms (+1 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 1782 ms | 1892 ms | +110 ms (+6 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 501 ms | 555 ms | +54 ms (+11 %) |
| memória (PSS total) | 50027 KB | 53039 KB | +3012 KB (+6 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): ATENÇÃO, mais lenta

amostras antes: frio [1365, 1525, 1485, 1275] quente [610, 408, 466, 478, 566, 536, 439]
amostras depois: frio [1109, 1210, 1225, 1199] quente [1143, 621, 607, 647, 595, 488, 623, 531]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 544 / 648 / 20 ms | 506 / 598 / 20 ms | -38 ms (-7.0 %) |
| dados prontos: mediana / p90 / n | 622 / 729 / 20 ms | 594 / 665 / 20 ms | -28 ms (-4.5 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1092 / 1218 / 20 ms | 1096 / 1214 / 20 ms | +4 ms (+0.4 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
