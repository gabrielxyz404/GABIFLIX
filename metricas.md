| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1616 ms | 1414 ms | -202 ms (-12 %) |
| ficha exibida, já com a app aberta (mediana) | 605 ms | 584 ms | -21 ms (-3 %) |
| dados prontos, já com a app aberta (mediana) | 677 ms | 622 ms | -55 ms (-8 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 47256 KB | 48801 KB | +1545 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1601, 1689, 1453, 1630] quente [699, 718, 562, 592, 621, 605, 507]
amostras depois: frio [1401, 1461, 1405, 1422] quente [1360, 585, 421, 583, 564, 702, 670, 489]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 634 / 723 / 20 ms | 634 / 724 / 20 ms | +0 ms (+0.0 %) |
| dados prontos: mediana / p90 / n | 702 / 763 / 20 ms | 692 / 822 / 20 ms | -10 ms (-1.4 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
