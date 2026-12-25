# qualidade do WebP e do AVIF face ao JPEG que a app pede hoje (só leitura): SSIM 1 = igual; >0,95 não se nota ao olho nu
J=https://images.justwatch.com; mkdir -p am
for f in poster/241051944/s332 poster/303384842/s332 poster/349873010/s332 poster/319976706/s332 backdrop/201286037/s1440 backdrop/349873036/s1440 backdrop/120055812/s1440 backdrop/31997013/s1440; do
 for e in jpg webp avif; do curl -sL -m 20 -o am/i.$e $J/$f/img.$e; ffmpeg -loglevel error -y -i am/i.$e am/$e.png; done
 for e in webp avif; do echo "$f $e $(stat -c%s am/i.jpg)->$(stat -c%s am/i.$e) $(ffmpeg -i am/$e.png -i am/jpg.png -lavfi '[0]format=yuv420p[a];[1]format=yuv420p[b];[a][b]ssim' -f null - 2>&1 | grep -o 'Y:[0-9.]*\|All:[0-9.]*' | tr '\n' ' ')"; done
done > saida.txt
cat saida.txt
