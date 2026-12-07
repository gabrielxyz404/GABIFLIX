| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2314 ms | 1402 ms | -912 ms (-39 %) |
| ficha exibida, já com a app aberta (mediana) | 645 ms | 738 ms | +93 ms (+14 %) |
| dados prontos, já com a app aberta (mediana) | 743 ms | 757 ms | +14 ms (+2 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 110 ms | 116 ms | +6 ms (+5 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 111 ms | 116 ms | +5 ms (+5 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 18.2 % | 10.0 % | -8.2 % (-45 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3002 ms | 2079 ms | -923 ms (-31 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1227 ms | 568 ms | -659 ms (-54 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 3049 ms | 2242 ms | -807 ms (-26 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1238 ms | 624 ms | -614 ms (-50 %) |
| memória (PSS total) | 48147 KB | 49203 KB | +1056 KB (+2 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2513, 2386, 1430, 2243] quente [699, 738, 803, 645, 628, 640, 620]
amostras depois: frio [1397, 1407, 1358, 1411] quente [1465, 746, 628, 731, 791, 593, 755, 578]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 775 / 866 / 20 ms | 727 / 830 / 20 ms | -48 ms (-6.2 %) |
| dados prontos: mediana / p90 / n | 868 / 942 / 20 ms | 820 / 945 / 20 ms | -48 ms (-5.5 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 2080 / 2148 / 20 ms | 1362 / 1484 / 20 ms | -718 ms (-34.5 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
