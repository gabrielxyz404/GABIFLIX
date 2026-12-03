"""Junta as rondas de fluidez.py (fluidez-antes-N.json, fluidez-depois-N.json): mediana por métrica e tabela antes/depois em Markdown.
Uso: python3 relatorio_fluidez.py <pasta> [chave-filtro...]"""
import json, glob, os, sys, statistics

def flat(d, p=""):
    o = {}
    for k, v in d.items():
        kk = f"{p}.{k}" if p else str(k)
        if isinstance(v, dict): o.update(flat(v, kk))
        elif isinstance(v, bool): continue
        elif isinstance(v, (int, float)): o[kk] = v
    return o

def load(folder, label):
    runs = [flat(json.load(open(f))) for f in sorted(glob.glob(os.path.join(folder, f"fluidez-{label}-*.json")))]
    keys = sorted({k for r in runs for k in r}); return {k: statistics.median([r[k] for r in runs if k in r]) for k in keys}, len(runs)

def main():
    folder = sys.argv[1]; filt = sys.argv[2:]
    a, na = load(folder, "antes"); b, nb = load(folder, "depois")
    print(f"# Fluidez da UI própria: antes x depois (mediana de {na} e {nb} rondas)\n")
    print("| métrica | antes | depois | variação |\n|---|---:|---:|---:|")
    for k in sorted(set(a) | set(b)):
        if filt and not any(f in k for f in filt): continue
        x, y = a.get(k), b.get(k)
        if x is None or y is None: print(f"| {k} | {x} | {y} | |"); continue
        ch = "" if x == 0 and y == 0 else ("novo" if x == 0 else f"{(y - x) / abs(x) * 100:+.0f}%")
        print(f"| {k} | {x:g} | {y:g} | {ch} |")

if __name__ == "__main__": main()
