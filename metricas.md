| medida | antes | depois | variação |
|---|---|---|---|
| ficha exibida, arranque frio (mediana) | 2073 ms | 1605 ms | -468 ms (-23 %) |
| ficha exibida, já com a app aberta (mediana) | 610 ms | 712 ms | +102 ms (+17 %) |
| dados prontos, já com a app aberta (mediana) | 640 ms | 822 ms | +182 ms (+28 %) |
| quadros lentos ao navegar (botoes) | 4.2 % | 4.2 % | +0.0 % (+0 %) |
| quadros lentos ao navegar (paginas) | None | 100.0 | |
| janela das fontes abre (mediana, do OK à janela) | 102 ms | 106 ms | +4 ms (+4 %) |
| lista de fontes visível (mediana, do OK à 1a lista) | 102 ms | 106 ms | +4 ms (+4 %) |
| quadros lentos na janela das fontes (fontes-vertical) | 4.8 % | 18.2 % | +13.399999999999999 % (+279 %) |
| quadros lentos na janela das fontes (fontes-horizontal) | None | 0.0 | |
| memória (PSS total) | 45772 KB | 48450 KB | +2678 KB (+6 %) |

Veredicto (abrir a ficha não pode ficar mais lenta: exibida já com a app aberta até +15 % e dados prontos até +120 ms): ATENÇÃO, mais lenta

amostras antes: frio [2131, 2015, 2268, 1621] quente [1577, 590, 596, 651, 623, 646, 488, 475]
amostras depois: frio [1574, 1664, 1530, 1636] quente [717, 740, 766, 632, 655, 712, 502]

### A quente, ABAB (mesmo emulador, rondas alternadas)
| medida (a quente, ABAB) | antes | depois | variação da mediana |
|---|---|---|---|
| ficha exibida: mediana / p90 / n | 645 / 891 / 20 ms | 670 / 748 / 20 ms | +25 ms (+3.9 %) |
| dados prontos: mediana / p90 / n | 708 / 976 / 20 ms | 724 / 842 / 20 ms | +16 ms (+2.3 %) |

Critério da ficha: mediana a quente depois <= antes + 5 %: PASSOU
