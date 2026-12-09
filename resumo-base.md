- OK: semelhantes-rapido: primeira vez (sem cache): os dados chegam até 1 s depois da ficha completa (antes: >= 0,7 s só de espera + pedidos em série; a fila montada, abaixo, é o critério apertado) dados-meta=0.6610000133514404
- OK: semelhantes-rapido: a fila fica montada até 1,2 s depois da ficha completa (antes: >= 1,2 s só de espera) fila-meta=0.6770000457763672
- FALHA: semelhantes-rapido: a dica "Elenco e semelhantes" está à vista ~2 s depois de abrir ['Meia-Noite em Lisboa', '2024  ·  2h 1min  ·  Drama, Romance  ·', 'IMDb', '7.8', 'Um transportador de elite tem de entregar um órgão vital para salvar uma meni
- OK: semelhantes-rapido: segunda abertura: a fila vem da cache (disco) sem esperar pela rede (dados <= ficha completa) dados-meta=-0.10399985313415527
- FALHA: semelhantes-refina: a dica "Elenco e semelhantes" aparece sem esperar o catálogo lento (4 s) ['Filme Lento', '2026  ·  1h 38min  ·  Ação, Lento  ·', 'IMDb', '6.6', 'Um transportador de elite tem de entregar um órgão vital para salvar uma menina de sete 
- OK: semelhantes-refina: a lista refinada chegou com o foco dentro da fila 
- OK: semelhantes-refina: o foco e a posição não mudaram (a fila espera que o foco saia) ({'desc': 'Lento Dois', 'caixa': (336, 665, 562, 1005)}, {'desc': 'Lento Dois', 'caixa': (336, 665, 562, 1005)})
- OK: semelhantes-refina: ao sair e voltar, a fila já tem os títulos do catálogo lento (refinada) ['Lento Dois', 'Runner', 'Perseguição Final']
- FALHA: elenco: os 3 nomes do elenco que se veem, cada um com o seu círculo, e nenhum 4.o (['Semelhantes'], {'Alan Ritchson': None, 'Owen Wilson': None, 'Rodrigo Santoro': None})
- FALHA: elenco: à chegada, círculos com as iniciais (a foto ainda não chegou) {'Alan Ritchson': None, 'Owen Wilson': None, 'Rodrigo Santoro': None}
- OK: elenco: as fotos de quem tem chegaram e quem não tem ficou sem pedido repetido          1796819793.842  8440  8440 I GFFICHA : desceu: segunda pagina
         1796819798.822  8440  8440 I GFFICHA : elenco sem foto: Rodrigo Santoro
        
- FALHA: elenco: com a foto, o círculo deixa de ser liso (Alan e Owen: retrato; Rodrigo, sem foto: iniciais) {'Alan Ritchson': None, 'Owen Wilson': None, 'Rodrigo Santoro': None}
- FALHA: elenco: a foto entra sem deslocar nada (os nomes nas mesmas caixas) nem o foco ({}, '', '')
- OK: elenco: um só pedido em lote à Wikipédia com o elenco que se vê (3 nomes, nenhum do 4.o), com User-Agent FramePlay/ [['Alan Ritchson', 'Owen Wilson', 'Rodrigo Santoro']]
- OK: elenco: ao reabrir (processo novo) as fotos e o "sem foto" vêm do disco: nenhum pedido à Wikipédia []
- OK: sem falhas fatais (crash/ANR) []
