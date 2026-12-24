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

Por especificar (entrega seguinte): ficha, pesquisa, janela de fontes, ponte do leitor, rotas, API, utilitários e protocolo dos addons.

## Provas

`python3 tools/publica/provar_web.py <pasta das fotos>` corre a edição pública de ponta a ponta e tem de dar «TUDO CERTO». As provas antigas indicadas em cada ficheiro correm sobre a privada; algumas procuram classes CSS antigas e têm de ser copiadas e adaptadas para `data-fp` antes de servirem na pública.
