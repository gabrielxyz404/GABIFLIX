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

## Alinhador: precisão e escala de fps (commits ec252f6f, 5dcc5154, b1f53449, 11fb5a29; ver AudioAligner.java)

Tudo em `AudioAligner.Params` (valores por omissão do Android). O Mac aplica o mesmo em Swift.

1. **Escala conhecida escolhida por RESÍDUO** (`scaleByResidual=true`, `snapResMs=250`, antes 120; `scaleMargin=0.7`, `scaleMarginMs=40`). Em `fineRefine`, para cada escala conhecida a menos de `snapAlpha` (3e-3) da escala ajustada,
   refaz-se o deslocamento com a escala fixa (`kb = (sy - ks*sx)/sw`) e calcula-se o rms ponderado dos resíduos das janelas; é candidata se o resíduo MÁXIMO <= `snapResMs`. Ganha a de menor rms só se tiver margem clara sobre
   TODAS as outras candidatas (e sobre 1,0 quando |alfa| é pequeno): `rms_melhor <= 0.7 * rms_outra` e diferença >= 40 ms. Sem margem clara: 1,0 se candidata e |alfa| <= 2*unitAlpha+1e-3, senão a de alfa mais próximo.
   Efeito medido (bancada, 2 filmes): legenda 25 fps (fator 1,0427) aceite em 4/6 e 6/6 posições (antes 2/6 e 3/6, recusada com "escala fora das razões de fps" apesar de 9/9 janelas a concordar).
2. **Refino por inícios de fala** (`onsetRefine=true`; ver a evidência exigida no fim desta secção): `onsetCorr(cues, windows, scale, offset, P)`. Inícios do VAD = frames (10 ms) com p>0,5 e 25 frames anteriores todos <=0,5. Inícios das cues = só cues de fala que começam >= `onsetGapMs` (600) depois do fim da
   anterior e a >= range+3 sigma das bordas da janela. Curva de deslocamento extra d em [-800,+800] passo 10: soma de `exp(-0,5((início - (cue+d))/sigma)^2)`, sigma 80 ms, só termos a <4 sigma; pico com parábola; contraste = pico / mediana da curva.
   Aplica-se `offset += d* - onsetLeadMs` SÓ se aceita, a legenda vai mesmo ser mexida (fora da banda morta ou escala != 1), sem segmentos, n >= 8 cues, contraste >= 1,5 e |d*| < 780. Legenda certa (banda morta) nunca é tocada. `Result.onsetN/onsetMed(=d*)/onsetMad(=contraste)/onsetApplied` são diagnóstico.
3. **Antecedência típica `onsetLeadMs = 250`**: as legendas aparecem ~0,2-0,4 s ANTES da fala (convenção). A correlação de inícios põe a cue exatamente no início da fala; descontamos 250 ms. Medido: o viés de ~440 ms que o Mac via NÃO era do estimador
   (NCC e inícios concordam) mas desta convenção: a legenda certa de referência (alass) tem a fala a começar 150-450 ms depois da cue conforme o filme. Constante 250 ms: erro mediano local 41-81 ms (his_girl_friday) e 127-173 ms (scarlet_street, cuja
   referência alass deriva ~350 ms ao longo do filme, por isso o erro não desce mais).
4. **Hash coincidente: entra direto na análise `near`** (`AudioSyncAuto.CONFIRM_FIRST=false`; a confirmação de 1 janela quase nunca confirma, por isso não atrasa nada). Se algum dia for ligada, usa o critério seguinte. Alternativas (`scanOthers`) testam-se primeiro com janelas perto da posição atual. Confirmação por hash com UMA janela (`runConfirm`): `AudioAligner.confirmOk(r,P)` = aceita E sem correção (inSync) E `nccMean >= confirmMinNcc (0.40)`. Fecha o buraco visto no Mac (legenda +3 s confirmada com ncc 0,21). Sem confirmação cai na análise normal.

### Ainda por validar (estado à data do push)
- Bancada `legendas-precisao` (3 filmes úteis de 6; night_of_the_living_dead, my_man_godfrey e the_stranger quase não têm janelas boas, o motor recusa: sem estragos mas sem ganhos): 0 certas estragadas em 18 casos com as flags novas; falta a corrida final com os valores por omissão e o cenário "hash coincidente mas legenda deslocada" (linhas CONF) — validado: confirmação por hash com 1 janela (CONF, 3 filmes x 6 posições x 6 variantes): 0 legendas deslocadas ou com fps trocado confirmadas, nem com o motor antigo nem com ncc>=0,40; MAS só 1 de 18 certas confirma (ncc de 1 janela raramente chega a 0,40), logo na prática a confirmação quase nunca poupa a análise completa: o ganho de tempo esperado dela fica por provar.
- fps 24 / 23,976 (fator 1,001): ainda recusa por "escala 0,999/1,001 sem prova de deriva" em ~1 posição em 6 por filme (recusa, nunca estraga).
- Constante 250 ms calibrada com apenas 2 filmes de domínio público e referência alass: validar com mais filmes e no bench300 do Mac antes de a tratar como definitiva.
- Testes unitários (NearTest etc.) com os novos valores por omissão: só correm no CI (legendas-v2); vetores `expected-near.txt` não foram regenerados para o alinhador (só cobrem o plano de janelas).

## Modo "Teste de legendas" (só Android, não portar)
Oculto: telemóvel = 7 toques na versão nas definições; TV = Definições > "Avançado: teste de legendas" (botão neutro em `tv/TvTopBar.java`, única alteração em `tv/`). Serviço em primeiro plano (`SubTestService`), motor puro em `SubTestEngine` (testado em JVM), relatório sem endereços/chaves em `SubTestReport`. Modos Poupança (fase leve em todos + áudio numa amostra; 3 janelas, não 1-2) e Completo; Wi-Fi ou dados móveis; limite 2/5/10/20/50 GB ou "Sem limite". Resultados: `resultados.json` + `resumo.txt`, partilha por folha do Android (telemóvel) ou ecrã de resumo (TV).
Provado nos emuladores (CI `legendas-teste`, servidor falso): telemóvel e TV a correr com o ecrã bloqueado, notificação com contador e dados, resumo sem segredos. A atividade é exportada só para os testes: o autoarranque só vale com servidor falso `http://10.0.2.2`.
Limites: não há prova com os 300 títulos reais nem com o limite de dados a disparar fora do teste JVM; na TV do emulador os ficheiros não são legíveis pelo adb (o resumo vê-se no ecrã).

## Integração `legendas-v2` (Android + Mac) e correções da revisão independente
Os dois ramos (`legendas-android`, `legendas-mac`) foram integrados num só (`legendas-v2`, linear sobre a main). Nos ficheiros partilhados ganhou sempre a versão do Android (`AudioAligner.java` com `snapTight*`, `NearTest.java` com o desconto de `onsetLeadMs`, `precisao-configs.txt` com `semtight`, este documento); `lento.py` junta as duas alterações (`OUTAGES` do Mac + `Location` pelo `Host` do Android); `ParityCheck.java` e `expected-aligner-v2.txt` vêm do Mac.
Estado de paridade Swift = Java depois da integração:
- `snapTight` portado para `AudioAligner.swift` (`snapTightAlpha/SpanMs/Wins`).
- Confirmação por hash com 1 janela DESLIGADA também no Mac (`AudioSyncAuto.confirmFirst = false`, igual ao Android `CONFIRM_FIRST=false`): a legenda do hash entra direto na análise.
- **Evidência do refino por início de fala** (Java e Swift iguais): o refino só se aplica com pelo menos `onsetMinWins` (1) janela com >= 3 inícios, e a correção aplicada (d* - onsetLeadMs) é limitada a +-`onsetClampMs` (400 ms). As portas mais estritas pedidas na revisão (pico mínimo/fração, pico >= 2 x o segundo máximo, concordância das janelas a 120/250 ms, >= 2 janelas) existem como parâmetros (`onsetMinPeak`, `onsetPeakFrac`, `onsetPeakRatio`, `onsetWinSpreadMs`, `onsetMinWins`) mas ficam DESLIGADAS por omissão: na bancada de precisão (6 filmes) custaram precisão (ok150 de 44/57 para 22-35/55) sem proteger nenhuma legenda certa (0 estragadas em todas as configs). Os `snapTight` (`snapTightWins`) ficam desligados pela mesma razão. Vetores sintéticos `ONSET ...` em `tools/audio-integra/expected-aligner-v2.txt` (gerados por `ParityCheck gerar`, comparados pelo Swift em `mac-audio-paridade`); testes JVM em `OnsetGateTest`.
- Cancelamento: as bandeiras repõem-se na thread da interface (`core.prepare(token)` / `resetCancel`), nunca dentro do motor; o token é verificado à entrada e no `Stop` (Android) / à entrada (Mac). Um engasgo interrompe só a captura (`AudioCap.cancelCapture`); um VAD interrompido devolve falha e a janela não entra na cache. As tentativas (`runMore`) usam o mesmo `NearPipe` (porta + prazo) com `planFresh`.
- Adiamentos por engasgo/rede lenta: no máximo 3 (recuo crescente) + uma tentativa tardia aos 25 min; depois para (o botão continua). Duração desconhecida e memória baixa esperam no ciclo (até 60 s) e adiam; nunca desligam o motor para o filme.
- Teste de legendas: `SubTestActivity` não exportada no APK público (`android:exported="${subTestExported}"`, `true` só com `GABIFLIX_BENCH=1` nos workflows de teste) e os extras `gf*` só valem em builds de teste (`BuildConfig.GF_BENCH` ou `FLAG_DEBUGGABLE`); anfitrião do servidor falso comparado com `Uri.getHost()`; a base das legendas é um parâmetro (sem estado global).
