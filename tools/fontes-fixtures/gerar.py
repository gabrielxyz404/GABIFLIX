#!/usr/bin/env python3
"""Gera fixtures.json: as ENTRADAS vêm de inputs.py e as SAÍDAS ESPERADAS vêm da implementação Java da TV (SourceItem.java), compilada à parte
(sem Android: só SourceItem, SourceHdr, SourceLangs e uma classe Stremio.Source mínima). Assim o JS (ui/js/fontes.js) é medido contra a TV.
Uso: python3 gerar.py <raiz do repositório>   (precisa de javac). Só para atualizar os casos; os testes só leem fixtures.json."""
import base64, json, os, subprocess, sys, tempfile
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import inputs

root = sys.argv[1] if len(sys.argv) > 1 else os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
tv = os.path.join(root, "android/app/src/main/java/io/github/gabrielxyz404/gabiflix/tv")
b64 = lambda s: base64.b64encode(s.encode()).decode() if s else "-"
unb = lambda s: "" if s == "-" else base64.b64decode(s).decode()
HARNESS = r'''package io.github.gabrielxyz404.gabiflix.tv;
import java.io.*; import java.nio.charset.StandardCharsets; import java.util.*;
public class Harness {
    static String d(String s) { return s.equals("-") ? "" : new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8); }
    static String e(String s) { return s == null || s.isEmpty() ? "-" : Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }
    public static void main(String[] a) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(a[0]), StandardCharsets.UTF_8));
        PrintStream o = new PrintStream(System.out, true, "UTF-8");
        Map<String, SourceItem> m = new LinkedHashMap<>(); String l;
        while ((l = r.readLine()) != null) {
            String[] p = l.split("\t", -1);
            if (p[0].equals("S")) {
                Stremio.Source s = new Stremio.Source(); s.addon = "A"; s.name = d(p[2]); s.title = d(p[3]); s.url = "http://x/" + p[1];
                SourceItem i = SourceItem.parse(s); m.put(p[1], i);
                o.println(String.join("\t", "S", p[1], e(i.service), String.valueOf(i.cached), e(i.quality), String.valueOf(i.qRank), String.valueOf(i.sizeGb), String.valueOf(i.pt),
                    e(i.hdrFmt), e(i.audio), String.valueOf(i.subsPt), e(i.type), e(i.kindLine()), e(i.metaLine()), e(i.stateLabel()), String.valueOf(i.sizeTier()), e(SourceItem.groupOf(i.qRank))));
            } else if (p[0].equals("B")) {
                List<SourceItem> list = new ArrayList<>(); if (!p[1].isEmpty()) for (String id : p[1].split(",")) list.add(m.get(id));
                SourceItem b = SourceItem.best(list);
                StringBuilder g = new StringBuilder();
                for (int rk : new int[]{4, 3, 2, 0}) {
                    List<SourceItem> gl = new ArrayList<>();
                    for (SourceItem it : list) if (SourceItem.groupRank(it.qRank) == rk) gl.add(it);
                    if (gl.isEmpty()) continue;
                    Collections.sort(gl, (x, y) -> SourceItem.compareBest(y, x));
                    StringBuilder ids = new StringBuilder();
                    for (SourceItem it : gl) { if (ids.length() > 0) ids.append(','); for (Map.Entry<String, SourceItem> en : m.entrySet()) if (en.getValue() == it) ids.append(en.getKey()); }
                    if (g.length() > 0) g.append(';'); g.append(SourceItem.groupOf(rk)).append(':').append(ids);
                }
                String bid = ""; for (Map.Entry<String, SourceItem> en : m.entrySet()) if (en.getValue() == b) bid = en.getKey();
                o.println("B\t" + p[1] + "\t" + (bid.isEmpty() ? "-" : bid) + "\t" + (g.length() == 0 ? "-" : g));
            } else if (p[0].equals("Z")) {
                o.println("Z\t" + p[1] + "\t" + e(SourceItem.sizeLabel(Double.parseDouble(p[1]))));
            }
        }
    }
}
'''
STUB = "package io.github.gabrielxyz404.gabiflix.tv;\nfinal class Stremio { static final class Source { String addon, name, title, url; boolean torrent; String hdrFmt, langs; } }\n"
tmp = tempfile.mkdtemp(); pk = os.path.join(tmp, "src/io/github/gabrielxyz404/gabiflix/tv"); os.makedirs(pk)
open(os.path.join(pk, "Harness.java"), "w").write(HARNESS); open(os.path.join(pk, "Stremio.java"), "w").write(STUB)
srcs = [os.path.join(pk, "Harness.java"), os.path.join(pk, "Stremio.java")] + [os.path.join(tv, f) for f in ("SourceItem.java", "SourceHdr.java", "SourceLangs.java")]
srcs.append(os.path.join(tv, "..", "SourceRes.java"))   # a regra do "4K ampliado" (sem Android)
subprocess.run(["javac", "-encoding", "UTF-8", "-d", os.path.join(tmp, "out")] + srcs, check=True)
lines = []
for id_, n, t in inputs.STREAMS: lines.append("\t".join(["S", id_, b64(n), b64(t)]))
for l in inputs.BEST: lines.append("\tB\t".replace("\t", "", 1) + "\t" + ",".join(l) if False else "B\t" + ",".join(l))
for z in inputs.SIZES: lines.append("Z\t" + repr(float(z)))
open(os.path.join(tmp, "in.txt"), "w", encoding="utf-8").write("\n".join(lines) + "\n")
out = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", os.path.join(tmp, "out"), "io.github.gabrielxyz404.gabiflix.tv.Harness", os.path.join(tmp, "in.txt")], check=True, capture_output=True, text=True, encoding="utf-8").stdout
streams, best, sizes = [], [], []
by = {i: (n, t) for i, n, t in inputs.STREAMS}
for l in out.splitlines():
    p = l.split("\t")
    if p[0] == "S":
        n, t = by[p[1]]
        streams.append({"id": p[1], "name": n, "title": t, "expect": {"service": unb(p[2]), "cached": p[3] == "true", "quality": unb(p[4]), "qRank": int(p[5]), "sizeGb": float(p[6]), "pt": p[7] == "true",
            "hdrFmt": unb(p[8]), "audio": unb(p[9]), "subsPt": p[10] == "true", "type": unb(p[11]), "kindLine": unb(p[12]), "metaLine": unb(p[13]), "stateLabel": unb(p[14]), "sizeTier": int(p[15]), "group": unb(p[16])}})
    elif p[0] == "B":
        ids = [x for x in p[1].split(",") if x]
        gr = [] if p[3] == "-" else [{"label": g.split(":")[0], "ids": g.split(":")[1].split(",")} for g in p[3].split(";")]
        best.append({"ids": ids, "best": None if p[2] == "-" else p[2], "groups": gr})
    elif p[0] == "Z":
        sizes.append([float(p[1]), unb(p[2])])
nst = len(inputs.SCENARIO_STAGES); st_best = best[-nst:]
scen = {"addons": {a: [{"id": i, "name": n, "title": t} for i, n, t in l] for a, l in inputs.SCENARIO.items()},
        "torrent": dict(zip(("id", "name", "title"), inputs.SCENARIO_TORRENT)),
        "stages": [{"addons": a, "best": b["best"], "groups": b["groups"]} for a, b in zip(inputs.SCENARIO_STAGES, st_best)]}
json.dump({"_": "gerado por gerar.py a partir de SourceItem.java (TV); não editar à mão", "streams": streams, "best": best, "sizeLabel": sizes, "scenario": scen}, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print(len(streams), "fontes,", len(best), "listas,", len(sizes), "tamanhos")
