| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2154 ms | 1732 ms | -422 ms (-20 %) |
| ficha exibida, já com a app aberta (mediana) | 690 ms | 692 ms | +2 ms (+0 %) |
| dados prontos, já com a app aberta (mediana) | 746 ms | 752 ms | +6 ms (+1 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 47617 KB | 49316 KB | +1699 KB (+4 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2432, 2223, 2086, 1973] quente [735, 835, 708, 690, 537, 628, 539]
amostras depois: frio [1688, 1739, 1726, 2011] quente [1719, 705, 769, 525, 641, 680, 573, 710]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 704 / 809 / 20 ms | 656 / 766 / 20 ms | -48 ms (-6.8 %) |
| dados prontos: mediana / p90 / n | 754 / 881 / 20 ms | 719 / 817 / 20 ms | -35 ms (-4.6 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
