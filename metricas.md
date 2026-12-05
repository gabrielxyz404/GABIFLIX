| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2298 ms | 1706 ms | -592 ms (-26 %) |
| ficha exibida, já com a app aberta (mediana) | 622 ms | 609 ms | -13 ms (-2 %) |
| dados prontos, já com a app aberta (mediana) | 668 ms | 645 ms | -23 ms (-3 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 4.2 % | +0.0 % (+0 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 47907 KB | 49970 KB | +2063 KB (+4 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2005, 2233, 2382, 2364] quente [646, 765, 572, 727, 555, 622, 565]
amostras depois: frio [1646, 1751, 1795, 1661] quente [1668, 593, 542, 568, 690, 625, 593, 684]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 637 / 815 / 21 ms | 626 / 764 / 20 ms | -11 ms (-1.7 %) |
| dados prontos: mediana / p90 / n | 692 / 906 / 20 ms | 714 / 867 / 20 ms | +22 ms (+3.2 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
