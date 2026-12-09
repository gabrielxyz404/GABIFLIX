| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1055 ms | 956 ms | -99 ms (-9 %) |
| ficha exibida, já com a app aberta (mediana) | 469 ms | 431 ms | -38 ms (-8 %) |
| dados prontos, já com a app aberta (mediana) | 495 ms | 461 ms | -34 ms (-7 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 70 ms | 77 ms | +7 ms (+10 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 71 ms | 77 ms | +6 ms (+8 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 4.5 % | 13.6 % | +9.1 % (+202 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 1633 ms | 1710 ms | +77 ms (+5 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 506 ms | 555 ms | +49 ms (+10 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 1712 ms | 1774 ms | +62 ms (+4 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 496 ms | 503 ms | +7 ms (+1 %) |
| memória (PSS total) | 49462 KB | 50208 KB | +746 KB (+2 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1086, 1182, 1010, 1024] quente [406, 469, 378, 389, 591, 502, 490]
amostras depois: frio [954, 1064, 929, 959] quente [465, 317, 431, 464, 460, 307, 311]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 427 / 500 / 20 ms | 434 / 494 / 20 ms | +7 ms (+1.6 %) |
| dados prontos: mediana / p90 / n | 481 / 566 / 20 ms | 490 / 554 / 20 ms | +9 ms (+1.9 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 961 / 1066 / 20 ms | 948 / 1025 / 20 ms | -13 ms (-1.4 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
