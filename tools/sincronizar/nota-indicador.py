#!/usr/bin/env python3
"""Confere a nota breve "Legendas acertadas" (e a ausência de qualquer indicador durante a análise) no registo do player (Android logcat -v epoch ou registo do Mac).
Uso: nota-indicador.py <registo> <certa|desloc|info> [--nome N]
  certa : a legenda já está certa -> a nota NUNCA pode ter aparecido
  desloc: o motor mexeu na legenda -> a nota aparece UMA vez, <= 3 s depois da correção, nunca durante a análise, e some em <= 3,5 s
  info  : só descreve
Sai com 0 se tudo certo, 1 se falhou. Não lê nem escreve endereços nem chaves."""
import re, sys
f, modo = sys.argv[1], sys.argv[2]
nome = sys.argv[sys.argv.index("--nome") + 1] if "--nome" in sys.argv else modo
EP = re.compile(r"(?<![\d.])(\d{9,11}\.\d+)")
vis, esc, corr, ini, antigo, avisos = [], [], [], [], [], []
for l in open(f, errors="replace"):
    m = EP.search(l)
    if not m: continue
    t = float(m.group(1))
    if "AVISO na tela:" in l and re.search(r"acertad|Mudei para|ajustada|confirmada pelo|desviar|Não consegui confirmar", l) and "Legenda: atraso" not in l: avisos.append(t)
    if "nota Legendas acertadas: visível" in l: vis.append(t)
    elif "nota Legendas acertadas: escondida" in l: esc.append(t)
    elif re.search(r"AUDIOSYNC (aplicado|legenda trocada pelo áudio)", l): corr.append(t)
    elif "indicador a acertar legendas: visível" in l: antigo.append(t)
    elif "AUDIOSYNC começando" in l: ini.append(t)
ok, why = True, []
if modo == "certa":
    if vis or esc: ok = False; why.append("a nota apareceu numa legenda já certa (%d vezes)" % len(vis))
elif modo == "desloc":
    if len(vis) != 1: ok = False; why.append("esperava 1 aparição, houve %d" % len(vis))
    if not corr: ok = False; why.append("sem correção no registo")
    if vis and corr:
        d = vis[0] - corr[0]
        if d > 3.0: ok = False; why.append("nota %.1f s depois da correção (> 3 s)" % d)
        if d < -0.5: ok = False; why.append("nota %.1f s ANTES da correção (indicador durante a análise)" % -d)
    if vis and not esc: ok = False; why.append("a nota não desapareceu")
    if vis and esc:
        dur = min([e for e in esc if e >= vis[0]] or [0]) - vis[0]
        if not (2.0 <= dur <= 3.5): ok = False; why.append("duração %.1f s fora de 2,0-3,5 s" % dur)
if modo != "info" and avisos: ok = False; why.append("%d aviso(s) automático(s) antigo(s) na tela (só a nota é permitida)" % len(avisos))
d1 = ("%.1f" % (vis[0] - corr[0])) if vis and corr else "-"
du = ("%.1f" % (min([e for e in esc if e >= vis[0]] or [vis[0]]) - vis[0])) if vis else "-"
print("nota %s: modo=%s aparicoes=%d atraso_da_correcao_s=%s duracao_s=%s analises=%d correcoes=%d indicador_antigo_visivel=%d avisos_antigos=%d ok=%d %s" % (nome, modo, len(vis), d1, du, len(ini), len(corr), len(antigo), len(avisos), 1 if ok else 0, "; ".join(why)))
sys.exit(0 if ok else 1)
