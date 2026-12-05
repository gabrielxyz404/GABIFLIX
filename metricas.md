| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1882 ms | 1435 ms | -447 ms (-24 %) |
| ficha exibida, já com a app aberta (mediana) | 504 ms | 530 ms | +26 ms (+5 %) |
| dados prontos, já com a app aberta (mediana) | 581 ms | 561 ms | -20 ms (-3 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 4.2 % | +0.0 % (+0 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 46683 KB | 48846 KB | +2163 KB (+5 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1993, 1965, 1799, 1492] quente [567, 723, 406, 623, 504, 503, 433]
amostras depois: frio [1345, 1577, 1425, 1445] quente [1379, 531, 469, 601, 493, 530, 643, 462]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 580 / 657 / 20 ms | 581 / 690 / 20 ms | +1 ms (+0.2 %) |
| dados prontos: mediana / p90 / n | 626 / 708 / 20 ms | 658 / 756 / 20 ms | +32 ms (+5.1 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
