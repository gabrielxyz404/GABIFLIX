| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1506 ms | 1271 ms | -235 ms (-16 %) |
| ficha exibida, já com a app aberta (mediana) | 516 ms | 446 ms | -70 ms (-14 %) |
| dados prontos, já com a app aberta (mediana) | 579 ms | 471 ms | -108 ms (-19 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 90 ms | 90 ms | +0 ms (+0 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 90 ms | 90 ms | +0 ms (+0 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 13.6 % | 18.2 % | +4.6 % (+34 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 1966 ms | 1857 ms | -109 ms (-6 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 566 ms | 554 ms | -12 ms (-2 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 1910 ms | 1825 ms | -85 ms (-4 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 537 ms | 530 ms | -7 ms (-1 %) |
| memória (PSS total) | 49783 KB | 54177 KB | +4394 KB (+9 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1792, 1415, 1597, 1393] quente [571, 516, 482, 539, 568, 411, 434]
amostras depois: frio [1294, 1272, 1270, 1202] quente [1313, 397, 379, 492, 463, 395, 496, 430]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 570 / 667 / 20 ms | 606 / 699 / 20 ms | +36 ms (+6.3 %) |
| dados prontos: mediana / p90 / n | 648 / 747 / 20 ms | 674 / 799 / 20 ms | +26 ms (+4.0 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1174 / 1224 / 20 ms | 1158 / 1276 / 20 ms | -16 ms (-1.4 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
