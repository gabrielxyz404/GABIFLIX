#!/bin/bash
# Filmes de teste pequenos (640x360, ~1 Mbps, 5 min, 2 faixas de áudio AC3) com os nomes que o servidor de quedas (tools/player/queda.py) conhece.
set -e
D=${1:-/tmp/media}; mkdir -p $D; cd $D
python3 - <<'PY'
def ts(s): return "%02d:%02d:%02d,%03d" % (s // 3600, s // 60 % 60, s % 60, 0)
frases = ["Não, você não está entendendo isso, eu já disse que não vai dar.", "Então porque você está aqui? Eu estou com muito medo, tá bem?",
          "Obrigado, mas isso não é tudo, ele também tem uma filha.", "Nós já fomos até lá, meu amigo, e foi muito bem, sim.",
          "Ela vai ficar aqui, minha casa é dela também, pra mim tudo bem.", "Isso são coisas que você tem que saber, porque nós não temos tempo."]
out = []
for i in range(60):
    a = i * 5
    out.append("%d\n%s --> %s\n%s\n" % (i + 1, ts(a), ts(a + 4), frases[i % len(frases)]))
open("film.srt", "w", encoding="utf-8").write("\n".join(out))
PY
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=640x360:rate=24 -f lavfi -i sine=frequency=440:sample_rate=48000 -f lavfi -i sine=frequency=880:sample_rate=48000 \
  -t 300 -map 0:v -map 1:a -map 2:a -c:v libx264 -preset ultrafast -b:v 1M -maxrate 1M -bufsize 2M -g 48 -pix_fmt yuv420p -c:a ac3 -ac 2 -b:a 128k \
  -metadata:s:a:0 title="Original" -metadata:s:a:1 title="Dublado" -movflags +faststart ok.mp4
for n in pendura corta queda; do ln -f ok.mp4 $n.mp4; done
# arquivo cortado: o cabeçalho (faststart) diz 5 min, mas só há ~6 MB de dados (~45 s): o libVLC chega ao fim dos dados e diz "terminou"
head -c 6000000 ok.mp4 > trunca.mp4
ls -la
