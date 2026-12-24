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
