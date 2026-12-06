| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2028 ms | 1666 ms | -362 ms (-18 %) |
| ficha exibida, já com a app aberta (mediana) | 648 ms | 609 ms | -39 ms (-6 %) |
| dados prontos, já com a app aberta (mediana) | 763 ms | 679 ms | -84 ms (-11 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 105 ms | 100 ms | -5 ms (-5 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 105 ms | 100 ms | -5 ms (-5 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 18.2 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 10.0 % | 5.0 % | -5.0 % (-50 %) |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3008 ms | 2306 ms | -702 ms (-23 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1235 ms | 513 ms | -722 ms (-58 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2956 ms | 2352 ms | -604 ms (-20 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1242 ms | 565 ms | -677 ms (-55 %) |
| memória (PSS total) | 49498 KB | 50505 KB | +1007 KB (+2 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2401, 2021, 2035, 1586] quente [648, 584, 840, 706, 540, 558, 819]
amostras depois: frio [1519, 1784, 1715, 1616] quente [1740, 663, 549, 490, 497, 796, 567, 651]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 682 / 768 / 20 ms | 655 / 797 / 20 ms | -27 ms (-4.0 %) |
| dados prontos: mediana / p90 / n | 742 / 847 / 20 ms | 782 / 884 / 20 ms | +40 ms (+5.4 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1948 / 2054 / 20 ms | 1302 / 1482 / 20 ms | -646 ms (-33.2 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
