# FramePlay

FramePlay é uma app de streaming para ver filmes e séries: catálogos dos serviços, pesquisa, biblioteca ("Mais Tarde"), continuar a ver, escolha de fontes e legendas em português. Existe como site (instalável), aplicação para Android (telemóvel e TV) e aplicação para Mac.

**Abrir a app:** https://gabrielxyz404.github.io/GABIFLIX/

## O que está neste repositório

- `index.html` — só desvia para `ui/`, mantendo os parâmetros e o `#/...` (as apps instaladas e os atalhos ainda abrem a raiz).
- `ui/` — a interface do FramePlay (JS e CSS simples, sem passo de construção): início, serviços, pesquisa, página do título, Mais Tarde, definições, addons e descobrir.
- `fonts/`, `images/`, `favicons/`, `manifest.json`, `service-worker.js` — letras, ícones e o manifesto do site instalável (o `service-worker.js` só limpa a cache de versões antigas).
- `tv/` — página de instalação da app de TV.
- `android/` — aplicações Android (telemóvel e TV).
- `mac/` — aplicação para Mac.
- `data/` — catálogos dos serviços, atualizados todos os dias por um fluxo automático (`tools/build-catalogs.mjs`).
- `tools/` — ferramentas de construção e de teste.

## Créditos e licença

A interface web do FramePlay parte do [Stremio Web](https://github.com/Stremio/stremio-web), software livre sob a licença GPL-2.0. O código-fonte original está em https://github.com/Stremio/stremio-web, e as alterações feitas aqui (textos, aspeto, funcionalidades) estão neste repositório.

Este projeto mantém a mesma licença: consulta o ficheiro `LICENSE.md`. A fonte Outfit tem a sua própria licença em `FONT-LICENSE-Outfit.txt`.

Stremio é uma marca dos respetivos titulares; este projeto não é afiliado nem endossado por eles.
