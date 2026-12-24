# Especificação do comportamento (edição pública)

Serve para reescrever de raiz, na edição pública, os módulos da secção 2 de `../PROVENIENCIA.md`. Quem escreve parte **só** destes ficheiros.

## Regras para quem escreve

- Não abrir os ficheiros antigos (`ui/js/shell.js`, `menu-v.js`, `v-addons.js`, `v-library.js`, `store.js`, nem o CSS desses ecrãs), a montagem deles, nem o histórico do git. Aqui não há código nem medidas de propósito: o desenho é novo.
- O código novo vai em `publica/ui/` (o mesmo nome de ficheiro substitui o da privada na montagem). A privada não muda.
- Ao substituir um ficheiro, retirar de `tools/publica/montar.py` os remendos desse ficheiro e juntar o CSS antigo do ecrã à lista `FORA` (ou filtrar as regras).
- JavaScript simples (ES5 no estilo da casa), sem bibliotecas nem passo de compilação. Textos sempre por `FP.t('texto em português')`; o que faltar nos dicionários entra em `publica/ui/js/publica.js` (en, es, fr, de).
- Podem usar-se, por serem próprios e não mudarem: `fp.js` (`FP.el`, `FP.ls`, `FP.lru`, `FP.emit`, `FP.on`, `FP.t`), `api.js` e `local.js` (`FP.api`), `continuar.js` (`FP.continuar`, as regras de episódios e de «acabado», partilhadas com a TV), `router.js` (`FP.router.add(nome, vista)`, `go`, `back`, `refresh`; uma vista devolve `{ el, destroy, update? }`).
- Os atributos `data-fp` e os nomes de funções `FP.*` indicados são o contrato com o resto da app e com as provas. Os nomes de classes CSS são livres.

## Ordem

1. `armazenamento.md` (`store.js`)
2. `barra.md` (`shell.js`)
3. `menu.md` (`menu-v.js`)
4. `addons.md` (`v-addons.js`)
5. `lista.md` (`v-library.js`, «Mais tarde»)

## Segunda entrega (pasta limpa: não há código antigo à mão, nem se deve ir buscá-lo)

| Ordem | Especificação | A escrever |
|---|---|---|
| 1 | `utilitarios.md` | `publica/ui/js/fp.js`, `publica/ui/css/base.css` |
| 2 | `api.md` | `publica/ui/js/api.js` |
| 3 | `protocolo.md` | `publica/ui/js/addons.js` |
| 4 | `fontes.md` | `publica/ui/js/sources.js`, `v-fontes.js`, `publica/ui/css/fontes.css` |
| 5 | `leitor.md` | `publica/ui/js/player.js` |
| 6 | `rotas.md` | `publica/ui/js/router.js`, `app.js`, `v-misc.js` |
| 7 | `dados-e-abrir.md` | `publica/ui/js/data.js`, `v-home.js` |
| 8 | `ficha.md` | `publica/ui/js/v-detail.js`, `publica/ui/css/detail.css` |
| 9 | `pesquisa.md` | `publica/ui/js/v-search.js`, `publica/ui/css/search.css` |

Não mudar comportamento. Os `data-fp`, os nomes `FP.*`, as chaves guardadas e os textos são contrato. O CSS que já existe em `ui/css/` e `publica/ui/css/` fica; o que diz respeito à ficha, pesquisa, fontes e página não encontrada foi tirado e escreve-se de novo (inclui os ajustes do tema Aspecto e do Mac a esses ecrãs). Juntar também o último ponto de `armazenamento.md` (respostas às dúvidas).

## Provas

`python3 tools/publica/provar_web.py <pasta das fotos>` corre a edição pública de ponta a ponta e tem de dar «TUDO CERTO». As provas antigas indicadas em cada ficheiro correm sobre a privada; algumas procuram classes CSS antigas e têm de ser copiadas e adaptadas para `data-fp` antes de servirem na pública.
