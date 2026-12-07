| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2200 ms | 1604 ms | -596 ms (-27 %) |
| ficha exibida, já com a app aberta (mediana) | 562 ms | 674 ms | +112 ms (+20 %) |
| dados prontos, já com a app aberta (mediana) | 625 ms | 710 ms | +85 ms (+14 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 98 ms | 104 ms | +6 ms (+6 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 99 ms | 104 ms | +5 ms (+5 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 18.2 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 10.0 % | +10.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2969 ms | 2263 ms | -706 ms (-24 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1244 ms | 507 ms | -737 ms (-59 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2910 ms | 2384 ms | -526 ms (-18 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1244 ms | 667 ms | -577 ms (-46 %) |
| memória (PSS total) | 48311 KB | 49233 KB | +922 KB (+2 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): ATENÇÃO, mais lenta

amostras antes: frio [2290, 2333, 2111, 1783] quente [711, 824, 558, 759, 562, 506, 491]
amostras depois: frio [1602, 1606, 1570, 1670] quente [1702, 705, 642, 584, 719, 568, 626, 874]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 634 / 778 / 20 ms | 677 / 777 / 20 ms | +43 ms (+6.8 %) |
| dados prontos: mediana / p90 / n | 722 / 864 / 20 ms | 740 / 923 / 20 ms | +18 ms (+2.5 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1928 / 2068 / 20 ms | 1254 / 1411 / 20 ms | -674 ms (-35.0 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
