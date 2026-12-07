#!/bin/bash
# Uma sessão de emulador de TV: atualização pelo botão Atualizar (cliente antigo, novo, release antiga) e a cadência do ecrã (main, esta branch)
T=tools/atualizar-abi-test
bash $T/tv.sh apks/base.apk antes FramePlay.apk test-release
bash $T/tv.sh apks/novo.apk depois FramePlay-x86.apk test-release
bash $T/tv.sh apks/novo.apk depois-release-antiga FramePlay.apk test-release-antiga
bash $T/cadencia.sh apks/base.apk antes 0
bash $T/cadencia.sh apks/novo.apk depois 1
bash $T/cadencia-episodio.sh apks/novo.apk episodio
exit 0
