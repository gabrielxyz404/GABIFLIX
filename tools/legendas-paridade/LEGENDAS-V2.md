# Motor de legendas v2: parte partilhada (Android primeiro, Mac a seguir)

Referência: `/home/claude/mac-prints/legendas-analise/ESPEC-legendas-v2.md`. Código Java de referência: `android/app/src/main/java/io/github/gabrielxyz404/gabiflix/audiosync/AudioSyncSession.java`.

## O que o agente Mac aplica igual
1. **`planNear`**: o Swift já existe; tem de dar EXATAMENTE as linhas de `tools/legendas-paridade/expected-near.txt` (gerado por `NearVectors.java`, legendas por LCG de 32 bits: `st = (st*1103515245 + 12345) & 0x7fffffff`). Formato: `plano dur n len pos gap -> inicio,len;...`.
2. **`analyzeNear`** (Java, porte do Swift) com duas diferenças que o Swift deve receber:
   - `early2` (decisão com 2 janelas: escala 1, aceite, sem suspeita de deriva, `winsAgree >= 2`): **desligado** (`AudioSyncCore.EARLY2 = false`) até a bancada provar zero legendas certas estragadas. Manter desligado no Mac.
   - parâmetro `Stop`/`Prefetch`: o prefetch recebe o plano das 3 janelas para a captura correr em fila enquanto o VAD da anterior corre noutra fila.
3. **Portas, `Decision.of`, banda morta (1100 ms), plano B**: inalterados (os vetores `tools/audio-integra/vectors.json` continuam a valer nos dois lados).
4. **Guarda de comprimento** (`AudioSyncCore.captureRaw`): `excesso = pcm_s - pedido_s`. Acima de 150 ms (e a janela não foi cortada por prazo) corta-se o excesso do FIM e regista-se `guarda de comprimento`. Janela cortada por prazo ou engasgo só serve com >= 40% do pedido (`MIN_PARTIAL`). O lado real do excesso é medido pelo teste de cliques (sonda), ver o relatório de provas.
5. **Referência fiável (moviehash coincide)**: `runConfirm` = UMA janela (a 1.ª do `planNear`), só CONFIRMA (Decision OK e `accepted`); nunca move a legenda. Se não confirma, segue a análise normal reaproveitando a janela (cache por início+comprimento).
6. **Tentativas**: recusa ou erro -> nova tentativa em 45 s (janelas novas, somando as ouvidas: `runMore`), depois 3 min, depois 10 min; no máximo 4. A marca "recusada" já não bloqueia o título. Engasgo/prazo nunca é definitivo: adia 1 a 10 min.
7. **Engasgo real**: o tempo do vídeo pára com o filme a tocar (> 1,5 s, fora de pausa do utilizador e a 6 s de um salto). A captura em curso é interrompida e retomada quando o filme anda; 4 engasgos adiam a análise.
8. **Prazo**: 240 s por análise e vigia duro de 300 s; resultado parcial com >= 2 janelas e as mesmas portas.

## Só Android (não portar)
Processo `:audiocap`, prioridade das threads (Android: sobe de 10 para 5 enquanto não há quadros perdidos), `MSG_PRIO`, fila de VAD no serviço.

## Itens de risco alto (decisão à 1.ª janela, banda morta proporcional)
Só avançam com bancada. Estado no relatório final do Android (ficheiro `docs`/mensagem do agente).
