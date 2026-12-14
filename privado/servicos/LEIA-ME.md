# Logótipos dos serviços (versão privada)

Logótipos de marcas registadas. Só para a versão privada. Na versão pública, substituir por ícones próprios ou letras.

**Como se retira:** apagar a pasta `privado/servicos/`. O código lê tudo de `mapa.json` (id do serviço → ficheiro); sem a pasta, ou sem um dos ficheiros, volta às letras/nomes de antes. Não há mais nada a mudar.

- Web (telemóvel e Mac): `ui/js/logos.js` lê `mapa.json` uma vez e usa o campo `web` (SVG ou PNG, em `web/`; essa pasta fica fora do APK).
- TV nativa: `android/app/build.gradle` junta esta pasta aos *assets* do APK; `ServiceLogos.java` lê `servicos/mapa.json` e usa o campo `tv` (PNG recortado, lado maior 320 px). Sem a pasta, o APK compila na mesma e a TV mostra os nomes.
- O logótipo do **CineTime** é nosso e fica fora desta pasta: `ui/img/cinetime.svg` e `android/app/src/main/res/drawable-xhdpi/logo_cinetime.png`.

## Origem de cada ficheiro

| id | ficheiros | origem |
|---|---|---|
| netflix | `web/netflix.png`, `tv/netflix.png` | **ficheiro fornecido pelo utilizador** (JPG 700×300, wordmark «NETFLIX» vermelho em fundo preto, 08/12/2026), não é de uma fonte pública. Original em `originais/netflix-utilizador.jpg` |
| hbo | `web/hbo.png`, `tv/hbo.png` | **ficheiro fornecido pelo utilizador** (JPG 1000×667, «HBO max» branco em fundo degradê roxo, 08/12/2026), não é de uma fonte pública. Original em `originais/hbo-utilizador.jpg` |
| appletv | `web/appletv.svg`, `tv/appletv.png` | simple-icons, `icons/appletv.svg`; fonte indicada: https://en.wikipedia.org/wiki/File:Apple_TV_(logo).svg |
| paramount | `web/paramount.png`, `tv/paramount.png` | **ficheiro fornecido pelo utilizador** (PNG 1280×797 com transparência, montanha + «Paramount+», 08/12/2026), não é de uma fonte pública. Original em `originais/paramount-utilizador.png` |
| disney | `web/disney.svg`, `tv/disney.png` | dashboard-icons (homarr-labs, commit `a3b1928`), `svg/disney-plus.svg`. Coleção da comunidade: **não confirmado como ficheiro oficial** |
| prime | `web/prime.svg`, `tv/prime.png` | dashboard-icons, `svg/prime-video.svg`. Idem: **não confirmado como oficial** |
| globoplay | `web/globoplay.png`, `tv/globoplay.png` | **ficheiro fornecido pelo utilizador** (PNG 256×256, 07/12/2026), não é de uma fonte pública. Falta confirmar se é o oficial |
| clarovideo | `web/clarovideo.png`, `tv/clarovideo.png` | **ficheiro fornecido pelo utilizador** (PNG 512×512, 07/12/2026), não é de uma fonte pública. Falta confirmar se é o oficial |

Os ficheiros originais, sem alterações, de simple-icons e dashboard-icons (Apple TV, Disney+, Prime Video) e os ficheiros do utilizador (Netflix, HBO Max, Paramount+, Globoplay e Claro video onde aplicável) estão em `originais/`. Esta pasta não entra no APK.

## Marcas do Disney+ (separadores Disney, Pixar, Marvel, Star Wars, National Geographic)
Opcionais, só para os separadores da página do Disney+. A web lê `marcas/<id>.svg` ou `marcas/<id>.png` (ids `disney`, `pixar`, `marvel`, `starwars`, `natgeo`; ou a secção `marcas` do `mapa.json`); a TV lê `tv/marca-<id>.png` (a pasta não pode chamar-se `marcas` porque o `build.gradle` exclui as pastas com esse nome dos assets). Sem o ficheiro fica o nome em texto.
Todos os cinco são **ficheiros fornecidos pelo utilizador** (14/12/2026), não de uma fonte pública; os originais estão em `originais/marca-<id>-utilizador.png`. Marvel e Star Wars traziam o xadrez de «transparência» desenhado na imagem: a forma foi extraída pela luminância (Marvel: o bloco escuro com as letras vazadas; Star Wars: o desenho claro), sem redesenhar. Todos viraram PNG monocromático com alfa, recortado rente, 96 px de altura: `marcas/<id>.png` (branco, para a pílula escura) e `marcas/<id>-escuro.png` (#111, para a pílula ativa branca; a UI hoje usa a branca com um filtro, a escura fica de reserva); `tv/marca-<id>.png` é a branca (a TV faz a silhueta escura sozinha).

## O que foi alterado nos ficheiros (só cor e recorte, nada redesenhado)
- Apple TV (glifo de uma cor): acrescentado `fill` branco para ler no fundo escuro.
- Netflix (ficheiro do utilizador): fundo preto passado a transparente com o alfa pela componente vermelha (cor fixa `#E50914`, sem halo escuro nas bordas) e recorte rente ao wordmark. Sem redesenho.
- HBO Max (ficheiro do utilizador): fundo roxo retirado com alfa pela diferença entre o branco e o degradê (estimado por ajuste polinomial ao fundo), ruído JPEG fora das letras limpo, texto branco puro e recorte rente (inclui o «TM»).
- Paramount+ (ficheiro do utilizador): já tinha transparência; usado tal como está, só recortado rente. É o logótipo completo (montanha + «Paramount+»).
- Disney+: retirado o mosaico escuro de fundo (primeiro `<path>`). Prime Video: texto escuro `#232f3e` trocado por branco. Todos os SVG: `viewBox` recortado ao desenho e `<title>` retirado.
- `tv/*.png`: Apple TV, Disney+ e Prime Video, o mesmo desenho rasterizado (Chromium). Os dos ficheiros do utilizador são o PNG redimensionado (Lanczos) para lado maior de 320 px. Todos com fundo transparente.
- Globoplay (ficheiro do utilizador): fundo quase preto `#111` passado a transparente (alfa pelo vermelho, cor desassociada do fundo), recorte rente ao wordmark e ampliação 3x (Lanczos) porque a origem só tem 232 px de largura útil. O degradê vermelho→laranja é o do ficheiro.
- Claro video (ficheiro do utilizador): já tinha transparência; o «video» preto passou a branco por troca de cor e o desenho foi recortado rente.

## Para substituir qualquer um
Basta pôr outros ficheiros com **os mesmos nomes** (podem ser SVG: nesse caso mudar `web` em `mapa.json` para `.svg`):
- `privado/servicos/web/globoplay.png` e `privado/servicos/tv/globoplay.png`
- `privado/servicos/web/clarovideo.png` e `privado/servicos/tv/clarovideo.png`
Fundo transparente, texto claro ou colorido (a app é escura). Recortar rente ao desenho.
