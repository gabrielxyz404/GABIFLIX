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

Entre 1 e 7/12 a interface própria (`ui/`) foi escrita para ficar igual, píxel a píxel, à app de então, que era o Stremio Web compilado com camadas próprias (`gabiflix/*.js`, `*.css`). Cerca de 1470 linhas dos commits dessa fase («paridade», «idênticos») ainda existem. Não há texto igual ao do Stremio, mas o histórico não separa o que imitava o Stremio do que imitava as camadas próprias.

| Ficheiro | Linhas dessa fase / total |
|---|---|
| `ui/js/store.js` | 213 / 549 |
| `ui/css/detail.css` | 199 / 578 |
| `ui/js/v-detail.js` | 161 / 957 |
| `ui/js/v-search.js` | 127 / 460 |
| `ui/js/sources.js` | 90 / 207 |
| `ui/js/v-addons.js` | 81 / 482 |
| `ui/js/shell.js` | 74 / 255 (inclui a barra de cima e o menu) |
| `ui/js/fp.js` | 72 / 169 |
| `ui/js/addons.js` | 64 / 139 |
| `ui/js/player.js` | 59 / 120 |
| `ui/css/base.css`, `search.css`, `router.js`, `api.js`, `data.js` | 48, 47, 34, 34, 30 |
| restantes | menos de 25 cada |

Ficha, pesquisa, Início e páginas de serviço da app antiga eram camadas próprias (`gabiflix/detail.js`, `search.js`, `home.js`); a entrada, a janela de diálogo, os avisos, a barra, o menu, os addons e o «Mais tarde» eram ecrãs do Stremio.

Também em dúvida: a lista de episódios vistos (`EpisodeFlow.java:369` em diante, `store.js:351` em diante). O formato é o do Stremio (ver 3); o histórico não diz se o código foi escrito só a partir do formato ou a olhar para o do `stremio-core` (noutra linguagem, não comparável por texto).

## 3. Compatível com o protocolo ou formato (não é código deles)

- Protocolo de addons: `manifest.json`, `/catalog/`, `/meta/`, `/stream/`, `/subtitles/`, ligações `stremio://` (convertidas em `https://`).
- Cinemeta: na privada é uma fonte de fichas; a pública não o traz.
- Conta: os nomes dos pedidos (`datastoreGet`, `datastorePut`, `addonCollectionGet`, `addonCollectionSet`) e a forma do item da biblioteca (`_id`, `_mtime`, `state.lastWatched`, `timeOffset`, `flaggedWatched`, `video_id`, `watched`) imitam a API do Stremio num servidor próprio (`cloudflare/contas/`).
- Lista de vistos: texto `"<id>:<n>:<bits comprimidos em base64>"`.
- Hash de ficheiro do OpenSubtitles (algoritmo público deles).

## 4. Próprio

Sem coincidências além das genéricas e sem commit de origem no Stremio: leitor, legendas, sincronização por áudio e tradutor (Android, Mac, Windows), app da TV, app de Windows, servidor de contas, ferramentas, os ecrãs desenhados depois de 7/12 (Addons «Painel», «Mais tarde», entrada nova, Início, páginas de serviço, Surpresa, Trailers) e a camada `publica/`. O motor do Stremio (`stremio_core_web_bg.wasm`) e o pacote compilado saíram a 7/12 (`bc9840b77`).

## Trabalho que falta, por ordem

1. Secção 1: feito na pública (ver acima).
2. Secção 2 (decisão do dono, 24/12: não é aceite como está): reescrever tudo a partir de uma especificação do comportamento (`publica/especificacao/`), por quem não viu o código antigo. Primeiro os ecrãs que eram do Stremio (barra, menu, addons, lista) e o armazenamento.
3. O texto «deriva do Stremio Web» do «Sobre» e o `README.md` ficam até isso acabar.
