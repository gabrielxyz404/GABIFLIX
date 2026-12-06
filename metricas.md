| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1802 ms | 1426 ms | -376 ms (-21 %) |
| ficha exibida, já com a app aberta (mediana) | 587 ms | 580 ms | -7 ms (-1 %) |
| dados prontos, já com a app aberta (mediana) | 671 ms | 602 ms | -69 ms (-10 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 4.2 % | +0.0 % (+0 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| janela das fontes abre (mediana, do OK à janela) | 87 ms | 92 ms | +5 ms (+6 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 87 ms | 92 ms | +5 ms (+6 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 0.0 % | 18.2 % | +18.2 % () |
| quadros lentos na janela das fontes (fontes-horizontal) | None | 0.0 | |
| memória (PSS total) | 46306 KB | 48301 KB | +1995 KB (+4 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1909, 1818, 1744, 1785] quente [749, 501, 531, 667, 587, 581, 634]
amostras depois: frio [1423, 1453, 1428, 1318] quente [1496, 712, 556, 564, 623, 420, 470, 595]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 628 / 711 / 20 ms | 638 / 698 / 20 ms | +10 ms (+1.6 %) |
| dados prontos: mediana / p90 / n | 690 / 771 / 20 ms | 705 / 812 / 20 ms | +15 ms (+2.2 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
