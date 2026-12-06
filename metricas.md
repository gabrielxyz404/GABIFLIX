| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2022 ms | 1992 ms | -30 ms (-1 %) |
| ficha exibida, já com a app aberta (mediana) | 593 ms | 647 ms | +54 ms (+9 %) |
| dados prontos, já com a app aberta (mediana) | 623 ms | 663 ms | +40 ms (+6 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 114 ms | 104 ms | -10 ms (-9 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 114 ms | 104 ms | -10 ms (-9 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 27.3 % | 13.6 % | -13.700000000000001 % (-50 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 15.0 % | 0.0 % | -15.0 % (-100 %) |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3182 ms | 2427 ms | -755 ms (-24 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1260 ms | 549 ms | -711 ms (-56 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 3297 ms | 2416 ms | -881 ms (-27 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1266 ms | 603 ms | -663 ms (-52 %) |
| memória (PSS total) | 48274 KB | 50402 KB | +2128 KB (+4 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2103, 1882, 2148, 1942] quente [726, 508, 594, 677, 473, 593, 585]
amostras depois: frio [2021, 1963, 2074, 1916] quente [1966, 761, 544, 530, 589, 685, 652, 642]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 619 / 778 / 20 ms | 704 / 808 / 20 ms | +85 ms (+13.7 %) |
| dados prontos: mediana / p90 / n | 706 / 893 / 20 ms | 774 / 887 / 20 ms | +68 ms (+9.6 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1921 / 2138 / 20 ms | 1304 / 1484 / 20 ms | -617 ms (-32.1 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: NÃO PASSOU (+13.7 %)
