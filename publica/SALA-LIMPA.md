# Sala limpa: registo de exposições

Reescrita de `store.js`, `shell.js`, `menu-v.js`, `v-addons.js` e `v-library.js` a partir de `publica/especificacao/`. Aqui fica tudo o que quem escreveu viu do código antigo desses módulos.

## 24/12/2026, antes de escrever qualquer módulo: `tools/publica/montar.py`

Ao ler o ficheiro inteiro (para o alterar, como pedido) ficaram à vista as entradas de `REMENDOS`, que citam bocados do código antigo:

- `js/shell.js`: um padrão, o troço da expressão que escolhe o título «Definições».
- `js/v-addons.js`: três padrões: o início e o fim do bloco de um diálogo (`modal`), o seletor dos avisos (`.fp-toast`) e a linha da descrição de um addon de legendas concreto, com o texto dessa frase.
- `js/menu-v.js`: quatro padrões: o início da linha da entrada `menu-update`, o rótulo «Terminar sessão / Iniciar sessão», a condição antes de `FP.api.logout()` e a chamada do ícone dos trailers (`FP.svg(FP.trailers.icon`).

Os padrões foram retirados num commit próprio, sem serem copiados. Nesses três pontos o código novo segue só a especificação.

## Outras referências indiretas, em ficheiros que não são dos cinco módulos

Vistas na mesma leitura inicial; não são o código dos módulos, mas falam deles:

- `ui/js/app.js` usa nomes de classes dos ecrãs antigos (menu do clique direito no Mac, `.fp-mt-layer`, `.fp-mt-scrim`, `.fp-mt-pop`, `.fp-mt-mi`, `.fp-mt-mi-l`; `.fp-logo.is-search` e `.fp-search-input` no aquecimento da pesquisa).
- `publica/ui/js/publica.js` (próprio da pública) tem frases da página de addons antiga na tabela `APARELHO`.

Não foi aberto mais nada dos módulos antigos, do CSS desses ecrãs, do histórico do git nem de outras cópias do projeto.

## Outras exposições (24/12/2026)

- Antes de escrever a barra e o menu: uma pesquisa (grep) por `fp-ini-top` e `fp-menu` em `ui/css/inicio.css` e `ui/css/mac.css`, para saber onde o topo do Início se posiciona, mostrou algumas linhas soltas de regras antigas desses nomes (entre elas uma com o seletor `.fp-menu.fp-mv-a`). Os ficheiros não foram abertos e nada dali foi copiado.
- Ao ler os testes privados para perceber os pontos de contacto: parte de `tools/ui-propria-test/addons_painel.py` (e contagens de linhas em `menu_test`, `tablet` e `maistarde_nova`) mostrou nomes de classes e textos antigos do ecrã de addons. Os textos e as classes dos ecrãs novos foram escritos sem os usar.

# Sala limpa 2 (segundo lote)

Reescrita de `fp.js`, `api.js`, `addons.js`, `player.js`, `router.js`, `app.js`, `v-home.js`, `data.js`, `v-detail.js`, `store.js`, `sources.js`, `v-fontes.js`, `v-search.js`, `v-misc.js`, `base.css`, `detail.css`, `fontes.css` e `search.css`, numa pasta sem histórico nem o código antigo desses módulos.

### 24/12/2026: o agente do primeiro lote não é sala limpa para parte do segundo

No primeiro lote (outra pasta, quando era permitido) este agente leu:
- inteiros ou quase: `ui/js/fp.js`, `continuar.js`, `router.js`, `api.js`, `app.js`, `addons.js`, `toast.js`, `player.js`, `v-home.js`, `emuso.js`, `perfis.js`, `i18n.js`, `scale.js` (versões antigas dessa pasta);
- em parte: `ui/js/v-detail.js`, `v-settings.js`, `surpresa.js`, `publica/ui/js/data.js`, `publica.js`, `ui/index.html`;
- linhas soltas por grep em `ui/css` (nomes de variáveis, letras, regras do topo do Início).

Divisão decidida pelo coordenador:
- outro agente, sem histórico, escreve `fp.js`, `api.js`, `addons.js`, `player.js`, `router.js`, `app.js`, `v-home.js`, `data.js`, `v-detail.js`, `base.css` e `detail.css`, numa cópia própria;
- este agente faz só as correções ao `store.js`, `sources.js`, `v-fontes.js`, `fontes.css`, `v-search.js`, `search.css` e `v-misc.js`, a partir da especificação (os ecrãs ficam para quando os módulos base existirem).

Nesta pasta, para escrever o `store.js` e o `sources.js`, este agente leu a especificação, as provas em `tools/`, as primeiras 200 linhas de `ui/js/fontes.js` (ficheiro que fica, não é para reescrever), `ui/js/scale.js` e o `publica/ui/index.html`. Não leu nenhum `sources.js` antigo, nem no primeiro lote.

### 24/12/2026: ecrãs de fontes, pesquisa e página não encontrada

Para os escrever leu-se a especificação, o código base novo desta pasta (`fp.js`, `router.js`, `app.js`, `base.css`, permitido pelo coordenador), `ui/js/emuso.js` e o resto de `ui/js/fontes.js` (ficheiros que ficam). Nenhum código antigo dos módulos reescritos.
### Entrega dos módulos base e da ficha (fp, api, addons, player, router, app, v-home, data, v-detail, base.css, detail.css)

Código antigo destes módulos visto: nenhum. O ambiente carregou sozinho no contexto o `CLAUDE.md` de outra cópia do projecto (só fala do mapa do código; não tem código e não foi seguido: não se descarregou nem consultou mapa nenhum). Lidos: esta pasta (especificação, `contrato.json`, módulos que ficam, ferramentas de prova).

Escolhas e dúvidas:
- Vermelho da marca: `--fp-red` passou de `#E50914` (utilitarios.md) para `#F2434D`, o do «Play» do Início, por pedido do dono do trabalho; o `base.css` também o impõe onde o CSS partilhado tinha o outro fixo. Sobre ele, o texto pequeno é escuro (contraste).
- `srcClaim4k` usa `FP.sources.parse(fonte).rank === 4` (a assinatura de `res.claims4k` não está especificada).
- Ficha: «Especiais» aparecem nas fichas de temporada mesmo havendo temporadas normais (o alvo e a contagem continuam a ignorá-las). Marcar uma temporada deixa a vista nela.
- Ficha: um filme com `/<vídeo>` no endereço (o recurso do «Continuar») também abre a janela de fontes.
- «Marcar como visto» do menu de botão direito usa `setWatched(meta, null, true)` (não tira de «Mais tarde»).
- `FP.api`: uma resposta sem `result` nem `error` é erro (não passa por biblioteca vazia).
- Datas dos episódios em português escritas «2 fev. 2025».
- Por saber: o que `FP.fontesView` espera de `root` (a ficha dá-lhe um `#fp-sheet` vazio no `body` e junta `vista.root` se vier solto); trata o Escape só se ninguém o tratou.
