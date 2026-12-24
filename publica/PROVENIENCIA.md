# Proveniência: o que ainda vem do Stremio

Inventário feito a 24/12 sobre o ramo `publica`. São factos e a forma de os repetir; não é uma conclusão jurídica e a licença do projecto não foi alterada.

## Como foi medido

- Histórico completo do projecto (1627 commits no `main`). Primeiro commit `9c92ce0a5`, 23/10, «primeira versão baseada no Stremio Web»: trazia o Stremio Web já compilado.
- Stremio: `Stremio/stremio-web` (commit `6396c4ca9`, 23/12), `Stremio/stremio-icons` e `Stremio/stremio-translations`, mais o pacote compilado desse primeiro commit.
- Script: `tools/publica/proveniencia.py` (o cabeçalho diz como correr).

| Prova | Resultado |
|---|---|
| Ficheiros iguais byte a byte a algum ficheiro do Stremio (todo o histórico dos três repositórios e o primeiro commit), em 1021 ficheiros sem `data/` | 2: `LICENSE.md` (texto da GPL) e `fonts/TwemojiFlags.woff2` |
| Sequências de 25 símbolos iguais em JS, CSS, Java, Swift, C#, HTML e JSON (355 ficheiros) | 22 ficheiros com alguma. Só `manifest.json` (70%) e `index.html` da raiz (51%) passam de 6%; nos outros são declarações CSS correntes (flex, reticências) e uma tabela de números |
| Caminhos de ícones SVG com 30+ caracteres (77) | 0 iguais |
| Regras CSS com 4+ declarações (820) | 8 iguais, todas genéricas (imagem a encher a caixa, texto com reticências) |
| Nomes de classes CSS (810) | 5 iguais: `cancel`, `disabled`, `modal`, `selected`, `woff2` |
| Traduções (en, es, fr, de) | 73 a 105 textos por língua iguais a um texto do Stremio; nenhum com 30 ou mais letras (são palavras como «Entrar», «Fechar») |
| Imagens | logótipo, ícones, avatares e caixa vazia são desenhos próprios (vistos um a um); nenhuma é igual a um ficheiro do Stremio |

Limites: a comparação apanha cópia de texto e de ficheiros, não apanha código reescrito a olhar para o original. O núcleo do Stremio (Rust, `stremio-core`) e as aplicações de computador deles não foram comparados.

## 1. Ainda derivado (texto ou medidas do Stremio): a reescrever de raiz

| O quê | Tamanho | Vai na pública? | Prova |
|---|---|---|---|
| `manifest.json`: estrutura e campos | 1 ficheiro, 69 linhas | sim | comparação com o do primeiro commit: mesmos campos pela mesma ordem, textos e ícones trocados |
| `index.html` da raiz: linha das `meta` | 1 linha | sim | a mesma sequência de `meta` do `index.html` do primeiro commit |
| Janela de diálogo (`.fp-md-*`, `ui/css/addons.css`; usada em `v-addons.js`) | cerca de 26 linhas de CSS | sim | `f53bdf7e1` «paridade pixel»; mesma montagem e valores de `ModalDialog` (máx. 80%, fundo a 0,1) |
| Entrada: base (`.fp-intro-*`, `ui/css/base.css`) | cerca de 19 linhas | sim (o ecrã «contas fechadas» não a usa) | `2f2cc60b7` «login idênticos»; mesmas medidas da rota `Intro` (botão 4rem, raio 3,5rem) |
| Avisos (`.fp-toast*`, `ui/css/base.css`, `ui/js/toast.js`) | cerca de 15 linhas de CSS e 23 de JS | sim | `2f2cc60b7` «toast idênticos» |

`fonts/TwemojiFlags.woff2` é igual ao do Stremio, mas é uma letra de terceiros (bandeiras Twemoji, CC BY 4.0), não código deles. Fica creditada no «Sobre».

**Estado (24/12): tratado na pública.** A tabela acima descreve a árvore do repositório, de onde a privada continua a sair. Na edição pública montada:

- `manifest.json` e `index.html` da raiz são próprios (`publica/raiz/`);
- o diálogo `.fp-md-*` não tinha quem o chamasse: o código e o CSS saem;
- os avisos são outros (`publica/ui/js/toast.js`, faixa em baixo, `.fp-av`);
- a entrada é outra, só com código (`publica/ui/js/v-login.js`); `css/login.css` e as regras `.fp-intro-*` saem.

`tools/publica/provar_web.py` falha se as regras antigas, o `manifest` ou o `index` antigos voltarem à montagem.

## 2. Dúvida: escrito para ficar igual à app de então

Entre 1 e 7/12 a interface própria (`ui/`) foi escrita para ficar igual, píxel a píxel, à app de então (Stremio Web compilado com camadas próprias). O histórico não separa o que imitava o Stremio do que imitava as camadas próprias. Por decisão do dono (24/12) isso não se aceita como está.

**Estado (24/12): na web da pública, os módulos em dúvida foram escritos de raiz** a partir de `publica/especificacao/`, por quem não viu o código antigo (registo em `publica/SALA-LIMPA.md`): `store.js`, `shell.js`, `menu-v.js`, `v-addons.js`, `v-library.js`, `v-login.js`, `toast.js`, `fp.js`, `api.js`, `addons.js`, `player.js`, `router.js`, `app.js`, `v-home.js`, `data.js`, `v-detail.js`, `sources.js`, `v-fontes.js`, `v-search.js`, `v-misc.js`, `base.css`, `detail.css`, `fontes.css`, `search.css`, `addons.css`, `maistarde.css`. A privada não mudou.

### Medição sobre a montagem pública

`proveniencia.py` sobre um repositório feito só com o resultado de `montar.py --web` (94 ficheiros):

| Prova | Resultado |
|---|---|
| Ficheiros iguais byte a byte a um do Stremio | 2: a licença GPL e a letra Twemoji |
| Sequências de 25 símbolos iguais | 16 de 60 ficheiros; fora o `service-worker.js`, nenhum passa de 6% (declarações CSS correntes e uma expressão no `scale.js`) |
| Caminhos SVG iguais | 0 de 40 |
| Regras CSS com 4+ declarações iguais | 5, todas genéricas |
| Nomes de classes iguais | 1 (`woff2`) |
| Textos iguais nas traduções | palavras soltas; nenhum com 30 ou mais letras |

O `service-worker.js` dá 100% porque o corpo de comparação inclui o do primeiro commit do projecto, que já era este worker próprio («desligado», escrito para substituir o do Stremio). O código do `stremio-web` não tem `skipWaiting`.

### O que resta da fase de 1 a 7/12 na pública, ficheiro a ficheiro

Linhas que vêm de commits dessa fase e ainda vão na montagem (`git blame`). Contar linhas não diz que sejam cópia; a última coluna é a avaliação pelo que o histórico mostra.

| Ficheiro | Linhas da fase / total | O que é | Reescrever? |
|---|---|---|---|
| `js/continuar.js` | 182 / 209 | «Continuar a ver como na Netflix»: regras próprias do projecto | não |
| `js/fontes.js` | 200 / 300 | «Cartões por qualidade», desenho próprio, par do `SourceItem.java` | não |
| `js/v-settings.js` | 60 / 215 | página de Definições própria («ui-propria 2») e limpeza do Stremio | não; dúvida baixa nas filas de opções, que seguem as definições que a app já tinha |
| `js/scale.js` | 42 / 43 | zoom da interface: técnica própria (reescreve os `@media`); o nome `interfaceScale` é o do perfil antigo | não; dúvida baixa |
| `css/variants.css` | 23 / 25 | mosaicos das Definições, desenho próprio posterior | não |
| `css/settings.css` | 6 / 10 | base das Definições, do mesmo desenho | não |
| `css/service.css` | só letras e animações | as regras das páginas de serviço saem na montagem; ficam `@font-face` da Inter e `@keyframes` | não |
| `index.html` | 13 / 30 | etiquetas `meta`, `link` e `script` | não |
| `inicio.css`, `mac.css`, `aspeto.css`, `abertura.css`, `perfis.css` | 0 | | não |

Conclusão: **não é preciso uma terceira sala limpa para a web da pública.**

Fora da web, mantém-se uma dúvida: a lista de episódios vistos em `EpisodeFlow.java` (vai dentro da APK, usada pela app da TV). O formato é o do Stremio (ver 3); o histórico não diz se o código foi escrito só a partir do formato. Na web o equivalente (`store.js`) já é novo, e `tools/publica/provar_vistos.js` cruza os dois. Reescrever a parte Java quando se fizer a TV pública. O Java, o Swift e o C# não entram nesta medição da montagem web.

## 3. Compatível com o protocolo ou formato (não é código deles)

- Protocolo de addons: `manifest.json`, `/catalog/`, `/meta/`, `/stream/`, `/subtitles/`, ligações `stremio://` (convertidas em `https://`).
- Cinemeta: na privada é uma fonte de fichas; a pública não o traz.
- Conta: os nomes dos pedidos (`datastoreGet`, `datastorePut`, `addonCollectionGet`, `addonCollectionSet`) e a forma do item da biblioteca (`_id`, `_mtime`, `state.lastWatched`, `timeOffset`, `flaggedWatched`, `video_id`, `watched`) imitam a API do Stremio num servidor próprio (`cloudflare/contas/`).
- Lista de vistos: texto `"<id>:<n>:<bits comprimidos em base64>"`.
- Hash de ficheiro do OpenSubtitles (algoritmo público deles).

## 4. Próprio

Sem coincidências além das genéricas e sem commit de origem no Stremio: leitor, legendas, sincronização por áudio e tradutor (Android, Mac, Windows), app da TV, app de Windows, servidor de contas, ferramentas, os ecrãs desenhados depois de 7/12 (Addons «Painel», «Mais tarde», entrada nova, Início, páginas de serviço, Surpresa, Trailers) e a camada `publica/`. O motor do Stremio (`stremio_core_web_bg.wasm`) e o pacote compilado saíram a 7/12 (`bc9840b77`).

## Trabalho que falta, por ordem

1. Secções 1 e 2: feito na web da pública (ver acima).
2. `EpisodeFlow.java` (vistos), com a TV pública.
3. O texto «deriva do Stremio Web» do «Sobre» e o `README.md`: ficam até o dono decidir, depois de um parecer sobre a licença.
