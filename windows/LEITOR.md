# Leitor do Windows

## Camadas

- `Player.cs`: janela, libVLC (vídeo) e os comandos. `Fluxo.cs`: retoma, recuperação, link morto, fonte lenta, próximo episódio, saltar, 4K, memória de faixas, «Reportar um problema».
- `leitor.html` (embutido no exe): os comandos do Mac no estilo «Limpo», num WebView2 transparente por cima do vídeo. Só desenha e envia `{c, v}`; o C# responde com `{type: ...}`.
- `Regras/`: decisões sem janela, rede nem libVLC, ports das do Mac. `Testes/` corre-as com os casos de `mac/tests/*` e `tools/relatorios/sanitizar-casos.tsv` (no job `compilar`; em Linux: `mcs -r:System.Core windows/Testes/*.cs windows/Regras/*.cs`). Mudou uma regra no Mac: mudar aqui e nos casos.
- Legendas descarregadas (SRT/VTT) são desenhadas pelo `leitor.html`; as do vídeo (e outros formatos) pelo libVLC.
- Memória por série e perfil: `faixas.json`; volume, letra e ecrã: `player.json` (em `%LOCALAPPDATA%\FramePlay`).

## Ainda não há (face ao Mac)

- As traduções por IA dos addons.
- Aviso de «ficheiro de aviso» pela duração da ficha.
- Os relatórios de análise do motor ficam só no registo local.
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

## Motor de legendas (`MotorLegendas.cs`, `Legendas.cs`, `windows/motor/`)

As classes Java do Android correm **sem alterações** num processo à parte, por filme: `windows/motor/compilar.py` junta-as com substitutos mínimos de `android.*`/`org.json` e com `app/Motor.java` (faz de leitor do Android) e gera `motor.jar`. Uma correção no motor do Android chega ao Windows na compilação seguinte (o `windows.yml` dispara com esses ficheiros).

- **Processo:** JRE `jlink` (`java.base`, `jdk.crypto.ec`) por arquitetura em `motor/`, prioridade baixa, memória limitada, dentro de um «job object»: morre ao fechar o leitor e também se a app cair. No episódio seguinte o mesmo processo continua.
- **Protocolo:** uma linha JSON por mensagem, em stdin/stdout. Para o motor (`c`): `abrir`, `estado` (a cada 500 ms), `usar`, `atraso`, `sincronizar`, `traduzir`, `seguinte`, `url`, `cap`. Do motor (`m`): `pronto`, `log`, `legendas`, `juntar`, `traduzir`, `atraso`, `usar`, `texto`, `acertadas`, `aviso`, `estado`, `botao`, `abertura`, `cap`, `capparar`, `capfechar`. Os campos estão em `Motor.java` e `DoMotor`.
- **Som:** uma segunda instância do libVLC (`Captura`) escreve um WAV de 48 kHz mono do troço pedido, sem relógio (90 s de som em ~0,5 s), e só quando o filme tem reserva. Precisa dos plugins `transcode`, `standard`, `mux_wav` e `access_output_file` (`build.ps1`).
- **Tradução do inglês** para português, espanhol, francês, alemão e italiano (`TradutorFlow`, `TradutorService`, `NativeBergamot`, sem alterações): sem legendas na língua do perfil traduz a inglesa em segundo plano; «Traduzir do inglês» no menu das legendas pede-a à mão. Corre noutro processo Java (`android/content/Ponte.java`), só enquanto traduz. `gfbergamot.dll` compila-se no Linux com o llvm-mingw (`windows/tradutor/compilar.sh`, workflow `windows-tradutor.yml`, em cache); o modelo de cada língua (cerca de 36 MB) vem da Mozilla na primeira vez que é preciso. Com uma ligação marcada no Windows como tendo limite de dados, só se descarrega se a pessoa pedir a tradução.
- **Se falhar:** sem resposta em 70 s, ou se o processo morrer, `SemMotor` volta ao caminho simples (primeira legenda, sem acerto).
- **Segredos:** os endereços só passam pelo stdin; os registos passam pelo `Sanitizer`, e a prova procura endereços no registo.
- **Provar:** `tools/windows/motor_media.py` cria os vídeos; `tools/windows/motor_sim.py` faz de app em Linux (com VLC); `prova_motor` em `tools/windows/teste.py` corre no Windows x64 e ARM64.
