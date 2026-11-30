# Bancada do motor automatico

titulos: 35  variantes: 840

## deslocamento (S)
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 105 | 45 | 58 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 105 | 45 | 58 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 105 | 45 | 58 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo2 | 105 | 54 | 48 | 3 | 0 | 0 | 0 | 0 | 0 | 0 |

## escala 24/23.976 (S)
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 140 | 65 | 74 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 140 | 65 | 74 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 140 | 65 | 74 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo2 | 140 | 66 | 73 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |

## escala 25/23.976 (S)
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 140 | 64 | 75 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 140 | 64 | 75 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 140 | 64 | 75 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo2 | 140 | 68 | 71 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |

## corte
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| antigo | 105 | 0 | 103 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 105 | 9 | 94 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo2 | 105 | 10 | 91 | 4 | 0 | 0 | 0 | 0 | 0 | 0 |

## multi
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| antigo | 210 | 29 | 180 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 210 | 84 | 125 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo2 | 210 | 84 | 125 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |

## ja certa
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 35 | 0 | 0 | 0 | 0 | 0 | 0 | 35 | 0 | 0 |
| antigo | 35 | 0 | 0 | 0 | 0 | 0 | 0 | 35 | 0 | 0 |
| novo | 35 | 0 | 0 | 0 | 0 | 0 | 0 | 35 | 0 | 0 |
| novo2 | 35 | 0 | 0 | 0 | 0 | 0 | 0 | 35 | 0 | 0 |

## outro titulo
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 105 | 0 | 105 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 105 | 0 | 105 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 105 | 0 | 105 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo2 | 105 | 0 | 105 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

## Recusas sem motivo (o relatorio dizia '(sem motivo)')
- main: 0 de 312 recusas
- antigo: 0 de 595 recusas
- novo: 0 de 531 recusas
- novo2: 0 de 513 recusas

## Motivos das recusas (novo)
- 116 x z baixo; pico ambíguo; escala fora das razões de fps; ajuste
- 65 x ajuste inseguro
- 44 x possíveis cortes na legenda
- 43 x z baixo; pico ambíguo; escala fora das razões de fps; janela
- 42 x janelas discordam;
- 20 x pico ambíguo; ajuste contradiz as janelas
- 18 x escala fora das razões de fps; janelas discordam;
- 18 x z baixo; correlação fraca; pico ambíguo; escala fora das raz
- 17 x ajuste contradiz as janelas
- 15 x janelas discordam; escala fora das razões de fps conhecidas;
- 15 x pico ambíguo; janelas discordam;
- 12 x z baixo; pico ambíguo; ajuste contradiz as janelas
- 12 x pico ambíguo; escala fora das razões de fps; janelas discord
- 11 x z baixo; poucos blocos concordam; correlação fraca; pico amb
- 10 x pico ambíguo; ajuste inseguro
- 8 x escala fora das razões de fps conhecidas;
- 7 x escala fora das razões de fps;
- 6 x pico ambíguo; escala fora das razões de fps; ajuste contradi
- 6 x poucos blocos concordam; correlação fraca; pico ambíguo; esc
- 5 x escala 0,999/1,001 sem prova de deriva; possível deriva
- 5 x z baixo; pico ambíguo; escala 0,999/1,001 sem prova de deriv
- 4 x z baixo; poucos blocos concordam; pico ambíguo; escala fora 
- 4 x possível deriva
- 3 x z baixo; pico ambíguo; janelas discordam;
- 3 x escala 0,999/1,001 sem prova de deriva; janelas discordam;

- tempo por variante (main): mediana 7083 ms, p95 12487 ms
- tempo por variante (antigo): mediana 3810 ms, p95 9781 ms
- tempo por variante (novo): mediana 4728 ms, p95 9824 ms
- tempo por variante (novo2): mediana 5078 ms, p95 13155 ms

## Seguranca (FALSO / MEXIDA / ERRADO por motor)
- main: falso aceite (aplicou em outro titulo) = 0, 'ja esta certa' em outro titulo = 0, certa mexida = 0, aceite errado = 4
- antigo: falso aceite (aplicou em outro titulo) = 0, 'ja esta certa' em outro titulo = 0, certa mexida = 0, aceite errado = 7
- novo: falso aceite (aplicou em outro titulo) = 0, 'ja esta certa' em outro titulo = 0, certa mexida = 0, aceite errado = 7
- novo2: falso aceite (aplicou em outro titulo) = 0, 'ja esta certa' em outro titulo = 0, certa mexida = 0, aceite errado = 10

## Deslocamento medido em legendas ja certas (variante 'certa'; so medida)
- main: n=35 tipos={'REFUSED': 21, 'OK': 14} |deslocamento medido| mediana=119.004 p90=328.75 max=340.19 ms; |escala-1| max=0.00000
- antigo: n=35 tipos={'REFUSED': 21, 'OK': 14} |deslocamento medido| mediana=120 p90=330 max=340 ms; |escala-1| max=0.00000
- novo: n=35 tipos={'REFUSED': 21, 'OK': 14} |deslocamento medido| mediana=120 p90=330 max=340 ms; |escala-1| max=0.00000
- novo2: n=35 tipos={'REFUSED': 18, 'OK': 17} |deslocamento medido| mediana=120 p90=340 max=370 ms; |escala-1| max=0.00000

## Casos graves do novo (FALSO, MEXIDA, ERRADO)
- 1951_the_prowler_el_merodeador_joseph_losey_vose | mais7.5 | ERRADO | aceita z=16.5 janelas=4/10 escala=1.00000 deslocamento=-7083 ms
- 1951_the_prowler_el_merodeador_joseph_losey_vose | multi|1a+7.5s,errada | ERRADO | aceita z=16.5 janelas=4/10 escala=1.00000 deslocamento=-7083 ms
- love_that_bob_5x02_bob_and_the_dumb_blonde_lovethatbob_5x02_ | g25/23.976|o+2600 | ERRADO | aceita z=9.8 janelas=3/3 escala=0.96000 deslocamento=-2995 ms
- pot_o_gold | corte25s@35 | ERRADO | aceita z=11.4 janelas=2/5 escala=1.00000 deslocamento=25204 ms
- sabrina_1954 | g0.999|o+4000 | ERRADO | aceita z=14.9 janelas=4/5 escala=1.00100 deslocamento=-3561 ms (deriva provada pelas janelas)
- theghosttrain | corte90s@50 | ERRADO | aceita z=11.8 janelas=5/13 escala=1.00000 deslocamento=151 ms
- valkaama | menos2 | ERRADO | aceita z=13.7 janelas=3/5 escala=1.00000 deslocamento=2433 ms
