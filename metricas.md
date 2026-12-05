| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1498 ms | 1140 ms | -358 ms (-24 %) |
| ficha exibida, já com a app aberta (mediana) | 484 ms | 436 ms | -48 ms (-10 %) |
| dados prontos, já com a app aberta (mediana) | 496 ms | 468 ms | -28 ms (-6 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 46452 KB | 47641 KB | +1189 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1462, 1590, 1273, 1535] quente [485, 356, 444, 484, 486, 338, 484]
amostras depois: frio [1215, 1157, 1124, 1073] quente [481, 436, 362, 511, 359, 338, 478]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 416 / 505 / 20 ms | 412 / 506 / 20 ms | -4 ms (-1.0 %) |
| dados prontos: mediana / p90 / n | 458 / 534 / 20 ms | 444 / 587 / 20 ms | -14 ms (-3.1 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
