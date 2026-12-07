#!/bin/bash
# Uma sessão de emulador de telemóvel: atualização (cliente antigo, cliente novo, release antiga) e ui/ direto (antes, depois, depois com a raiz leve)
T=tools/atualizar-abi-test
bash $T/telemovel.sh apks/base.apk antes FramePlay.apk apks/alvo-universal.apk test-release
bash $T/telemovel.sh apks/novo.apk depois FramePlay-x86_64.apk apks/alvo-x86_64.apk test-release
bash $T/telemovel.sh apks/novo.apk depois-release-antiga FramePlay.apk apks/alvo-universal.apk test-release-antiga
bash $T/ui-direto.sh apks/base.apk antes gfTestWeb 8000 3
bash $T/ui-direto.sh apks/novo.apk depois gfTestSite 8000 3
bash $T/ui-direto.sh apks/novo.apk depois-raiz-leve gfTestSite 8001 3
exit 0
