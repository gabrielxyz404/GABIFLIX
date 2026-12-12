# Idiomas: auditoria (fase 1)

Objetivo: o utilizador escolhe Português (PT-PT), English, Español, Français ou Deutsch em Definições > Idioma; a interface muda e, na fase 2, as legendas passam a vir nessa língua.
Este ficheiro diz (A) onde está o texto da interface, (B) onde a lógica assume português, (C) o que a fase 1 fez, (D) o que a fase 2 tem de mudar.
Linhas são aproximadas (dependem do ramo); os nomes de funções são os que contam.

## C. Como está feito (fase 1)

- Catálogo único `i18n/*.txt`: a CHAVE é o texto em português (PT-PT); `> texto` seguido de `en:`, `es:`, `fr:`, `de:`. `{0}` `{1}` são argumentos; sem tradução aparece o português.
  Grupos: `comum` (todas as plataformas), `tv`, `android`, `web`, `web-addons`, `mac`. Mais de um texto igual na mesma plataforma é erro.
- `python3 tools/idiomas/gerar.py` gera (e `--check` confere, no CI): `android/app/src/main/res/values{,-en,-es,-fr,-de}/strings.xml`, `ui/js/i18n-{en,es,fr,de}.js`, `mac/Resources/{en,es,fr,de}.lproj/Localizable.strings`.
- Android (a UI é toda em Java, sem XML): `Idioma.t("texto pt")` / `Idioma.t(texto, args...)` / `Idioma.n(singular, plural, n)`; núcleo puro em `IdiomaCore.java`. Escolha em `SharedPreferences frameplay_idioma`.
- Web: `FP.t(pt, ...)`, `FP.tn(um, vários, n)`, `FP.i18n` em `ui/js/i18n.js`; escolha em `FP.settings` (`fp.settings.lang`), avisa a app nativa (`GabiFlixNative.setLanguage` no Android, `webkit.messageHandlers.gfLang` no Mac) e recarrega.
- Mac: `mac/Sources/Idioma.swift` (`Idioma.T`, `IdiomaCore`), menus e diálogos de `main.swift`.
- Língua por omissão: a do sistema se for uma das 5, senão português.
- Onde se escolhe: web/telemóvel/Mac (site) Definições > Interface > Idioma (5 linhas); TV: novo botão "Definições" na barra de cima > Idioma (a TV não tinha página de definições; "Ajustar a TV ao filme" passou do Perfil para aí).
- Não existe sincronização de definições entre aparelhos (o `fp.settings` da web é só `localStorage`; a TV não tinha definições): a língua fica por aparelho. Se um dia houver sincronização, `lang` é a chave a juntar.
- Função única "língua de legendas preferida" (ainda NÃO ligada ao motor de legendas): `IdiomaLegendas.preferidas(ui)`, `codigos(etiqueta)`, `rank(ui, langDoAddon)`; igual em `FP.i18n.subtitles.{preferred,codes,rank}` e `IdiomaCore.legendasPreferidas/rank` (Swift). pt→[pt-PT,pt-BR]; es→[es-ES,es-419]; en→[en]; fr→[fr-FR,fr-CA]; de→[de].
  Códigos por etiqueta (ISO 639-2 primeiro): pt-PT por,pt,pt-pt,ptpt; pt-BR pob,pt-br,ptbr,ptb; es-ES spa,es,es-es,spn; es-419 spl,es-419,es-la,es-mx,es-ar,eslatam; en eng,en,en-us,en-gb,en-au; fr-FR fre,fra,fr,fr-fr; fr-CA fr-ca,frc,frca; de ger,deu,de,de-de,de-at,de-ch.
  Os 3 testam os mesmos casos em `tools/idiomas/legendas-fixtures.json` (`IdiomaTest.java`, `tools/idiomas/i18n.test.js`, `mac/tests/idioma`).

## A. Onde existe texto de interface

### Web (`ui/`), traduzido na fase 1
`shell.js` (barra, menu, títulos, ícones), `menu-v.js`, `v-home.js` (destaque, "Continuar a ver", "EM ALTA NO", «faltam X min» e «Próximo episódio» traduzidos ao mostrar porque `continuar.js` é partilhado com a JVM), `v-search.js`, `v-login.js`, `v-misc.js`, `v-service.js` (separadores, géneros, ordenação com `FP.i18n.locale()`), `v-library.js` (contagens com `FP.tn`), `v-detail.js` (ficha, temporadas, elenco, selos "Legendas PT"/"Áudio PT" comparados via `FP.t`), `v-fontes.js`, `fontes.js`/`sources.js`/`api.js`/`continuar.js` (rótulos), `v-addons.js` + `addons.js` (painel de addons), `v-settings.js` (novo cartão Idioma).
Ficheiros não alterados: `player.js`, `scale.js` (outro ramo mexe-lhes); `data/*.json` e `search-index` (conteúdo).

### Android/TV (`android/.../gabiflix`), traduzido na fase 1
`tv/TvHomeActivity` (barra, Definições, Idioma, "Parou em", EM ALTA), `TvTopBar`, `TvCatalogActivity` (separadores, secções), `TvDetailActivity`, `TvFicha`, `TvSearchActivity`, `TvLoginActivity`, `TvTrailerActivity`, `TvLibraryActivity` + `LibraryModel` (ordenação, contagens), `SourcePicker`, `SourceItem` (rótulos), `TvGenres` (nomes: `nome(int)`; a tabela interna fica em PT), `Similar.genrePt`, `TvBase`, `Updater`, `ServiceIcon` (ícone de definições), `AppUpdate`, `ReleaseVersion.offerText`, `NextUpCard`, `PlayerFlow` (contagem do episódio seguinte, aviso de versão), `MainActivity` (ecrã de erro; ponte `setLanguage`), `App` (`Idioma.init`).
Regra usada: textos fixos em `static final` ficam em PT (identidade) e traduzem-se ao desenhar (`Idioma.t(CONSTANTE)`), porque a língua só muda com reinício da TV.

### Mac (`mac/Sources`), traduzido na fase 1
`main.swift`: menus, atalhos, diálogos de atualização, erros do ecrã de arranque (172 textos em `i18n/mac.txt` + `comum`).

### NÃO traduzido na fase 1 (ficheiros vedados ou acoplados)
- `PlayerActivity.java` (~126 textos: controlos do player, avisos, painéis de legendas/áudio/sincronização) e `mac/Sources/PlayerWindow.swift` (~154). Mexem-lhes outros ramos. O `Idioma.t` funciona sem Context, por isso a fase 2 só precisa de envolver os literais (sem `attachBaseContext`).
- Textos de estado de `AudioSync*`, `Decision`, `AutoSync`: `SourceVersion.audioRefusedText/audioAcceptedText` fazem `startsWith` sobre eles; traduzir só depois de trocar o `startsWith` por códigos.
- `SubTest*` (modo de teste escondido), `CrashReporter`, registos: não são interface.
- Conteúdo (sinopses, títulos e géneros vindos do Cinemeta/`data/*.json`): continua em português; para outra língua é preciso pedir `?language=` ao metadata (fora do âmbito).
- Mac: nomes de menus do sistema que o macOS traduz sozinho (Serviços, etc.).

## B. Onde a lógica assume português

Android/TV (`android/.../gabiflix`)
- `SubtitleSync.java`: `isPtLang(lang)` (~314: por, pob, pt, pt-br, ptb, ptbr, pt-pt, "portug*"); recolha "máximo `SubtitlePre.MAX_PT` (5) legendas PT"; `variantTier(Cand)` (~740: PT-PT antes de PT-BR, `ptVariant`); desempate por variante no ranking (~606).
- `SubtitlePre.java`: `MAX_PT = 5` (:18); ordem por variante (`por/pt/pt-pt` → 0, resto → 1).
- `SubtitleAddons.java`: worker TugaSubs só pt-PT, "PT-PT antes de PT-BR"; configuração OpenSubtitles PRO `{"langs":["portuguese","portuguese-br"],...}` (~54); `AI_NAME` (:65, nomes de addons de tradução por IA); deduplicação só PT; limite `MAX_PT` também nas legendas de IA (~238).
- `SubtitleText.looksPortuguese(text)` (~636): detetor de português por palavras frequentes; usado por `PlayerActivity` (`looksPortuguese` ~2864, rejeita legenda "de outro idioma" ~2841) e `SubTestMeasure` (~475).
- `AiSubs.java`: `relaxedPt` (:37), `isPt` (:53), `toPortuguese` (:56), regex de marcadores; a "tradução no aparelho" é sempre para português (etiqueta "PT (tradução no aparelho)").
- `PlayerActivity.java`: junta e corta a lista a `MAX_PT` (~2604); legenda de IA "ia-1.srt" (~2744); toda a UI do seletor de legendas (rótulos "PT", "PT-PT", "PT-BR", "Legenda PT").
- `EmbeddedSubs.java`: `isPt()` (~218: por/pob/pt*, "portug", "brazil", "brasil") e a escolha da faixa embutida (~379, 523, 538).
- `SubtitleAlign.java` (~793): exclui os tokens por/pob/eng ao comparar nomes.
- `audiosync/PtVariant.java` (PT/BR/UNKNOWN), `audiosync/CandidateScan.java` (níveis PT-PT, PT-BR, desconhecido), `NearFlow.variant`, `V5Flow.java` (mensagem "Sem legenda PT no grupo…", palavras comuns por/pob), `AudioSyncCore.java`.
- `EpisodeFlow.java` (~331-349): lista de línguas por nome ("portuguese", "português", "brazil", "english"...) para casar "a mesma fonte" no episódio seguinte.
- `tv/SourceItem.java`: flags `pt`/`subsPt` com regex `SUBS_PT`, rótulos "legendas PT"/"PT"; `tv/SourceLangs.java`: regras e bandeiras PT/BR (um áudio PT "genérico" conta como Brasil).
- `SubTestMeasure`/`SubTestReplay`: nomes de variantes PT/BR nas medições; `SubTestActivity`: data em pt-PT.
- `tv/LibraryModel`, `tv/TvGenres`: o `Collator` passa a usar `Idioma.locale()` (feito).

Web (`ui/js`)
- `fontes.js:~18` regex PT; `sources.js:~34-41` regex de línguas do áudio/legendas; `v-detail.js` selos "Legendas PT"/"Áudio PT" (textos já traduzidos, mas a DETEÇÃO continua só PT).
- `v-library.js`/`v-detail.js`: `Intl.Collator` e `toLocaleDateString` passam a `FP.i18n.locale()` (feito).

Mac (`mac/Sources`)
- `SubtitleAddons.swift`, `SubSync.swift` (`isPtLang`), `SubText.swift` (`looksPortuguese`), `SubtitlePre.swift` (`MAX_PT`), `EmbeddedSubs.swift`, `AiSubs.swift` (`ptRe` ~33), `AudioSync/*` (variante PT/BR), `AudioDecision.swift`, `EpisodeFlow.swift` (:230 lista de línguas), `PlayerWindow.swift` (`ptRegex` ~1578; rótulos PT/BR; textos de recusa).

## Riscos de acoplamento
1. `SourceVersion.audioRefusedText/audioAcceptedText` (`startsWith` sobre textos PT de `Decision`/`AudioSync`): não traduzir esses textos antes de mudar o contrato.
2. Textos usados como identidade (`continuar.js` badge/line2, ordenação "Ordenar", selos em `v-detail.js`): comparar sempre com `FP.t(...)` dos dois lados ou traduzir só ao mostrar.
3. Constantes `static final` com texto (TvGenres, LibraryModel, Services): ficam em PT e traduzem-se ao desenhar.
4. Mudar de língua reinicia a TV (a tarefa é recriada); no site recarrega a página.
5. `PlayerActivity` é outra activity: usa `Idioma.t` diretamente (lê a língua gravada), sem depender da TV.

## D. Alterações da fase 2 (legendas por língua)
1. Ligar `IdiomaLegendas.preferidas(Idioma.codigo())` (Android), `FP.i18n.subtitles` (web) e `Idioma.legendasPreferidas()` (Mac) ao motor; substituir os pontos "PT" de B por "língua preferida" (mesmo teste de paridade Java/JS/Swift via `legendas-fixtures.json`).
2. `isPtLang`/`SubtitleSync.Cand.ptVariant`/`variantTier` → `IdiomaLegendas.rank(ui, lang)` (0 = variante principal, 1 = secundária, -1 = fora). `MAX_PT` → `MAX_LEGENDAS` por língua (5).
3. `SubtitleAddons`: pedir ao addon a língua certa (OpenSubtitles PRO `langs`: portuguese/portuguese-br → spanish, english, french, german...), `AI_NAME` e a regra "PT-PT antes de PT-BR" passam a "variante principal antes da secundária"; TugaSubs só entra com a UI em português.
4. `SubtitleText.looksPortuguese` → `looksLanguage(text, ui)` (palavras frequentes por língua, com a mesma lista de testes por língua) e a rejeição de "legenda de outro idioma" em `PlayerActivity`.
5. `AiSubs`/"tradução no aparelho": alvo = língua da interface (hoje `toPortuguese`, `relaxedPt`, marcadores de placeholder); etiqueta "PT (tradução no aparelho)" → "{língua} (tradução no aparelho)"; se a legenda já está na língua, não traduzir.
6. `EmbeddedSubs.isPt` → `isLang(ui)`; escolha da faixa embutida pela língua preferida (e áudio original se a legenda for da mesma língua).
7. `audiosync/PtVariant`, `CandidateScan`, `V5Flow` (mensagem de recusa), `AudioSyncCore`: generalizar variante PT/BR para "principal/secundária".
8. `EpisodeFlow` e `tv/SourceItem`/`SourceLangs`/`ui/js/fontes.js`/`sources.js`: os selos e filtros de "legendas PT / áudio PT" passam a seguir a língua (e a regex do `fontes.js:~18`).
9. Traduzir `PlayerActivity` e `PlayerWindow.swift` (rótulos "PT", "Legenda PT"...), depois de trocar o `startsWith` de `SourceVersion` por códigos de estado.
10. Mac: `PlayerWindow`/`SubSync`/`SubText`/`SubtitlePre`/`EmbeddedSubs`/`AiSubs`/`AudioDecision` em paralelo, com os mesmos casos de teste.
11. Testes: casos por língua em `tools/legendas-*` e `SubTest*` (hoje todos assumem PT); acrescentar à matriz do CI um caso "ui=de, addon devolve por/pob/ger/eng → escolhe ger".
