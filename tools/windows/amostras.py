"""Vídeos de prova do leitor (só dados gerados): 4K HEVC 10 bits HDR10 com AC3, E-AC3, DTS e TrueHD, legendas SRT e ASS; AV1; e uma legenda externa."""
import os, subprocess, sys
import imageio_ffmpeg
FF = imageio_ffmpeg.get_ffmpeg_exe()
os.chdir(sys.argv[1])

def ts(ms, sep=','):
    h, r = divmod(ms, 3600000); m, r = divmod(r, 60000); s, ms = divmod(r, 1000)
    return "%02d:%02d:%02d%s%03d" % (h, m, s, sep, ms)

open('leg.srt', 'w', encoding='utf-8').write(''.join("%d\n%s --> %s\nLegenda de prova %d (não é o filme)\n\n" % (i + 1, ts(i * 2000 + 100), ts(i * 2000 + 1900), i + 1) for i in range(30)))
open('leg.ass', 'w', encoding='utf-8').write("""[Script Info]
ScriptType: v4.00+
PlayResX: 1920
PlayResY: 1080

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, OutlineColour, BackColour, Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: D,Arial,72,&H0000FFFF,&H00000000,&H00000000,-1,0,1,3,1,8,40,40,60,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
""" + ''.join("Dialogue: 0,0:00:%02d.00,0:00:%02d.90,D,,0,0,0,,{\\i1}ASS amarelo no topo{\\i0} %d\n" % (i, i, i) for i in range(59)))

def run(*args, obrigatorio=True):
    r = subprocess.run([FF, '-hide_banner', '-loglevel', 'error', '-y', *args])
    if r.returncode and obrigatorio: sys.exit('ffmpeg falhou')
    return r.returncode == 0

run('-f', 'lavfi', '-i', 'testsrc2=size=3840x2160:rate=24:duration=20', '-f', 'lavfi', '-i', 'sine=frequency=440:duration=20', '-i', 'leg.srt', '-i', 'leg.ass',
    '-map', '0:v', '-map', '1:a', '-map', '1:a', '-map', '1:a', '-map', '1:a', '-map', '2:s', '-map', '3:s',
    '-c:v', 'libx265', '-preset', 'ultrafast', '-pix_fmt', 'yuv420p10le',
    '-x265-params', 'log-level=error:hdr10=1:repeat-headers=1:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,50):max-cll=1000,400',
    '-color_primaries', 'bt2020', '-color_trc', 'smpte2084', '-colorspace', 'bt2020nc',
    '-ac', '6', '-strict', '-2', '-ar', '48000',
    '-c:a:0', 'ac3', '-c:a:1', 'eac3', '-c:a:2', 'dca', '-c:a:3', 'truehd', '-c:s:0', 'srt', '-c:s:1', 'ass', '-shortest',
    '-metadata:s:a:0', 'language=por', '-metadata:s:a:1', 'language=eng', '-metadata:s:s:0', 'language=por', '-metadata:s:s:1', 'language=eng', 'hdr4k.mkv')
for cod in (['libsvtav1', '-preset', '12'], ['libaom-av1', '-cpu-used', '8']):
    if run('-f', 'lavfi', '-i', 'testsrc2=size=1920x1080:rate=24:duration=12', '-f', 'lavfi', '-i', 'sine=duration=12', '-c:v', *cod, '-pix_fmt', 'yuv420p10le', '-c:a', 'libopus', 'av1.mkv', obrigatorio=False):
        break
print(' '.join('%s=%.1fMB' % (f, os.path.getsize(f) / 1e6) for f in os.listdir('.')))
