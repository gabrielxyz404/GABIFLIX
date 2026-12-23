#!/bin/bash
# Compila e corre os testes do destino final dos links (precisa de swiftc e python3; corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
D=$(mktemp -d); head -c 100000 /dev/zero > "$D/f.mkv"
swiftc Sources/LinkCache.swift tests/linkcache/main.swift -o "$D/t"
S="$PWD/../tools/arranque-teste/server.py"; (cd "$D"; exec python3 "$S" "$D" 11600) & SP=$!
trap 'kill $SP 2>/dev/null || true' EXIT
for i in 1 2 3 4 5 6 7 8 9 10; do curl -s -o /dev/null http://127.0.0.1:11600/marca/x && break; sleep 0.5; done
"$D/t" http://127.0.0.1:11600
