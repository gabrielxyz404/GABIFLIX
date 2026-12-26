#!/bin/bash
# Vídeo de 5 min com capítulo «Abertura» (5-60 s), legenda cuja conversa acaba aos 4:00 mas com uma linha de quem a fez aos 4:52, e a imagem do episódio.
# Uso: media-proximo.sh PASTA   (cria ok.mp4, film.srt e thumb.jpg para tools/player/episodios.py)
set -eu
D=$1; mkdir -p "$D"; cd "$D"
printf ';FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=0\nEND=5000\ntitle=Início\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=5000\nEND=60000\ntitle=Abertura\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=60000\nEND=300000\ntitle=Episódio\n' > cap.txt
ffmpeg -loglevel error -y -f lavfi -i "color=c=0x24384a:size=1280x720:rate=24,noise=alls=12:allf=t" -f lavfi -i "sine=frequency=440:sample_rate=48000" -i cap.txt -map 0:v -map 1:a -map_metadata 2 -t 300 \
  -c:v libx264 -preset veryfast -pix_fmt yuv420p -b:v 900k -g 24 -c:a aac -f matroska -reserve_index_space 200k ok.mp4   # Matroska com nome .mp4: é onde a TV lê os capítulos
ffmpeg -loglevel error -y -f lavfi -i "gradients=s=780x438:c0=0xc2703d:c1=0x2b1d3a:duration=1" -frames:v 1 thumb.jpg
python3 - <<'P'
def t(s): return '%02d:%02d:%02d,000' % (s // 3600, s // 60 % 60, s % 60)
f = ['Não sei se ele vem hoje.', 'Fica aqui, já volto.', 'Quem é que te disse isso?', 'Temos de falar com a tua irmã.', 'Está bem, vamos embora.']
l = [(s, s + 2, f[i % 5]) for i, s in enumerate(range(62, 239, 3))] + [(292, 296, 'Legendas: equipa de prova\nwww.exemplo.com')]
open('film.srt', 'w', encoding='utf-8').write(''.join('%d\n%s --> %s\n%s\n\n' % (i + 1, t(a), t(b), x) for i, (a, b, x) in enumerate(l)))
P
ls -l
