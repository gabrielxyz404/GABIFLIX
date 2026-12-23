# Leitor do Windows

## Camadas

- `Player.cs`: janela, libVLC (vídeo) e a lógica dos comandos.
- `leitor.html` (embutido no exe): os comandos do Mac no estilo «Limpo», num WebView2 transparente por cima do vídeo. Só desenha e envia `{c, v}`; o C# responde com `{type: ...}`.
- `Regras/`: regras sem janela nem libVLC, ports das do Mac (`SeekCoalescer`, `Legenda`).
- Legendas descarregadas (SRT/VTT) são desenhadas pelo `leitor.html`; as do vídeo (e outros formatos) pelo libVLC.

## Entrada (ponte, `bridge.js` → `MainForm.OnMessage`)

`playSessionX(url, subs, type, id, start, extra)`, o mesmo do Mac (`ui/js/player.js`, `FlowExtras` em `mac/Sources/PlayerFlow.swift`).

| Campo | Conteúdo |
|---|---|
| `url` | vídeo, só `http(s)` (no desktop não há transferências: `file://` é recusado) |
| `subs` | texto JSON: lista de endereços de legendas |
| `type`, `id` | `movie`/`series`; `tt…` ou `tt…:temporada:episódio` |
| `start` | ponto de retoma em ms (texto) |
| `extra` | texto JSON: `bases[{n,b}]` (addons de fontes), `subBases[{n,b}]` (addons de legendas), `srcAddon`, `srcName`, `srcTitle`, `srcFile`, `srcSize`, `metaBase`, `title`, `srcKey`, `srcClaim4k` (0/1), `traducao` (bool), `perfil`, `audioLang`, `subLang`, `clickMs`, `provider` |

Os endereços de `bases`, `subBases`, `subs` e `url` podem levar chaves pessoais: nunca em registos, relatórios ou CI (regras de `ReportSanitizer.swift`; `Sanitizer` em `Core.cs`).

## Saída (o que o `MainForm` espera do leitor)

- `new PlayerForm(Play play, Rectangle bounds, bool maximized, CoreWebView2Environment env)`, `Show()`, `Close()`.
- `event Action<long,long> Progress` (tempo, duração em ms), a cada ~5 s: fica em `last-session.json`.
- `event Action<long,long,bool> Done` (tempo, duração, acabou), uma vez ao fechar: o `MainForm` mostra-se, entrega `gfNativeProgress` e solta o «em uso».
- `Command(string[])`: comandos `p-*` usados por `tools/windows/teste.py`.
- Um `LibVLC` por filme, libertado ao fechar (a memória volta ao valor de antes).

Regras de progresso já cumpridas e que têm de ficar: a retoma não grava por cima antes de chegar ao ponto; um vídeo de menos de 2 min num `tt…` é aviso do debrid e não conta; fechar antes da retoma mantém o ponto antigo.

## Chamadas à página que o leitor final precisa e que o `MainForm` ainda não faz

| Página | Quando (como em `mac/Sources/main.swift`) |
|---|---|
| `gfNativeProgress(tempo, duração, acabou, url, videoId, quando, genérico)` | já é chamada; falta passar o início do genérico (hoje vai 0) |
| `gfNot4k([[srcKey, altura]])` | a fonte dizia 4K e a imagem mede menos |
| `gfOpenEpisodeSources(videoId)` | fechou sem fonte igual para o episódio seguinte |

## Motor de legendas (acerto pelo áudio)

As classes `android/app/src/main/java/io/github/gabrielxyz404/gabiflix/audiosync/*.java` compilam num JDK sem Android e correm numa JRE reduzida no Windows (`tools/windows/MotorProva.java`, `motor.py`, job do CI). Pesos: `android/app/src/main/assets/silero_v5_16k.bin`.

O que falta para o usar na app:

1. Áudio: PCM 16 kHz mono das janelas que o motor pede (`AudioSyncSession.Source.capture(inícioMs, duraçãoMs, …)`). No Windows há que o obter com uma segunda instância do libVLC (callbacks de áudio), sem tocar na do filme.
2. Processo auxiliar: protocolo entre o C# e a JVM (pedido de janelas, resposta com PCM, resultado `Decision`), com a JRE `jlink` no instalador e o processo morto ao fechar o leitor.
3. Fora de `audiosync/`, o fluxo (`AudioSyncAuto`, `AudioSyncCore`, `SubtitleSync`, `EmbeddedSubs`, `HttpFetch`, `SubTranslate`, `SubtitleAddons`) depende de classes Android ou de `org.json`: ou se separam as partes puras no código do Android (com o dono do motor) ou se reescrevem em C#.
4. Tradução EN→PT: o Android usa Bergamot nativo só ARM64 Android (`libgfbergamot.so`) e o Mac usa o tradutor da Apple. No Windows teria de se compilar o Bergamot para x64/ARM64 (`tools/traducao/nativo`). Até lá a app esconde a opção.
