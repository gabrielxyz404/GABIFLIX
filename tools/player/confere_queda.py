#!/usr/bin/env python3
"""Mede a recuperação de uma queda a partir do registro do player (/tmp/frameplay-player.log) e do registro do servidor (queda.log).
Uso: confere_queda.py LOG_APP LOG_SERVIDOR NOME [--espera-recuperar]   Saída: linhas "chave=valor" e a última linha RESULTADO=recuperou|nao_recuperou|sem_falha."""
import re, sys
app, srv, nome = sys.argv[1], sys.argv[2], sys.argv[3]
fail_ep = None
for l in open(srv, errors='replace'):
    if 'FALHA' in l:
        fail_ep = float(l.split()[0]); break
samples = []   # (epoch, tempo ms)
rec = []
for l in open(app, errors='replace'):
    m = re.match(r'(\d+\.\d+) estado=(\d+) tempo=(-?\d+)', l)
    if m: samples.append((float(m.group(1)), int(m.group(3)))); continue
    if 'recuperação' in l or 'sono:' in l or 'vigia' in l or 'AVISO na tela' in l: rec.append(l.strip()[:220])
print('cenario=%s amostras=%d' % (nome, len(samples)))
if fail_ep is None or not samples:
    print('RESULTADO=sem_falha'); sys.exit(2)
# onde parou: primeira amostra depois da falha a partir da qual o tempo fica igual por >= 4 s
pre = [s for s in samples if s[0] < fail_ep]
stall_pos = None; stall_ep = None
i0 = next((i for i, s in enumerate(samples) if s[0] >= fail_ep), len(samples))
for i in range(i0, len(samples)):
    j = i
    while j < len(samples) and samples[j][1] == samples[i][1]: j += 1
    if j > i and samples[j - 1][0] - samples[i][0] >= 4 and samples[i][1] > 0:
        stall_pos, stall_ep = samples[i][1], samples[i][0]; break
if stall_pos is None:
    print('falha_em=%.1f mas o tempo nunca parou 4 s seguidos (o buffer do VLC aguentou ou já recuperou)' % fail_ep)
    stall_pos = max(s[1] for s in pre) if pre else 0; stall_ep = fail_ep
print('tempo_antes_da_falha_ms=%d' % (pre[-1][1] if pre else -1))
print('parou_em_ms=%d parou_no_epoch=%.1f (falha do servidor no epoch %.1f)' % (stall_pos, stall_ep, fail_ep))
after = [s for s in samples if s[0] > stall_ep + 1 and s[1] != stall_pos]
rec_s = next((s for s in samples if s[0] > stall_ep and s[1] > stall_pos + 1500), None)
final = samples[-1]
back = None
if rec_s:
    win = [s[1] for s in samples if rec_s[0] <= s[0] <= rec_s[0] + 6]   # depois de retomar: onde o tempo recomeçou (nunca mais atrás do que o ponto em que parou)
    back = stall_pos - min(win) if win else 0
    print('retomou_no_epoch=%.1f latencia_s=%.1f tempo_ao_retomar_ms=%d salto_para_tras_ms=%d' % (rec_s[0], rec_s[0] - stall_ep, rec_s[1], max(0, back)))
print('tempo_final_ms=%d (%.0f s depois de parar)' % (final[1], final[0] - stall_ep))
for r in rec[:40]: print('  ' + r)
ok = rec_s is not None and final[1] > stall_pos + 8000 and (back is None or back < 6000)
print('RESULTADO=' + ('recuperou' if ok else 'nao_recuperou'))
sys.exit(0 if ok else 1)
