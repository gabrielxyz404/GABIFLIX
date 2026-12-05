| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 1345 ms | 1214 ms | -131 ms (-10 %) |
| ficha exibida, já com a app aberta (mediana) | 476 ms | 500 ms | +24 ms (+5 %) |
| dados prontos, já com a app aberta (mediana) | 514 ms | 524 ms | +10 ms (+2 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 4.2 % | +0.0 % (+0 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| memória (PSS total) | 47432 KB | 49046 KB | +1614 KB (+3 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): PASSOU

amostras antes: frio [1458, 1444, 1246, 1140] quente [560, 508, 611, 386, 421, 397, 476]
amostras depois: frio [1182, 1195, 1232, 1340] quente [480, 521, 534, 492, 539, 500, 370]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 479 / 598 / 20 ms | 515 / 647 / 20 ms | +36 ms (+7.5 %) |
| dados prontos: mediana / p90 / n | 536 / 646 / 20 ms | 552 / 700 / 20 ms | +16 ms (+3.0 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: NÃO PASSOU (+7.5 %)
