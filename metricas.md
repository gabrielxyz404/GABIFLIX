| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2328 ms | 1704 ms | -624 ms (-27 %) |
| ficha exibida, já com a app aberta (mediana) | 665 ms | 653 ms | -12 ms (-2 %) |
| dados prontos, já com a app aberta (mediana) | 701 ms | 676 ms | -25 ms (-4 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 4.2 % | +0.0 % (+0 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 45565 KB | 48058 KB | +2493 KB (+5 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2244, 2412, 2475, 2175] quente [665, 568, 682, 547, 695, 681, 620]
amostras depois: frio [1659, 1839, 1748, 1573] quente [1847, 631, 705, 477, 641, 607, 728, 665]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 688 / 793 / 20 ms | 679 / 770 / 20 ms | -9 ms (-1.3 %) |
| dados prontos: mediana / p90 / n | 756 / 891 / 20 ms | 728 / 886 / 20 ms | -28 ms (-3.7 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
