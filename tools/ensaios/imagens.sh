# mede o formato e o peso das imagens que a app pede (só leitura)
q(){ curl -sL -m 20 -A "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130 Mobile Safari/537.36" -H "Accept: ${3:-image/avif,image/webp,image/apng,*/*;q=0.8}" -o /tmp/i -w '%{http_code} %{content_type} %{size_download} %{time_total}' "$2" > /tmp/r; echo "$1 | $(cat /tmp/r) | $(file -b /tmp/i | cut -c1-60 | tr '\n' ' ')$(identify -format '%wx%h' /tmp/i 2>/dev/null | head -c 20)"; }
{
J=https://images.justwatch.com
for id in 241051944 303384842 349873010; do
 for p in s166 s276 s332 s592 s718; do q "jw poster $id $p" $J/poster/$id/$p/img; done
 for e in webp avif jpg; do q "jw poster $id s332 .$e" $J/poster/$id/s332/img.$e; q "jw poster $id s332/x.$e" $J/poster/$id/s332/x.$e; done
 q "jw poster $id s332 Accept jpg" $J/poster/$id/s332/img image/jpeg
done
for id in 201286037 349873036 120055812; do for p in s640 s960 s1440 s1920; do q "jw backdrop $id $p" $J/backdrop/$id/$p/img; for e in webp avif; do q "jw backdrop $id $p.$e" $J/backdrop/$id/$p/img.$e; done; done; done
M=https://images.metahub.space
for id in tt0099785 tt0095016 tt0816692; do for z in small medium large; do q "mh background $id $z" $M/background/$z/$id/img; q "mh poster $id $z" $M/poster/$z/$id/img; q "mh logo $id $z" $M/logo/$z/$id/img; done; q "mh background $id medium.webp" $M/background/medium/$id/img.webp; done
} > saida.txt
cat saida.txt
