| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1534 ms | 1404 ms | -130 ms (-8 %) |
| ficha exibida, já com a app aberta (mediana) | 566 ms | 495 ms | -71 ms (-13 %) |
| dados prontos, já com a app aberta (mediana) | 519 ms | 574 ms | +55 ms (+11 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 46937 KB | 48431 KB | +1494 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1197, 1563, 1532, 1535] quente [695, 569, 412, 527, 566, 587, 486]
amostras depois: frio [1486, 1493, 1321, 1318] quente [1333, 472, 508, 658, 580, 442, 482, 476]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 634 / 693 / 20 ms | 577 / 693 / 20 ms | -57 ms (-9.0 %) |
| dados prontos: mediana / p90 / n | 676 / 735 / 20 ms | 616 / 744 / 20 ms | -60 ms (-8.9 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
