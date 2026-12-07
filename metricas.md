| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2482 ms | 1747 ms | -735 ms (-30 %) |
| ficha exibida, já com a app aberta (mediana) | 681 ms | 711 ms | +30 ms (+4 %) |
| dados prontos, já com a app aberta (mediana) | 761 ms | 777 ms | +16 ms (+2 %) |
| quadros lentos ao navegar (botoes) | 0.0 % | 0.0 % | +0.0 % () |
| quadros lentos ao navegar (paginas) | 100.0 % | 100.0 % | +0.0 % (+0 %) |
| janela das fontes abre (mediana, do OK à janela) | 108 ms | 108 ms | +0 ms (+0 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 108 ms | 108 ms | +0 ms (+0 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 22.7 % | 18.2 % | -4.5 % (-20 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | 0.0 % | 0.0 % | +0.0 % () |
| Semelhantes (1.a vez, sem cache): fila montada, do toque (mediana) | 3145 ms | 2491 ms | -654 ms (-21 %) |
| Semelhantes (1.a vez, sem cache): fila montada, depois da ficha completa (mediana) | 1228 ms | 639 ms | -589 ms (-48 %) |
| Semelhantes (repetida): fila montada, do toque (mediana) | 3032 ms | 2582 ms | -450 ms (-15 %) |
| Semelhantes (repetida): fila montada, depois da ficha completa (mediana) | 1217 ms | 607 ms | -610 ms (-50 %) |
| memória (PSS total) | 46781 KB | 49282 KB | +2501 KB (+5 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [2504, 2540, 2080, 2459] quente [778, 569, 693, 681, 533, 659, 826]
amostras depois: frio [1740, 1665, 1837, 1754] quente [1636, 679, 804, 700, 658, 722, 533, 873]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 639 / 792 / 20 ms | 698 / 816 / 20 ms | +59 ms (+9.2 %) |
| dados prontos: mediana / p90 / n | 714 / 864 / 20 ms | 754 / 886 / 20 ms | +40 ms (+5.6 %) |
| fila Semelhantes montada (do toque): mediana / p90 / n | 1923 / 2071 / 20 ms | 1305 / 1513 / 20 ms | -618 ms (-32.1 %) |

Critério da ficha: mediana a quente depois <= antes + 10 % (o ruído do emulador entre rondas é de ~5 %; a ficha ganhou a linha do elenco): PASSOU
