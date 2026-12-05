| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1376 ms | 1235 ms | -141 ms (-10 %) |
| ficha exibida, já com a app aberta (mediana) | 558 ms | 550 ms | -8 ms (-1 %) |
| dados prontos, já com a app aberta (mediana) | 595 ms | 576 ms | -19 ms (-3 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 46677 KB | 48293 KB | +1616 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1360, 1507, 1392, 1230] quente [1162, 529, 581, 703, 483, 678, 420, 535]
amostras depois: frio [1193, 1257, 1298, 1213] quente [1251, 529, 563, 518, 592, 538, 415, 570]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 520 / 571 / 20 ms | 518 / 668 / 20 ms | -2 ms (-0.4 %) |
| dados prontos: mediana / p90 / n | 565 / 659 / 20 ms | 577 / 711 / 20 ms | +12 ms (+2.1 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
