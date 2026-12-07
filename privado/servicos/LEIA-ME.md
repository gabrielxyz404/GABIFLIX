# Logótipos dos serviços (versão privada)

Logótipos de marcas registadas. Só para a versão privada. Na versão pública, substituir por ícones próprios ou letras.

**Como se retira:** apagar a pasta `privado/servicos/`. O código lê tudo de `mapa.json` (id do serviço → ficheiro); sem a pasta, ou sem um dos ficheiros, volta às letras/nomes de antes. Não há mais nada a mudar.

- Web (telemóvel e Mac): `ui/js/logos.js` lê `mapa.json` uma vez e usa o campo `web` (SVG ou PNG).
- TV nativa: `android/app/build.gradle` junta esta pasta aos *assets* do APK; `ServiceLogos.java` lê `servicos/mapa.json` e usa o campo `tv` (PNG recortado, lado maior 320 px). Sem a pasta, o APK compila na mesma e a TV mostra os nomes.
- O logótipo do **CineTime** é nosso e fica fora desta pasta: `ui/img/cinetime.svg` e `android/app/src/main/res/drawable-xhdpi/logo_cinetime.png`.

## Origem de cada ficheiro

| id | ficheiros | origem |
|---|---|---|
| netflix | `netflix.svg`, `tv/netflix.png` | simple-icons (commit `51aa779`), `icons/netflix.svg`; fonte indicada: https://brand.netflix.com/en/assets/logos |
| hbo | `hbo.svg`, `tv/hbo.png` | simple-icons, `icons/hbomax.svg`; fonte indicada: https://commons.wikimedia.org/wiki/File:Max_2025_logo.svg (é o wordmark «max», não diz «HBO») |
| appletv | `appletv.svg`, `tv/appletv.png` | simple-icons, `icons/appletv.svg`; fonte indicada: https://en.wikipedia.org/wiki/File:Apple_TV_(logo).svg |
| paramount | `paramount.svg`, `tv/paramount.png` | simple-icons, `icons/paramountplus.svg`; fonte indicada: https://www.paramount.com/brand/paramount-plus |
| disney | `disney.svg`, `tv/disney.png` | dashboard-icons (homarr-labs, commit `a3b1928`), `svg/disney-plus.svg`. Coleção da comunidade: **não confirmado como ficheiro oficial** |
| prime | `prime.svg`, `tv/prime.png` | dashboard-icons, `svg/prime-video.svg`. Idem: **não confirmado como oficial** |
| globoplay | `globoplay.png`, `tv/globoplay.png` | **ficheiro fornecido pelo utilizador** (PNG 256×256, 07/12/2026), não é de uma fonte pública. Falta confirmar se é o oficial |
| clarovideo | `clarovideo.png`, `tv/clarovideo.png` | **ficheiro fornecido pelo utilizador** (PNG 512×512, 07/12/2026), não é de uma fonte pública. Falta confirmar se é o oficial |

Os ficheiros originais, sem alterações, de simple-icons e dashboard-icons estão em `originais/`.

## O que foi alterado nos ficheiros (só cor e recorte, nada redesenhado)
- Glifos de uma cor (Netflix, HBO Max, Apple TV, Paramount+): acrescentado `fill` com a cor da marca (Netflix `#E50914`, Paramount+ `#0064FF`, os outros branco, para lerem no fundo escuro).
- Disney+: retirado o mosaico escuro de fundo (primeiro `<path>`). Prime Video: texto escuro `#232f3e` trocado por branco. Todos os SVG: `viewBox` recortado ao desenho e `<title>` retirado.
- `tv/*.png`: o mesmo desenho rasterizado (Chromium), fundo transparente.
- Globoplay (ficheiro do utilizador): fundo quase preto `#111` passado a transparente (alfa pelo vermelho, cor desassociada do fundo), recorte rente ao wordmark e ampliação 3x (Lanczos) porque a origem só tem 232 px de largura útil. O degradê vermelho→laranja é o do ficheiro.
- Claro video (ficheiro do utilizador): já tinha transparência; o «video» preto passou a branco por troca de cor e o desenho foi recortado rente.

## Para substituir Globoplay e Claro video
Basta pôr outros ficheiros com **os mesmos nomes** (podem ser SVG: nesse caso mudar `web` em `mapa.json` para `.svg`):
- `privado/servicos/globoplay.png` e `privado/servicos/tv/globoplay.png`
- `privado/servicos/clarovideo.png` e `privado/servicos/tv/clarovideo.png`
Fundo transparente, texto claro ou colorido (a app é escura). Recortar rente ao desenho.
