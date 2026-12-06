| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1452 ms | 1300 ms | -152 ms (-10 %) |
| ficha exibida, já com a app aberta (mediana) | 572 ms | 624 ms | +52 ms (+9 %) |
| dados prontos, já com a app aberta (mediana) | 661 ms | 630 ms | -31 ms (-5 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 102 ms | 104 ms | +2 ms (+2 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 102 ms | 104 ms | +2 ms (+2 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 13.6 % | 18.2 % | +4.6 % (+34 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2590 ms | 1992 ms | -598 ms (-23 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1204 ms | 616 ms | -588 ms (-49 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2646 ms | 1989 ms | -657 ms (-25 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1218 ms | 553 ms | -665 ms (-55 %) |
| memória (PSS total) | 48057 KB | 50614 KB | +2557 KB (+5 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1600, 1429, 1474, 1317] quente [631, 524, 572, 602, 549, 602, 538]
amostras depois: frio [1311, 1369, 1275, 1289] quente [1330, 648, 602, 742, 592, 611, 637, 591]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 544 / 644 / 20 ms | 574 / 699 / 20 ms | +30 ms (+5.5 %) |
| dados prontos: mediana / p90 / n | 608 / 709 / 20 ms | 642 / 784 / 20 ms | +34 ms (+5.6 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1814 / 1933 / 20 ms | 1183 / 1269 / 20 ms | -631 ms (-34.8 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
