# FramePlay, edição pública: levantamento e plano

Duas edições do mesmo código. A **privada** é a de hoje e não muda. A **pública** é um leitor neutro: vem sem fontes, cada pessoa põe os seus addons e contas.

Feito sobre o `main` em `5f7db2cd` (24/12/2026). Os `ficheiro:linha` são desse commit. `J/` = `android/app/src/main/java/io/github/gabrielxyz404/gabiflix/`.
«Por confirmar» = não verifiquei numa fonte oficial. Nada aqui é um parecer legal.

## Decisões do dono (por ordem de importância)

1. **Licença e código-fonte.** `LICENSE.md` é GPL-2.0 e o `README.md` diz que a interface parte do Stremio Web; `ui/LEIA-ME.md` diz que a interface é hoje própria. A app junta bibliotecas Apache-2.0 (Media3, AndroidX, Glide em parte), e a FSF diz que a Apache-2.0 não é compatível com a GPL versão 2 ([lista da FSF](https://www.gnu.org/licenses/license-list.html)). Decidir, de preferência com quem perceba de licenças: se o código ainda é derivado do Stremio; que licença leva a pública (GPL-2.0, «2 ou posterior», GPL-3.0, ou outra se nada for derivado); e onde fica o código-fonte oferecido a quem recebe a app. *Média.*
2. **De onde vêm as fichas e as imagens na pública.** Cinemeta, Metahub, tmdb.elfhosted e Wikipédia são serviços de terceiros sem contrato. A pública de hoje ainda usa o Cinemeta/Metahub na ficha e na pesquisa. Opções: manter; usar só os addons da pessoa (sem nenhum, não há ficha nem capas); ou TMDB com chave própria e a atribuição exigida. *Média.*
3. **Contas: que servidor.** Mesmo Worker/D1 da família, ou um separado para a pública (recomendado: dados de estranhos fora da base da família, e um limite esgotado num não derruba o outro). A base técnica ainda aponta para o Worker de hoje. *Média.*
4. **RGPD antes de abrir a desconhecidos:** política de privacidade, apagar conta, exportar dados, contacto do responsável. Sem isto não se deve abrir o registo. *Média.*
5. **Endereço e distribuição.** A pública não tem hoje sítio próprio nem forma de se atualizar (o atualizador lê as releases do repositório privado; na pública fica desligado). Onde se descarrega? Loja ou fora de loja? *Média.*
6. **Nome e ícone.** «FramePlay» e o ícone atual servem na pública? (Não verifiquei registos de marca: por confirmar.) Na base técnica a pública chama-se «FramePlay Público». *Pequena.*
7. **Confirmação de email e recuperação da palavra-passe:** exigem um serviço de envio de email (ver ponto 5). *Média.*
8. **Transferências na pública.** Desligadas por omissão (`FRAMEPLAY_TRANSFERENCIAS`). Ligar ou não. *Pequena.*
9. **Legendas incluídas.** O leitor pergunta sempre ao OpenSubtitles v3, mesmo sem a pessoa o pôr. Na pública: manter como função da app, ou só se a pessoa o instalar como addon. *Pequena (mas é do chat do leitor).*
10. **TV, Mac e Windows públicos.** A base técnica trata do telemóvel Android e da interface web. A TV tem interface própria nativa toda organizada por serviços: fazer uma pública é trabalho *grande*. Mac e Windows: *média* cada. iPhone: depois.

## 1. Marcas e imagens de terceiros

A lista que a prova automática usa está em `publica/marcas.json`.

| O quê | Onde | Na pública |
|---|---|---|
| Logótipos dos serviços e das marcas Disney+ (ficheiros dados pelo utilizador, simple-icons e dashboard-icons; origem em `privado/servicos/LEIA-ME.md`) | `privado/servicos/` (mapa.json, web/, tv/, marcas/, originais/); `ui/js/logos.js:1`; `ui/index.html:23`; `android/app/build.gradle` (junta `privado/` aos assets) | pasta fora do APK e da cópia web |
| Nomes e cores dos serviços | `ui/js/fp.js:139`; `ui/js/v-service.js:6`; `ui/js/v-home.js:97`; `ui/js/v-inicio.js:7`; `ui/js/logos.js:49`; `J/tv/Services.java:45` | lista vazia na web; TV por fazer |
| Páginas por serviço, «Os teus serviços», destaque «Em alta na …» | `ui/js/v-service.js:568`; `ui/js/v-inicio.js:226` | ficheiros substituídos |
| Marvel, Pixar, Star Wars, National Geographic (separadores, linha do tempo, tema vermelho) | `ui/js/v-service.js:15,104`; `ui/css/service.css:1008`; `data/marvel-anos.json`, `data/disney-*.json` | fora |
| Trailers: feed por serviço | `ui/js/trailers.js:9` (lê `data/<serviço>-filas.json`) | fora |
| Mosaico de capas no ecrã de entrada | `ui/js/v-login.js:8` | sem mosaico |
| «CineTime» (nome nosso, logótipo `ui/img/cinetime.svg`; agrega «o que não está nos streamings») | `ui/js/fp.js:148`; `J/tv/Services.java` | fora (depende dos catálogos) |
| Comentários com nomes («como na Netflix») | vários `.js`, `.css`, `.java` | retirados da cópia pública de JS/CSS/HTML; no Java não chegam ao APK |
| Real-Debrid, TorBox e afins: só leem o texto das fontes que o addon da pessoa devolve; não há chave nem addon pré-configurado | `ui/js/fontes.js:55,123`; `ui/js/sources.js:15`; `ui/js/emuso.js`; `ui/js/v-fontes.js:309`; `ui/js/offline.js:178`; `ui/js/v-detail.js:227`; `J/tv/SourceItem.java` | a lógica fica (são nomes, não logótipos); a mensagem «Verifica o Real-Debrid…» passa a neutra |
| Avatares (12) | `ui/js/perfis.js:11-30`; `J/tv/Avatars.java` | desenhos nossos (dizem os comentários): ficam |
| `images/*.png`, ícones | `images/`, `favicons/`, `android/app/src/main/res/` | nossos segundo `ui/LEIA-ME.md`; os SVG de origem estão em `tools/ilustracoes/` |

### Tipos de letra

| Letra | Ficheiros | Licença |
|---|---|---|
| Inter | `fonts/Inter-*.woff`, `res/font/inter_*.otf` | OFL 1.1 (`FONT-LICENSE-Inter.txt`) |
| Outfit | `fonts/Outfit.woff2`, `res/font/outfit.ttf` | OFL 1.1 (`FONT-LICENSE-Outfit.txt`) |
| Poppins | `fonts/Poppins-Bold*.woff` | OFL 1.1 (`FONT-LICENSE-Poppins.txt`) |
| Plus Jakarta Sans | `fonts/PlusJakartaSans.woff2` | **falta o ficheiro de licença** no repositório; o projeto publica-a como OFL (por confirmar no ficheiro que usamos) |
| Twemoji Flags | `fonts/TwemojiFlags.woff2` | **falta**; os desenhos Twemoji são CC-BY 4.0 e pedem atribuição (por confirmar para esta compilação da letra) |

### Capas e metadados

| Fonte | Para quê | O que pedem |
|---|---|---|
| JustWatch (`tools/build-catalogs.mjs:15`, `apis.justwatch.com/graphql`; capas de `images.justwatch.com`) | catálogos `data/*.json`, índice de pesquisa, destaques | Não há API aberta; a oficial é por contrato de parceiro ([Content Partner](https://apis.justwatch.com/docs/content_partner)) e o uso comercial da não oficial é proibido segundo os projetos que a usam ([exemplo](https://github.com/dewey/api)). **A pública não usa `data/` nem estas capas.** |
| Wikidata (`tools/build-catalogs.mjs:246`) | listas de marcas | dados CC0 (por confirmar) |
| Cinemeta (`ui/js/fp.js:16`) e Metahub (`ui/js/fp.js:168`, `v-detail.js:68`, `v-search.js:227`, `similar.js:101`) | ficha, fundos, capas, **logótipos dos títulos** | termos: por confirmar. As imagens são material dos estúdios |
| TMDB via `tmdb.elfhosted.com` (`ui/js/data.js:55`, `v-search.js:91`, `J/tv/Conta.java:60`) | nomes e sinopses noutras línguas, pesquisa | a API do TMDB pede atribuição e logótipo, e acordo para uso comercial ([FAQ](https://developer.themoviedb.org/docs/faq)); o que vale para um intermediário: por confirmar |
| Wikipédia (`ui/js/pessoas.js:7`, `J/tv/CastPhotos.java:34`) | fotos do elenco | cada imagem tem a sua licença; hoje não se mostra o crédito (por confirmar o que é preciso) |
| YouTube (`ui/js/trailer.js`, `trailers.js:8,168`) | trailers e miniaturas | as políticas pedem, entre outras, a ligação aos termos do YouTube e não tapar nem alterar o leitor ([Developer Policies](https://developers.google.com/youtube/terms/developer-policies), [RMF](https://developers.google.com/youtube/terms/required-minimum-functionality)). Há código que tapa o título e o logótipo do YouTube no trailer: rever antes de publicar |

## 2. Serviços externos

| Serviço | Para quê | Sem ele | Pública |
|---|---|---|---|
| GitHub Pages (`J/Site.java:27-31`, `mac/Sources/main.swift:9`) | serve a interface às apps | abre a cópia da APK (Android) | Android passa a usar **só** a cópia da APK |
| Worker de contas (`ui/js/fp.js:17`, `J/tv/Conta.java:30`, `J/OfflineService.java:449`, `J/SubTestMeasure.java:41`) | entrar, sincronizar, addons, perfis | sem conta não há addons nem lista | igual (decisão 3) |
| Worker de relatórios (`J/CrashReporter.java:45`, `mac/Sources/AnalysisReport.swift:9`, `windows/Fluxo.cs:403`, `tools/relatorios/worker-d1.js`) | erros e análises | nada falha | **desligado** no Android |
| Cinemeta / Metahub / TMDB / Wikipédia / YouTube | ver ponto 1 | ficha pobre, sem capas, sem fotos, sem trailers | decisão 2 |
| OpenSubtitles v3 (`J/SubtitleSync.java:366`, `J/tv/Conta.java:216`, `mac/Sources/SubtitleAddons.swift:29`); TugaSubs e OpenSubtitles PRO escritos no código mas desligados (`J/SubtitleAddons.java:36,53,55`) | legendas | só legendas do vídeo e dos addons | decisão 9 |
| Mozilla Remote Settings (`J/TradutorModelo.java:20`) | descarregar o modelo de tradução (36 MB) | sem tradução no aparelho | fica; citar a licença |
| GitHub API releases (`J/AppUpdate.java:115`, `mac/Sources/main.swift:802`, `windows/Updater.cs:42`) | atualizações | não atualiza | desligado no Android |
| `data/` diários (`.github/workflows/catalogos.yml:4`) | catálogos, sinopses PT, índice, destaques, «em que serviços está», nomes das temporadas | sem páginas de serviço nem índice local; a pesquisa fica com Cinemeta e addons | não vai |

## 3. O que assume que é a app do dono

| O quê | Onde | Tamanho para mudar |
|---|---|---|
| Domínio e repositório (`gabrielxyz404`, `FramePlay`/`GABIFLIX`) | `J/Site.java:27-31`, `J/AppUpdate.java:115`, `J/BridgeOrigins.java`, `tv/index.html:20-28`, `mac/Sources/main.swift:9,802`, `windows/Updater.cs:42` | média |
| Endereços dos Workers | ver ponto 2; `cloudflare/contas/worker.js:5` (só aceita a origem do GitHub Pages) | pequena |
| Id da app `io.github.gabrielxyz404.gabiflix` | `android/app/build.gradle:17` | pública: sufixo `.publica` (feito) |
| Assinatura | `android/keystore/`, `tools/assinatura/`, `.github/workflows/android.yml` | a pública precisa de **chave própria** (decisão; a de teste usa a chave de depuração) |
| Nome `GabiFlix` em agentes e pontes | `GabiFlixApp/` no User-Agent, `window.GabiFlixNative`, `J/SubtitleSync.java:256` | interno; só mexer com o chat do leitor |
| Lista de emails autorizados | segredo `ALLOWED_EMAILS` do Worker | códigos de convite (ramo `convites`, outro agente) |
| Atualização fora de loja (`REQUEST_INSTALL_PACKAGES`) | `AndroidManifest.xml`, `J/AppUpdate.java`, `J/tv/Updater.java` | pública: permissão retirada (feito) |
| Real-Debrid / TorBox | nada pré-configurado no código; vêm dos addons da conta. O aviso «em uso» assume a partilha em família (`ui/js/emuso.js`) | pequena |
| Releases e workflows que publicam | `.github/workflows/android.yml:15,152`, `mac.yml`, `windows.yml` (só do `main`) | a pública não é publicada por nenhum |

## 4. Dados pessoais

**No aparelho:** `localStorage` (`fp.auth2` = chave de sessão e email; `fp.addons` com os endereços dos addons, **que levam chaves**; `fp.lib.*` histórico e lista; perfis); preferências Android (progresso, faixas, transferências, migalhas de erros em `files/crash/`). `allowBackup="false"` no manifesto.

**No Worker/D1** (`cloudflare/contas/schema.sql`): email e hash PBKDF2 da palavra-passe (`:2`); hash das sessões; `addons` em **claro** (`:19`, inclui chaves Real-Debrid/TorBox); biblioteca e `plibrary` (o que cada perfil viu); nomes dos perfis; `playing` (título a tocar e aparelho); `login_attempts` (email e IP, apagados após 15 min nas falhas seguintes).

**Nos relatórios:** texto limpo de endereços, emails e chaves antes de sair (`J/ReportSanitizer.java`, `tools/relatorios/worker-d1.js:8`), guardado 30 dias; leva modelo do aparelho, migalhas e, nas análises, títulos ou códigos (por confirmar campo a campo). Envio automático, sem pedir.

**Falta para o RGPD:**
- consentimento antes dos relatórios (na pública ficam desligados até haver) — *média*;
- apagar a conta: não há método (há `logout`, `worker.js:103`, e apagar perfil); é preciso `accountDelete` no Worker e botão — *média*;
- exportar os dados: não há — *pequena/média*;
- política de privacidade e termos, com responsável e contacto — *decisão do dono*;
- chaves dos addons em claro no D1: cifrar no servidor com um segredo do Worker (protege cópias da base, não protege de quem controla o Worker) — *média*;
- sessões sem validade (`sessions.last_used` nunca é usado para expirar) — *pequena*;
- idade mínima e localização dos dados no D1 — por confirmar.

## 5. Contas abertas

- **Confirmação de email:** não há (`worker.js:90`). Precisa de envio de email (Cloudflare Email Service ou outro) e de um domínio.
- **Recuperar a palavra-passe:** não há. Depende do email. Sem isso, quem a perde perde a conta.
- **Abuso:** há limites por email (5) e IP (20) em 15 min só em **falhas** (`worker.js:7`); registos válidos não têm limite. Os códigos de convite (ramo `convites`) travam o registo livre. Sem convites faltaria Turnstile ou limite por IP. Cada conta pode guardar 2 MB de addons e 5000 alterações por pedido.
- **Limites do plano grátis**, da documentação oficial:
  - Workers: 100 000 pedidos por dia e 10 ms de CPU por pedido ([limites](https://developers.cloudflare.com/workers/platform/limits/)). O PBKDF2 com 100 000 iterações (`worker.js:6`) pode passar os 10 ms: **por medir** nas métricas do Worker.
  - D1: 5 milhões de linhas lidas e 100 000 escritas por dia, 5 GB no total ([preços](https://developers.cloudflare.com/d1/platform/pricing/)); 500 MB por base e 10 bases ([limites](https://developers.cloudflare.com/d1/platform/limits/)). Passados os limites diários, as consultas dão erro até à meia-noite UTC.
  - Os limites são da conta Cloudflare inteira (D1 e pedidos): a pública na mesma conta pode deixar a família sem serviço.
  - Workers Paid: desde 5 USD por mês ([preços](https://developers.cloudflare.com/workers/platform/pricing/)).
- **Escala do D1:** cada base é de um só fio e tem teto de 10 GB no plano pago. A escrita que domina é o progresso de reprodução e o `playingBeat` (1 por minuto por reprodução, mais índice): 100 000 escritas/dia dão, só em batidas, na ordem das centenas a poucos milhares de horas vistas por dia (estimativa minha, por medir). A biblioteca inteira é lida a cada arranque (`datastoreGet all`), o que gasta linhas lidas.

## 6. Licenças do código usado

| Componente | Onde | Licença | O que pede numa distribuição (factos a confirmar) |
|---|---|---|---|
| FramePlay (deriva do Stremio Web, diz o README) | todo | GPL-2.0 (`LICENSE.md`) | texto da licença e código-fonte correspondente |
| libVLC Android `libvlc-all:3.6.0` | `build.gradle:93` | LGPL-2.1+ no motor; alguns módulos do VLC são GPL ([VideoLAN](https://videolan.org/press/lgpl-libvlc.html)) | licença, aviso, possibilidade de substituir a biblioteca. Que módulos traz o pacote «all»: por confirmar |
| VLCKit 3.7.3 (Mac) | `mac/build.sh` | LGPL-2.1+ | idem |
| LibVLCSharp 3.10.2, VideoLAN.LibVLC.Windows 3.0.24 | `windows/FramePlay.csproj` | LGPL-2.1+ (o pacote nativo pode trazer plugins GPL: por confirmar) | idem |
| Media3 ExoPlayer 1.4.1, AndroidX RecyclerView e WebKit | `build.gradle:95-100` | Apache-2.0 | texto da licença e avisos (NOTICE); ver decisão 1 |
| Glide 4.16.0 | `build.gradle:101` | BSD, MIT e Apache-2.0 (várias partes) | reproduzir os textos |
| Bergamot / Marian (`libgfbergamot.so`) | `tools/traducao/nativo` | MPL-2.0 (Bergamot), MIT (Marian); sentencepiece Apache-2.0 (por confirmar o que é compilado) | código dos ficheiros MPL e textos |
| Modelo en-pt do Firefox Translations | descarregado no 1.º uso | MPL-2.0 ([repositório](https://github.com/mozilla/firefox-translations-models)) | aviso e ligação |
| Silero VAD (pesos) | `android/app/src/main/assets/silero_v5_16k.bin`, `silero_vad.onnx` | MIT (por confirmar na versão usada) | texto da licença |
| ONNX Runtime (Mac) | `mac/ort` | MIT | texto da licença |
| WebView2 1.0.4402.50 (Windows) | `FramePlay.csproj` | licença Microsoft | reproduzir o aviso |
| Letras | ponto 1 | OFL 1.1 / CC-BY 4.0 | textos e atribuição |

Os codecs de vídeo e áudio (H.265, AC-3, DTS…) podem ter patentes: dúvida a levar a quem perceba, não verificada.

## Plano

### Já feito ou em curso (sem decisões) — ramo `publica`
| Parte | Tamanho |
|---|---|
| Interruptor único de edição (web: `tools/publica/montar.py`; Android: `FRAMEPLAY_EDICAO=publica`) | média |
| Android: id `.publica`, nome próprio, sem transferências, sem atualizador, sem relatórios, interface só da APK | média |
| Início neutro, estado vazio, sem páginas de serviços; «Sobre e licenças» | média |
| Prova automática das marcas e prova de que a privada fica igual | pequena |
| Workflow que só compila a pública e guarda como artefacto | pequena |

### Pode fazer-se já, a seguir
| Parte | Tamanho |
|---|---|
| Juntar ao ecrã «Sobre» os textos completos das licenças | pequena |
| Ficheiros de licença de Plus Jakarta Sans e Twemoji | pequena |
| `accountDelete` e exportar no Worker e nas Definições (depois do ramo `convites` entrar) | média |
| Expirar sessões antigas | pequena |
| Medir o CPU do registo/entrada no Worker | pequena |

### Precisa de decisão
TV pública (grande), Mac e Windows públicos (média cada), fonte de metadados (média), servidor separado (média), email (média), RGPD (média), assinatura e distribuição (média), iPhone (grande, depois).

## Mensagem pronta para o chat do leitor

> Preparamos uma edição **pública** do FramePlay (ramo `publica`; o interruptor no Android é `BuildConfig.PUBLICA`, `false` na privada). Não mexemos no leitor, legendas nem motor. Quando puderes, com a privada igual ao de hoje:
> 1. OpenSubtitles v3 fixo (`SubtitleSync.SUBS_BASE`, `SubtitleAddons.OS_V3`/`active()`, e no Mac `SubtitleAddons.swift:29`): o dono decide se a pública o mantém; se não, com `PUBLICA` só os addons da conta.
> 2. TugaSubs e OpenSubtitles PRO (`SubtitleAddons.java:53,55`) nunca devem ligar-se na pública.
> 3. «Reportar um problema»: na pública o envio está desligado em `CrashReporter.send`; esconder o botão ou dizer que não se envia.
> 4. Textos com nomes de serviços (Real-Debrid, TorBox) em avisos do leitor: na pública, neutros.
> 5. User-Agent «GabiFlix» (`SubtitleSync.java:256,301`): na pública, «FramePlay».
> 6. Windows e Mac: os endereços de relatórios e de atualização (`windows/Fluxo.cs:403`, `windows/Updater.cs:42`, `AnalysisReport.swift:9`) precisam do mesmo interruptor.
