#!/usr/bin/env python3
"""Mede o custo do libVLC numa captura: CPU (utilizador+sistema), bytes lidos (rchar do /proc) e tamanho do WAV. Uso: vlcrun.py <entrada> <saida.wav> <mono|nativo> [inicio_s] [duracao_s]"""
import subprocess, sys, os, time, resource
src, out, mode = sys.argv[1:4]
st = sys.argv[4] if len(sys.argv) > 4 else "0"; du = sys.argv[5] if len(sys.argv) > 5 else "120"
ch = "channels=1," if mode == "mono" else ""
cmd = ["cvlc", "-I", "dummy", "--no-video", "--no-spu", "--no-lua", "--no-osd", "--play-and-exit", src, "--start-time=" + st, "--stop-time=%s" % (float(st) + float(du)),
       "--sout", "#transcode{acodec=s16l,%ssamplerate=16000}:std{access=file,mux=wav,dst=%s}" % (ch, os.path.abspath(out)), "vlc://quit"]
t0 = time.time()
p = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
rchar = 0
while p.poll() is None:
    try:
        for ln in open("/proc/%d/io" % p.pid):
            if ln.startswith("rchar:"):
                rchar = max(rchar, int(ln.split()[1]))
    except Exception:
        pass
    time.sleep(0.02)
r = resource.getrusage(resource.RUSAGE_CHILDREN)
print("VLCRUN modo=%s cpu_s=%.3f (utilizador %.3f + sistema %.3f) parede_s=%.2f bytes_lidos=%d wav_bytes=%d" % (mode, r.ru_utime + r.ru_stime, r.ru_utime, r.ru_stime, time.time() - t0, rchar, os.path.getsize(out) if os.path.exists(out) else -1))
