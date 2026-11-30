# Bancada do motor automatico

titulos: 37  variantes: 888

## deslocamento (S)
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 111 | 42 | 67 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 111 | 42 | 67 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 111 | 42 | 67 | 2 | 0 | 0 | 0 | 0 | 0 | 0 |

## escala 24/23.976 (S)
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 148 | 62 | 85 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 148 | 62 | 85 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 148 | 62 | 85 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |

## escala 25/23.976 (S)
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 148 | 59 | 88 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 148 | 59 | 88 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 148 | 59 | 88 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |

## corte
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| antigo | 111 | 0 | 110 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 111 | 8 | 102 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |

## multi
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| antigo | 222 | 28 | 156 | 1 | 0 | 0 | 0 | 0 | 0 | 37 |
| novo | 222 | 83 | 99 | 1 | 0 | 0 | 2 | 0 | 0 | 37 |

## ja certa
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 37 | 0 | 0 | 0 | 0 | 0 | 0 | 37 | 0 | 0 |
| antigo | 37 | 0 | 0 | 0 | 0 | 0 | 0 | 37 | 0 | 0 |
| novo | 37 | 0 | 0 | 0 | 0 | 0 | 0 | 37 | 0 | 0 |

## outro titulo
| motor | n | certo | recusou | ERRADO | FALSO | FALSO-ok | MEXIDA | intacta | pulado | ERROR |
|---|---|---|---|---|---|---|---|---|---|---|
| main | 111 | 0 | 111 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| antigo | 111 | 0 | 111 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| novo | 111 | 0 | 111 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

## Recusas sem motivo (o relatorio dizia '(sem motivo)')
- main: 0 de 351 recusas
- antigo: 0 de 617 recusas
- novo: 0 de 552 recusas

## Motivos das recusas (novo)
- 109 x z baixo; pico ambíguo; escala fora das razões de fps; ajuste
- 73 x ajuste inseguro
- 44 x janelas discordam;
- 43 x possíveis cortes na legenda
- 40 x z baixo; pico ambíguo; escala fora das razões de fps; janela
- 23 x pico ambíguo; ajuste contradiz as janelas
- 22 x pico ambíguo; janelas discordam;
- 18 x ajuste contradiz as janelas
- 18 x escala fora das razões de fps; janelas discordam;
- 17 x pico ambíguo; escala fora das razões de fps; janelas discord
- 15 x janelas discordam; escala fora das razões de fps conhecidas;
- 12 x z baixo; correlação fraca; pico ambíguo; escala fora das raz
- 11 x z baixo; pico ambíguo; ajuste contradiz as janelas
- 10 x escala fora das razões de fps;
- 10 x pico ambíguo; ajuste inseguro
- 9 x z baixo; poucos blocos concordam; correlação fraca; pico amb
- 9 x escala fora das razões de fps conhecidas;
- 7 x pico ambíguo; escala fora das razões de fps; ajuste contradi
- 7 x pico ambíguo; escala 0,999/1,001 sem prova de deriva; ajuste
- 6 x pico ambíguo; escala 0,999/1,001 sem prova de deriva; janela
- 5 x escala 0,999/1,001 sem prova de deriva; possível deriva
- 5 x z baixo; pico ambíguo; escala 0,999/1,001 sem prova de deriv
- 5 x poucos blocos concordam; correlação fraca; pico ambíguo; esc
- 4 x pico ambíguo; escala 0,999/1,001 sem prova de deriva; possív
- 4 x possível deriva

- tempo por variante (main): mediana 5607 ms, p95 10523 ms
- tempo por variante (antigo): mediana 3136 ms, p95 8104 ms
- tempo por variante (novo): mediana 3843 ms, p95 8450 ms

## Seguranca (FALSO / MEXIDA / ERRADO por motor)
- main: falso aceite (aplicou em outro titulo) = 0, 'ja esta certa' em outro titulo = 0, certa mexida = 0, aceite errado = 4
- antigo: falso aceite (aplicou em outro titulo) = 0, 'ja esta certa' em outro titulo = 0, certa mexida = 0, aceite errado = 6
- novo: falso aceite (aplicou em outro titulo) = 0, 'ja esta certa' em outro titulo = 0, certa mexida = 2, aceite errado = 6

## Casos graves do novo (FALSO, MEXIDA, ERRADO)
- 1951_the_prowler_el_merodeador_joseph_losey_vose | mais7.5 | ERRADO | aceita z=16.5 janelas=4/10 escala=1.00000 deslocamento=-7083 ms
- 1951_the_prowler_el_merodeador_joseph_losey_vose | multi|1a+7.5s,errada | ERRADO | aceita z=16.5 janelas=4/10 escala=1.00000 deslocamento=-7083 ms
- love_that_bob_5x02_bob_and_the_dumb_blonde_lovethatbob_5x02_ | g25/23.976|o+2600 | ERRADO | aceita z=9.8 janelas=3/3 escala=0.96000 deslocamento=-2995 ms
- pot_o_gold | corte25s@35 | ERRADO | aceita z=11.4 janelas=2/5 escala=1.00000 deslocamento=25204 ms
- robin_hood_18_the_intruders_robin_hood_18_the_intruders | multi|certa,errada | MEXIDA | scan 1 cand em 447 ms; 2a tentativa com 8 janelas;  aceita z=14.9 janelas=6/7 escala=0.99900 deslocamento=716 ms (deriva provada pelas janelas)
- robin_hood_18_the_intruders_robin_hood_18_the_intruders | multi|errada,+3s,certa | MEXIDA | scan 2 cand em 1234 ms; 2a tentativa com 10 janelas;  aceita z=15.3 janelas=6/9 escala=0.99900 deslocamento=699 ms (deriva provada pelas janelas)
- sabrina_1954 | g0.999|o+4000 | ERRADO | aceita z=14.9 janelas=4/5 escala=1.00100 deslocamento=-3561 ms (deriva provada pelas janelas)
- valkaama | menos2 | ERRADO | aceita z=13.7 janelas=3/5 escala=1.00000 deslocamento=2433 ms
