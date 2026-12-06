| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2174 ms | 1666 ms | -508 ms (-23 %) |
| ficha exibida, já com a app aberta (mediana) | 643 ms | 655 ms | +12 ms (+2 %) |
| dados prontos, já com a app aberta (mediana) | 717 ms | 737 ms | +20 ms (+3 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 0.0 % | -4.2 % (-100 %) |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 100 ms | 98 ms | -2 ms (-2 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 100 ms | 98 ms | -2 ms (-2 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 18.2 % | +0.0 % (+0 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 2912 ms | 2288 ms | -624 ms (-21 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1238 ms | 543 ms | -695 ms (-56 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 2882 ms | 2341 ms | -541 ms (-19 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1238 ms | 583 ms | -655 ms (-53 %) |
| memória (PSS total) | 48418 KB | 50686 KB | +2268 KB (+5 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2355, 2275, 2031, 2074] quente [674, 723, 913, 610, 643, 605, 527]
amostras depois: frio [1866, 1651, 1664, 1667] quente [638, 769, 718, 764, 655, 497, 584]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 652 / 733 / 20 ms | 706 / 807 / 20 ms | +54 ms (+8.3 %) |
| dados prontos: mediana / p90 / n | 724 / 836 / 20 ms | 761 / 863 / 20 ms | +37 ms (+5.1 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1932 / 2040 / 20 ms | 1284 / 1438 / 20 ms | -648 ms (-33.5 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
