#!/bin/bash
# Compila e corre os testes do download com nova tentativa (precisa de swiftc e python3; corre no macOS do CI)
set -euo pipefail
cd "$(dirname "$0")/../.."
OUT="${TMPDIR:-/tmp}/httpget-test"
swiftc Sources/HttpGet.swift tests/httpget/main.swift -o "$OUT"
python3 ../tools/player/flaky.py 11555 &
SP=$!
trap 'kill $SP 2>/dev/null || true' EXIT
for i in 1 2 3 4 5 6 7 8 9 10; do curl -s -o /dev/null http://127.0.0.1:11555/ok && break; sleep 0.5; done
"$OUT" http://127.0.0.1:11555
