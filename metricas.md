| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1638 ms | 1408 ms | -230 ms (-14 %) |
| ficha exibida, já com a app aberta (mediana) | 549 ms | 621 ms | +72 ms (+13 %) |
| dados prontos, já com a app aberta (mediana) | 622 ms | 658 ms | +36 ms (+6 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 45363 KB | 48031 KB | +2668 KB (+6 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1750, 1676, 1601, 1550] quente [532, 624, 632, 672, 549, 518, 517]
amostras depois: frio [1412, 1458, 1391, 1404] quente [1492, 602, 663, 583, 640, 647, 580, 581]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 633 / 747 / 20 ms | 572 / 687 / 20 ms | -61 ms (-9.6 %) |
| dados prontos: mediana / p90 / n | 653 / 807 / 20 ms | 684 / 763 / 20 ms | +31 ms (+4.7 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
