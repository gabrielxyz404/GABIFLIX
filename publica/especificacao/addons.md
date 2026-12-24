# Página de addons (rota `addons`)

A pessoa vê, junta, ordena, testa, configura e remove os seus addons. Nunca se mostram endereços no ecrã (podem levar chaves).

## Entradas e saídas

- Lê `FP.store.addons` / `addonsNow()`; ouve `FP.on('addons')`. Escreve com `addonInstall`, `addonUninstall` e, para ordenar e configurar, grava a lista inteira (`FP.api.addonCollectionSet`, em fila, uma de cada vez, actualizando logo o ecrã, `fp.addons` e `FP.emit('addons')`; se falhar, relê e avisa).
- `#/addons?addon=<endereço>`: abre «Adicionar» já preenchido e tira o parâmetro do endereço. `stremio://` passa a `https://`.
- Avisos por `FP.toast(tipo, título, mensagem)`, um de cada vez. Ligações externas por `openExternal`.

## Funções de um addon

Do manifesto: `stream` = Fontes; `subtitles` = Legendas; `catalog` (ou lista `catalogs`) = Catálogos; `meta` = Fichas. Tipos mostrados: filmes, séries, anime. Nome: `name` (ou `id`). Descrição: uma frase em português gerada a partir das funções e tipos; a descrição do autor não se mostra. Logótipo `http(s)` do manifesto, pedido sem referrer; sem imagem, com erro ou muito alongada, as iniciais.

## Lista

- Três contadores (Fontes, Legendas, Catálogos e fichas) que servem de filtro (`data-fp="stat-fonte|stat-leg|stat-cat"`, número em `stat-n-*`); tocar outra vez limpa.
- Cartão por addon (`addon-card`, `addon-nome`, `addon-estado`, atributo `data-estado`), pela ordem da pessoa. Subir e descer (`addon-sobe`, `addon-desce`) trocam com o vizinho visível; desactivados nas pontas; o foco fica no botão usado. Configurar (`addon-config`) só se `behaviorHints.configurable` e não `configurationRequired`. Protegido (`addon-protegido`): sem remover, com explicação.
- Estados: a carregar; falha a carregar com «Tentar de novo» (`addons-tentar`); sem addons («Ainda não tens addons…»); sem nenhum com a função filtrada.

## Testar (`addons-testar`, resumo em `addons-saude`)

Pede o `manifest.json` de cada um, sem cookies nem cache, sem ler o corpo, limite de 6 s. «A responder · N s», «Lento · N s» a partir de 2 s, «Sem resposta», «Por testar». O resumo diz quantos de cada e há quanto tempo. Os resultados valem até fechar a app (`sessionStorage`).

## Remover

Pede confirmação (foco em «Cancelar»; `addon-remover-cancelar`, `addon-remover-confirmar`) e diz onde o efeito se sente (sem conta: neste aparelho). Os últimos 10 removidos ficam só no aparelho, ligados à conta que os removeu (`addons-removidos`, `removido`, `removido-voltar`, `removidos-limpar`); os que voltaram a estar instalados não aparecem.

## Adicionar (`addons-add`, `addons-url`, `addons-previa`, `addons-confirmar`, `addons-erro`)

- Campo de endereço; ao colar (ou pouco depois de escrever) um endereço que acaba em `manifest.json`, lê-o; Enter ou o botão também. Só `http(s)`.
- Lê com limite de 8 s. Válido: `id`, `name`, `version` texto, `resources` e `types` listas. Erros distintos: «Endereço inválido.», «Este endereço não é de um addon.», «O addon não respondeu.».
- Antes de juntar mostra nome, funções e tipos. Já instalado: diz e não deixa. `configurationRequired`: diz e oferece abrir a página (`…/configure`). Se o manifesto pede o recurso `player` ou `library` (vê o que se reproduz), avisa para só juntar se confiar.
- Uma resposta atrasada de um endereço anterior ignora-se. O espaço da pré-visualização não muda de altura.
- Nota fixa: o endereço pode levar chaves, não partilhar.
- No ecrã largo o formulário está sempre à vista; no estreito abre numa folha.

## Configurar (`addon-cfg-url`, `addon-cfg-abrir`, `addon-cfg-guardar`, `addon-cfg-cancelar`, `addon-cfg-erro`)

Três passos explicados; a configuração faz-se na página do addon; o endereço novo substitui o antigo na mesma posição, mantendo as `flags`. Recusa o de outro addon já instalado.

## Folhas e diálogos

Fecham com o botão, Escape e toque fora; prendem o foco e devolvem-no. Sem animações com «movimento reduzido». Sem saltos de disposição.

## Provas

`tools/ui-propria-test/addons_painel.py` (inclui: nenhum endereço nem chave no ecrã, CLS 0); `provar_web.py` (juntar sem conta).
