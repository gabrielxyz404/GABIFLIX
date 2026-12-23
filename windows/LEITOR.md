# Leitor do Windows

## Camadas

- `Player.cs`: janela, libVLC (vídeo) e os comandos. `Fluxo.cs`: retoma, recuperação, link morto, fonte lenta, próximo episódio, saltar, 4K, memória de faixas, «Reportar um problema».
- `leitor.html` (embutido no exe): os comandos do Mac no estilo «Limpo», num WebView2 transparente por cima do vídeo. Só desenha e envia `{c, v}`; o C# responde com `{type: ...}`.
- `Regras/`: decisões sem janela, rede nem libVLC, ports das do Mac. `Testes/` corre-as com os casos de `mac/tests/*` e `tools/relatorios/sanitizar-casos.tsv` (no job `compilar`; em Linux: `mcs -r:System.Core windows/Testes/*.cs windows/Regras/*.cs`). Mudou uma regra no Mac: mudar aqui e nos casos.
- Legendas descarregadas (SRT/VTT) são desenhadas pelo `leitor.html`; as do vídeo (e outros formatos) pelo libVLC.
- Memória por série e perfil: `faixas.json`; volume, letra e ecrã: `player.json` (em `%LOCALAPPDATA%\FramePlay`).

## Ainda não há (face ao Mac)

- Motor de legendas: acerto pelo som, «Sincronizar pela fala», escolha entre várias legendas pelo áudio, tradução, «fonte de outra versão» (depende da recusa do áudio e das legendas).
- Abertura achada pelo som (só pelo capítulo), preparação antecipada das legendas do episódio seguinte (só se acha a fonte), aviso de «ficheiro de aviso» pela duração da ficha.
- HDR e tons em ecrã normal ficam a cargo do libVLC (d3d11); não há como prová-los no CI (sem ecrã HDR nem placa gráfica).

## Entrada (ponte, `bridge.js` → `MainForm.OnMessage`)

`playSessionX(url, subs, type, id, start, extra)`, o mesmo do Mac (`ui/js/player.js`, `FlowExtras` em `mac/Sources/PlayerFlow.swift`).

| Campo | Conteúdo |
|---|---|
| `url` | vídeo, só `http(s)` (no desktop não há transferências: `file://` é recusado) |
| `subs` | texto JSON: lista de endereços de legendas |
| `type`, `id` | `movie`/`series`; `tt…` ou `tt…:temporada:episódio` |
| `start` | ponto de retoma em ms (texto) |
| `extra` | texto JSON: `bases[{n,b}]` (addons de fontes), `subBases[{n,b}]` (addons de legendas), `srcAddon`, `srcName`, `srcTitle`, `srcFile`, `srcSize`, `metaBase`, `title`, `srcKey`, `srcClaim4k` (0/1), `traducao` (bool), `perfil`, `audioLang`, `subLang`, `clickMs`, `provider` |

Os endereços de `bases`, `subBases`, `subs` e `url` podem levar chaves pessoais: nunca em registos, relatórios ou CI (regras de `ReportSanitizer.swift`; `Sanitizer` em `Regras/Sanitizer.cs`).

## Saída (o que o `MainForm` espera do leitor)

- `new PlayerForm(Play, Rectangle bounds, bool maximized, CoreWebView2Environment)`, `Show()`, `Close()`.
- `Progress(tempo, duração)` a cada ~5 s; `Done(tempo, duração, acabou)` uma vez ao fechar; `Credits`; `Not4k(srcKey, altura)`.
- `NextPlay` (episódio seguinte ou outra fonte) e `PickerId` (abrir as fontes de um episódio), lidos no `Done`.
- `Command(string[])`: comandos `p-*` de `tools/windows/teste.py`.
- Um `LibVLC` por filme, libertado ao fechar.

## Motor de legendas (por ligar: `MotorLegendas.cs`)

As classes `android/app/src/main/java/io/github/gabrielxyz404/gabiflix/audiosync/*.java` compilam num JDK sem Android e correm numa JRE reduzida no Windows (`tools/windows/MotorProva.java`, `motor.py`, job do CI). Pesos: `android/app/src/main/assets/silero_v5_16k.bin`.

Para o ligar:

1. Implementar `IMotorLegendas`: processo auxiliar (JRE `jlink` no instalador), protocolo por stdin/stdout (pedido de janelas de áudio, resposta PCM 16 kHz mono, `Decision`), morto ao fechar o leitor.
2. Áudio: uma segunda instância do libVLC (callbacks de áudio), sem tocar na do filme. O endereço do vídeo nunca vai para registos.
3. Ligar no `PlayerForm`: chamar `Analisar` depois do `LoadSub` (as falas estão em `cues`) e aplicar o `Veredito` com `SetDelay`; o botão «Sincronizar pela fala» vai no painel `#sync` do `leitor.html`.
4. Fora de `audiosync/`, o fluxo do Android depende de classes Android ou de `org.json`: separar as partes puras com o dono do motor, ou reescrever em C#.
5. Tradução EN→PT: compilar o Bergamot para x64/ARM64 (`tools/traducao/nativo`). Até lá a app não mostra a opção.
