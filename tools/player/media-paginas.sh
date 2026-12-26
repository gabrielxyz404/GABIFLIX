#!/bin/bash
# Filme de 5 min com as faixas de áudio e os nomes da fotografia do dono (2 russas, ucraniana, cazaque, inglesa, comentários) e legendas embutidas pt-BR, pt-PT e inglesa.
# Uso: media-paginas.sh PASTA   (cria paginas.mkv e film.srt)
set -eu
D=$1; mkdir -p "$D"; cd "$D"
python3 - <<'P'
def t(s): return '%02d:%02d:%02d,000' % (s // 3600, s // 60 % 60, s % 60)
for f, x in (('br.srt', 'Fala do Brasil'), ('pt.srt', 'Fala de Portugal'), ('en.srt', 'English line'), ('film.srt', 'Não sei se ele vem hoje. Está bem, vamos embora. Quem é que te disse isso? Fala')):
    open(f, 'w', encoding='utf-8').write(''.join('%d\n%s --> %s\n%s %d\n\n' % (i + 1, t(a), t(a + 3), x, i + 1) for i, a in enumerate(range(2, 290, 4))))
P
A=""; M=""; T=""
i=0
while IFS='|' read -r l n; do
  A="$A -f lavfi -i sine=frequency=$((300 + i * 90)):sample_rate=48000"; M="$M -map $((i + 1)):a"
  T="$T -metadata:s:a:$i language=$l"; [ -n "$n" ] && T="$T -metadata:s:a:$i title=$(echo "$n" | tr ' ' '~')"
  i=$((i + 1))
done <<'L'
rus|Dub, СинеЛаб СаундМикс
rus|А. Гаврилов
ukr|Dub, LeDoyen
kaz|Dub, Cinema Tone Production
eng|
eng|Commentary by Writers Alex Kurtzman and Jeff Pinkner, Producers Matt Tolmach and Avi Arad
L
# os espaços dos nomes viajam como ~ e voltam ao sítio aqui
ARGS=(); for x in $T; do ARGS+=("${x//\~/ }"); done
ffmpeg -loglevel error -y -f lavfi -i "color=c=0x24384a:size=1280x720:rate=24,noise=alls=12:allf=t" $A -i br.srt -i pt.srt -i en.srt -map 0:v $M -map 7:s -map 8:s -map 9:s "${ARGS[@]}" \
  -metadata:s:s:0 language=por -metadata:s:s:0 "title=Brazilian" -metadata:s:s:1 language=por -metadata:s:s:1 "title=Portugal SDH" -metadata:s:s:2 language=eng -disposition:a:0 0 -disposition:a:4 default \
  -t 300 -c:v libx264 -preset veryfast -pix_fmt yuv420p -b:v 900k -g 24 -c:a aac -b:a 64k -ac 2 -c:s srt -reserve_index_space 200k paginas.mkv
command -v ffprobe >/dev/null && ffprobe -v error -show_entries stream=index,codec_type:stream_tags=language,title -of csv=p=0 paginas.mkv
true
