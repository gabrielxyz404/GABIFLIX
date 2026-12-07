#!/bin/bash
# Pacote A, TV (emulador Android TV API 30). $1 = apk, $2 = rótulo (antes|depois). Servidor de mentira local (site, conta, Cinemeta): nenhum addon, nenhuma chave.
# Cada cenário escreve linhas "MEDIDA nome=valor" em shots/resultado-tv-<rotulo>.txt; o comparar.py junta antes e depois.
APK=$1; L=${2:-depois}; P=tv
OUT=${OUT:-shots}; mkdir -p "$OUT"; RES=$OUT/resultado-$P-$L.txt; : > "$RES"
PKG=io.github.gabrielxyz404.gabiflix
UI=tools/android-subs-test/ui.py
PORT=8300; M=http://10.0.2.2:$PORT; H=http://127.0.0.1:$PORT
say() { echo "$*" | tee -a "$RES"; }
snap() { sleep "${2:-0.5}"; adb exec-out screencap -p > "$OUT/$L-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml 2>/dev/null; }
tem() { dump | python3 $UI texts 2>/dev/null | grep -qi "$1"; }
ctl() { curl -s "$H/_ctl?$1" >/dev/null; }
tecla() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.8; done; }
set -x
adb wait-for-device
for i in $(seq 1 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done
sleep 10
adb root >/dev/null 2>&1; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1800000
adb logcat -G 16M >/dev/null 2>&1
adb shell input keyevent HOME; sleep 2
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1     # o emulador novo arranca em modo toque: uma tecla de navegação antes do primeiro cenário
adb uninstall $PKG >/dev/null 2>&1; adb install -r "$APK" >/dev/null || adb install -r "$APK"
{ echo "perfil=$P versao=$L"; adb shell getprop ro.build.version.sdk; adb shell wm size; } | tr -d '\r' >> "$RES"
pkill -f pacote-a-test/mock.py; nohup python3 tools/pacote-a-test/mock.py $PORT "$PWD" >/tmp/mock.out 2>&1 &
sleep 3; curl -s "$H/_ctl?reset=1"; echo

# ---------- funções ----------
abre() {   # extras do arranque; o site e a conta são os de mentira
  adb shell am start -n $PKG/.tv.TvHomeActivity --ez gfPerf true --es gfTestSiteHosts "$M/novo/,$M/antigo/" --es gfTestApi "$M/" "$@" >/dev/null 2>&1
}
limpa() { adb shell am force-stop $PKG; adb shell pm clear $PKG >/dev/null; adb logcat -c; ctl reset=1; }
volta_app() { adb shell input keyevent HOME; sleep 2; adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; }
# conta pedidos do registo do servidor: conta "filtro python sobre e (dict com t,m,p,s,k,api,all)" desde o instante $2 (epoch, opcional)
conta() { curl -s "$H/_log" | python3 -c "
import sys,json
t0=float('${2:-0}')
L=[e for e in json.load(sys.stdin) if e['t']>=t0]
e=None
print(sum(1 for e in L if $1))"; }
agora() { python3 -c 'import time;print(round(time.time(),3))'; }
logc() { adb logcat -d -v epoch 2>/dev/null; }
hero_s() {   # segundos entre o arranque do ecrã inicial e o primeiro destaque (home-hero)
  logc | python3 -c "
import sys,re
t0=t1=None
for l in sys.stdin:
    m=re.match(r'\s*(\d+\.\d+)',l)
    if not m: continue
    t=float(m.group(1))
    if t0 is None and re.search(r'START u0.*TvHomeActivity',l): t0=t
    if t1 is None and 'GFPERF' in l and 'home-hero|' in l: t1=t
print('%.1f'%(t1-t0) if t0 and t1 else 'n/d')"; }
heroes() { logc | grep -c "GFPERF.*home-hero|"; }
fatais() { adb logcat -d | grep -cE "FATAL EXCEPTION"; }

# ---------- S3 + S16: arranque a frio, 2.ª abertura (uma hora depois), 3.ª abertura com o site em baixo ----------
limpa; ctl "lat=manifest.json&ms=300"
T=$(agora); abre --ez gfTestApiLive true; sleep 30; snap s3-frio-1 0.2
say "MEDIDA s3_pedidos_HEAD_1a_abertura=$(conta "e['m']=='HEAD' and e['p'].endswith('manifest.json')" $T)"
say "MEDIDA s3_pedidos_de_dados_1a_abertura=$(conta "e['m']=='GET' and '/data/' in e['p']" $T)"
say "MEDIDA s16_destaque_1a_abertura_s=$(hero_s)"
adb shell am force-stop $PKG; adb logcat -c; sleep 2
T=$(agora); abre --ez gfTestApiLive true --ei gfTestHourShift 25; sleep 25; snap s16-2a-abertura 0.2
say "MEDIDA s3_pedidos_HEAD_2a_abertura=$(conta "e['m']=='HEAD' and e['p'].endswith('manifest.json')" $T)"
say "MEDIDA s16_dados_baixados_de_novo_2a_abertura=$(conta "e['m']=='GET' and '/data/' in e['p'] and e['s']==200" $T)"
say "MEDIDA s16_dados_revalidados_304_2a_abertura=$(conta "e['m']=='GET' and '/data/' in e['p'] and e['s']==304" $T)"
say "MEDIDA s16_destaque_2a_abertura_s=$(hero_s)"
adb shell am force-stop $PKG; adb logcat -c; sleep 2
ctl "fail=/data/&n=-1"
T=$(agora); abre --ez gfTestApiLive true --ei gfTestHourShift 50; sleep 14; snap s16-3a-site-em-baixo 0.2
say "MEDIDA s16_destaque_com_site_em_baixo=$(heroes)"
ctl clear=1

# ---------- S1 + S6a: "Continuar a ver" sobrevive a um pedido que falha; o destaque repete-se ----------
limpa
abre --ez gfTestApiLive true; sleep 15; snap s1-antes-da-falha 0.2
say "MEDIDA s1_fileira_antes=$(tem 'Continuar' && echo sim || echo nao)"
ctl "fail=datastoreGet&n=-1"; sleep 50                   # passa a validade da biblioteca guardada (45 s)
adb logcat -c; volta_app; sleep 6; snap s1-durante-a-falha 0.2
say "MEDIDA s1_fileira_durante_a_falha=$(tem 'Continuar' && echo sim || echo nao)"
say "MEDIDA s1_ultimo_cont_show=$(adb logcat -d | grep 'GFPERF.*cont-show|' | tail -1 | sed -E 's/.*cont-show\|([0-9]+)\|.*/\1/')"
T=$(agora); ctl clear=1; sleep 25; snap s1-depois-da-falha 0.2
say "MEDIDA s1_biblioteca_pedida_com_sucesso_depois=$(conta "e.get('api')=='datastoreGet' and e['s']==200" $T)"
say "MEDIDA s1_fileira_depois=$(tem 'Continuar' && echo sim || echo nao)"
# a rede volta (modo avião): repete logo, sem esperar pelos 15 s
volta_app; sleep 3; ctl "fail=datastoreGet&n=-1"; sleep 46; adb logcat -c; volta_app; sleep 4
adb shell cmd connectivity airplane-mode enable >/dev/null 2>&1; sleep 4; ctl clear=1; T=$(agora)
adb shell cmd connectivity airplane-mode disable >/dev/null 2>&1; sleep 12
say "MEDIDA s6_rede_voltou_detetada=$(adb logcat -d | grep -c 'GFPERF.*rede-voltou')"
say "MEDIDA s6_biblioteca_pedida_apos_rede=$(conta "e.get('api')=='datastoreGet' and e['s']==200" $T)"

# ---------- S17: a biblioteca não é pedida duas vezes ao voltar do player ----------
limpa
JOGADO='{"meta":{"id":"tt9000001","type":"movie","name":"Filme de Teste Um","poster":""},"videoId":"tt9000001","time":600000,"length":2700000}'
T=$(agora); abre --ez gfTestApiLive true --es gfTestPlayed "$JOGADO"; sleep 8
adb shell input keyevent HOME; sleep 2; ctl logclear=1; T=$(agora)
adb shell monkey -p $PKG -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep 12
say "MEDIDA s17_biblioteca_inteira_pedida_ao_voltar=$(conta "e.get('api')=='datastoreGet' and e.get('all')" $T)"
say "MEDIDA s17_gravacoes_do_progresso=$(conta "e.get('api')=='datastorePut'" $T)"
snap s17-voltar 0.2

# ---------- S5: "Sair da conta" pede confirmação ----------
limpa
abre --ez gfTestApiLive true; sleep 12; adb shell input keyevent DPAD_DOWN; sleep 1
nav() { for i in $(seq 1 25); do k=$(dump | python3 $UI nav "$1"); [ "$k" = HERE ] && return 0; [ "$k" = NONE ] && return 1; adb shell input keyevent KEYCODE_$k; sleep 0.7; done; return 1; }
nav Perfil; adb shell input keyevent DPAD_CENTER; sleep 2; snap s5-perfil 0.2
nav "Sair da conta"; adb shell input keyevent DPAD_CENTER; sleep 2; snap s5-depois-do-primeiro-ok 0.2
say "MEDIDA s5_pede_confirmacao=$(tem 'Sair da conta?' && echo sim || echo nao)"
adb shell input keyevent DPAD_CENTER; sleep 2        # o foco está no botão por omissão: um OK sem querer
say "MEDIDA s5_sessao_apos_ok_sem_querer=$(nav Perfil && adb shell input keyevent DPAD_CENTER && sleep 2 && (tem 'Sair da conta' && echo mantida || echo terminada))"
snap s5-sessao 0.2

# ---------- S18: o ecrã não fica sempre ligado ----------
limpa
abre --ez gfTestApiLive true; sleep 12
say "MEDIDA s18_janela_com_ecra_sempre_ligado=$(adb shell dumpsys window windows | grep -A12 'TvHomeActivity' | grep -c 'KEEP_SCREEN_ON')"
say "MEDIDA s18_wakelocks_do_app=$(adb shell dumpsys power | grep -c "SCREEN_.*$PKG")"

# ---------- S8: respostas a ecrãs destruídos não fecham a app ----------
limpa
adb shell settings put global always_finish_activities 1
ctl "lat=datastoreGet&ms=2500"; ctl "lat=/data/&ms=2000"
abre --ez gfTestApiLive true; sleep 1.5; adb shell input keyevent HOME; sleep 8
say "MEDIDA s8_fatais_ecras_destruidos=$(fatais)"
adb logcat -d | grep -E "FATAL EXCEPTION|destroyed activity" -A4 | cut -c1-200 | head -12 >> $OUT/s8-$L.log
adb shell settings put global always_finish_activities 0; ctl clear=1

# ---------- S6b + S19: catálogo falha e recupera; um só trabalho por catálogo; abas; pesquisa ----------
limpa
ctl "fail=/data/netflix&n=-1"
abre --ez gfTestApiLive true --ez gfTestContinue true; sleep 14; snap s6b-catalogo-falhou 0.2
say "MEDIDA s6b_botao_tentar_de_novo=$(tem 'Tentar de novo' && echo sim || echo nao)"
T=$(agora); ctl clear=1; sleep 20; snap s6b-recuperou 0.2
say "MEDIDA s6b_catalogo_recuperou_sozinho=$(tem 'Tentar de novo' && echo nao || echo sim) pedidos_200=$(conta "e['m']=='GET' and '/data/netflix' in e['p'] and e['s']==200" $T)"
limpa
abre --ez gfTestApiLive true --ez gfTestContinue true; sleep 25
adb logcat -d | grep GFPARSE | sed -E 's/.*parse\|//' | sort | uniq -c | sort -rn | head -8 > $OUT/s19-parse-$L.txt
say "MEDIDA s19_max_interpretacoes_do_mesmo_ficheiro=$(awk 'NR==1{print $1}' $OUT/s19-parse-$L.txt)"
say "MEDIDA s19_interpretacoes_total=$(adb logcat -d | grep -c GFPARSE)"
nav "Séries" && { adb shell input keyevent DPAD_CENTER; sleep 4; }
say "MEDIDA s19_troca_de_aba_viewholders_reciclados=$(adb logcat -d | grep 'GFPERF.*tab-switch|' | tail -1 | sed -E 's/.*recycled=//')"
snap s19-abas 0.2
adb shell input keyevent BACK; sleep 2
limpa
abre --ez gfTestApiLive true --es gfTestQuery "teste"; sleep 12
say "MEDIDA s19_pesquisa_foco_na_caixa_de_texto=$(dump | grep -c 'EditText[^>]*focused="true"')"
snap s19-pesquisa 0.2
say "MEDIDA fatais_total=$(fatais)"

curl -s "$H/_log" | python3 -c "
import sys,json
L=json.load(sys.stdin)
for e in L: e.pop('t',None)
json.dump(L[-400:],open('$OUT/pedidos-$L.json','w'))" || true
adb logcat -d | grep -E "GFPERF|GFPARSE|GFCRASH|FATAL" | cut -c1-240 > "$OUT/logcat-$L.txt"
exit 0
