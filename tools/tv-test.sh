#!/bin/bash
# Testa o app nativo da TV num emulador: abre, navega com o controle e tira fotos.
set -x
mkdir -p shots
adb install -r android/app/build/outputs/apk/release/app-release.apk
n=0
shot() { sleep "${2:-3}"; n=$((n+1)); f=$(printf "%02d-%s" $n "$1"); adb exec-out screencap -p > "shots/$f.png"; echo "$f: $(adb shell dumpsys activity activities | grep -m1 mResumedActivity)" >> shots/log.txt; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.8; done; }
adb logcat -c
# abertura animada «Montagem» (só no arranque a frio): grava o ecrã e confirma nos registos; num APK de teste só aparece com gfAbertura
adb shell am force-stop io.github.gabrielxyz404.gabiflix; sleep 1
adb shell settings put global animator_duration_scale 1   # o emulador do teste tem as animações desligadas, e com isso a abertura sai logo (como num televisor com as animações desligadas)
(adb shell screenrecord --time-limit 12 --size 960x540 --bit-rate 4000000 /sdcard/abertura.mp4 >/dev/null 2>&1 &)
sleep 1.5
adb shell am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --ez gfAbertura true
sleep 11
adb shell settings put global animator_duration_scale 0
adb pull /sdcard/abertura.mp4 shots/abertura-tv.mp4 || true
adb logcat -d -s GFABERTURA:I > shots/abertura-log.txt
adb shell am force-stop io.github.gabrielxyz404.gabiflix; sleep 1
adb logcat -c
PKG=io.github.gabrielxyz404.gabiflix
# abre a app de novo (arranque limpo): cada secção parte do Início, por isso uma tecla que falhe não estraga as seguintes
fresh() { adb shell am force-stop $PKG; sleep 1; adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep "${1:-7}"; }
# ---- Início: o foco começa no «Ver» do destaque; baixo = serviços (e Continuar a ver); cima = botões do topo ----
fresh 8;                         shot inicio 2
key DPAD_RIGHT;                  shot inicio-mais-tarde 1
key DPAD_RIGHT;                  shot inicio-destaque-seguinte 2
key DPAD_LEFT DPAD_LEFT;         shot inicio-destaque-anterior 2
key DPAD_DOWN;                   shot inicio-servicos 1
key DPAD_RIGHT DPAD_RIGHT;       shot inicio-servicos-direita 1
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; shot inicio-servicos-fim 1
key DPAD_UP DPAD_UP;             shot inicio-topo 1
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; shot inicio-topo-perfil 1
key DPAD_DOWN DPAD_DOWN;         shot inicio-servicos-2 1
key BACK;                        shot voltar-1-destaque 1
key BACK;                        shot voltar-2-aviso 1
# ---- página do Netflix (primeira fila = Top 10: o cartaz com foco tem o aro claro) ----
fresh 8
key DPAD_DOWN DPAD_CENTER;       shot netflix 9
key DPAD_DOWN;                   shot fileira1-top10
key DPAD_RIGHT DPAD_RIGHT;       shot fileira1-top10-item3
key DPAD_DOWN;                   shot fileira2
key DPAD_DOWN DPAD_DOWN;         shot fileira4
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP; shot sobe
key DPAD_UP;                     shot topo-botoes
key DPAD_DOWN DPAD_DOWN;         shot fileira1-outra-vez
key DPAD_CENTER;                 shot titulo 8
key BACK;                        shot volta-titulo
key BACK;                        shot foco-aba
key DPAD_RIGHT DPAD_CENTER;      shot aba-filmes 8
key DPAD_DOWN DPAD_DOWN DPAD_RIGHT; shot grade
key BACK BACK BACK;              shot volta-inicio
# ---- Disney: ficha de uma série ----
fresh 8
key DPAD_DOWN DPAD_RIGHT DPAD_CENTER; shot disney 9
key DPAD_DOWN DPAD_DOWN DPAD_DOWN;    shot disney-desce
key DPAD_CENTER;                 shot disney-titulo 8
key DPAD_DOWN DPAD_DOWN;         shot episodios
key DPAD_RIGHT DPAD_RIGHT;       shot episodios-direita
key DPAD_UP DPAD_UP DPAD_UP;     shot episodios-sobe
key DPAD_CENTER;                 shot assistir-sem-conta 4
# ---- Mais Tarde sem conta (botão «Entrar») e Pesquisa ----
fresh 8
key DPAD_UP DPAD_CENTER;         shot maistarde-sem-conta 4
key BACK;                        shot depois-maistarde 2
key DPAD_RIGHT DPAD_CENTER;      shot pesquisa-aberta 4
adb shell input text "matrix"
key BACK
shot pesquisa 8
key DPAD_DOWN;                   shot pesquisa-desce
# ---- Entrar com o teclado do sistema à vista (o teclado já não tapa a palavra-passe nem o «Entrar») ----
fresh 8
adb shell settings put secure show_ime_with_hard_keyboard 1
key DPAD_UP DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; shot login 4
adb shell input text "nome@exemplo.pt"
shot login-teclado 2
key TAB;                         shot login-palavra-passe 2
adb shell input text "segredo"
shot login-palavra-passe-escrita 2
adb shell settings put secure show_ime_with_hard_keyboard 0
key BACK BACK;                   shot fim
# player (VLC) com um vídeo de teste
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --es gfTestUrl "http://10.0.2.2:8000/teste.mkv"
shot player-abre 15
key DPAD_CENTER;   shot player-pausa 2
key DPAD_CENTER DPAD_RIGHT DPAD_RIGHT;  shot player-avanca 3
adb shell input keyevent DPAD_DOWN; sleep 0.3; adb shell input keyevent DPAD_DOWN; sleep 0.3
adb shell input keyevent DPAD_RIGHT; adb shell input keyevent DPAD_RIGHT; adb shell input keyevent DPAD_RIGHT
shot player-barra 0.2
sleep 2; shot player-barra-depois 0.5
adb shell input keyevent BACK; shot player-back1 1
key BACK;          shot player-sai 4
# botão Atualizar
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell monkey -p io.github.gabrielxyz404.gabiflix -c android.intent.category.LEANBACK_LAUNCHER 1
sleep 6
key DPAD_UP DPAD_RIGHT DPAD_RIGHT; shot u-botao
# (sem OK no «Atualizar»: abre as definições do sistema e tira a app do ecrã)
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --ez gfTestLibrary true
shot h-maistarde 6
key BACK
# Início com «Continuar a ver» (histórico de mentira)
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --ez gfTestHomeContinue true
shot inicio-continuar 14
key DPAD_DOWN;                   shot inicio-continuar-servicos 1
key DPAD_DOWN;                   shot inicio-continuar-foco 1
key DPAD_RIGHT;                  shot inicio-continuar-direita 1
key BACK BACK
# Continuar assistindo: segurar OK para remover
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --ez gfTestContinue true
shot c-continuar 14
key DPAD_DOWN DPAD_DOWN
shot c-foco 3
adb shell input keyevent --longpress KEYCODE_DPAD_CENTER
shot c-segurar 3
key DPAD_CENTER
shot c-removido 5
adb shell input keyevent KEYCODE_MENU
shot c-menu 3
key BACK BACK
# janela das fontes (dados de exemplo)
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --ez gfTestPicker true
shot f-fontes 6
key DPAD_UP DPAD_RIGHT;          shot f-provedor2 2
key DPAD_DOWN;                   shot f-fonte 2
# pesquisa
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell monkey -p io.github.gabrielxyz404.gabiflix -c android.intent.category.LEANBACK_LAUNCHER 1
sleep 6
key DPAD_UP DPAD_RIGHT;          shot s-topo
key DPAD_CENTER;                 shot s-pesquisa 3
adb shell input text "breaking%sbad"
adb shell input keyevent ENTER
shot s-resultados 8
key DPAD_DOWN;                   shot s-desce
key DPAD_CENTER;                 shot s-titulo 8
adb shell am force-stop io.github.gabrielxyz404.gabiflix
adb shell "am start -n io.github.gabrielxyz404.gabiflix/.tv.TvHomeActivity --es gfTestMeta '{\"id\":\"tt0903747\",\"type\":\"series\",\"name\":\"Breaking Bad\"}'"
shot d-serie 8
key DPAD_DOWN;                   shot d-foco-episodios
key DPAD_CENTER;                 shot d-painel 3
key DPAD_LEFT DPAD_DOWN DPAD_DOWN; shot d-temporada 3
key DPAD_RIGHT DPAD_DOWN;        shot d-episodio 2
key BACK;                        shot d-fecha 2
adb logcat -d | grep -iE "vlc|PlayerActivity|gabiflix" | grep -v "BroadcastQueue\|ConnectivityService\|NetworkFactory\|Ethernet" | tail -60 > shots/player.txt
adb logcat -d | grep -E "FATAL|AndroidRuntime: |E/AndroidRuntime|Exception" | grep -v "RuntimeInit\|boot image\|lock profiling\|Calling main\|Shutting down\|VM exiting" | head -60 > shots/crash.txt
cat shots/crash.txt shots/log.txt
exit 0
