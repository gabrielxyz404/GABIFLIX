package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Legendas v5 / F2: o fluxo completo "consenso + arbitragem" sobre janelas de áudio INJETADAS (sem Android: a bancada, o Replay e o app usam este mesmo código).
 * 1) Consenso por tempos entre todas as legendas (a ativa, as outras PT e as de referência); 2) por cada grupo com pelo menos uma PT, a máscara do pivô; 3) janelas perto da
 * posição (3), arbitragem; NEED_MORE pede 2 janelas longe de cada vez até maxRegions; 4) APPLY escolhe a PT do grupo vencedor (a ativa se está nele) e compõe a transformação
 * (PT -> pivô -> ficheiro) com refino robusto e o refino por inícios de fala do v4. Sem grupo (sem falas suficientes) devolve noGroup: quem chama usa o caminho v4.
 */
public final class V5Flow {
    private V5Flow() {}

    public interface Grab { Window get(long startMs, long lenMs) throws Exception; }

    public static final class SubIn {
        public final String id;
        public final Cue[] cues;
        /** true = legenda PT que se pode aplicar; false = só referência (outro idioma) */
        public final boolean pt;
        public final int variant;
        public SubIn(String id, Cue[] cues, boolean pt, int variant) { this.id = id; this.cues = cues; this.pt = pt; this.variant = variant; }
    }

    public static final class Out {
        public Decision dec = new Decision();
        public Arbiter.Verdict verdict;
        public Consensus.Groups groups;
        /** índice (em subs) da legenda a mostrar; -1 = nenhuma */
        public int chosen = -1;
        public boolean noGroup;
        public int windows, regions, rounds;
        public long audioMs, consensusNs, arbiterNs;
        public String note = "";
        /** a transformação aplicada (tempo da legenda escolhida -> tempo do ficheiro); null se OK/recusada (para guardar e desfazer) */
        public Consensus.Xform xform;
    }

    static final class GroupInfo { int g; Cue[] mask; boolean hasPt; ArrayList<Arbiter.Obs> obs = new ArrayList<>(); }

    public static Out run(SubIn[] subs, int act, long durMs, long posMs, long lenMs, Grab grab, AudioAligner.Params AP, Arbiter.Params AB, Consensus.Params CP, long nowMs) throws Exception {
        Out o = new Out();
        Consensus.Track[] tr = new Consensus.Track[subs.length];
        for (int i = 0; i < subs.length; i++) tr[i] = Consensus.track(subs[i].id, subs[i].cues);
        long t0 = System.nanoTime();
        Consensus.Groups G = Consensus.cluster(tr, CP);
        o.consensusNs = System.nanoTime() - t0;
        o.groups = G;
        if (G.group[act] < 0) { o.noGroup = true; o.note = "a legenda ativa tem poucas falas para o consenso"; o.dec.kind = Decision.REFUSED; return o; }
        GroupInfo[] gi = new GroupInfo[G.nGroups];
        for (int g = 0; g < G.nGroups; g++) {
            gi[g] = new GroupInfo();
            gi[g].g = g;
            gi[g].mask = subs[G.root[g]].cues;
            for (int i : G.membersOf(g)) if (subs[i].pt) gi[g].hasPt = true;
        }
        double[] curK = new double[G.nGroups], curD = new double[G.nGroups];
        java.util.Arrays.fill(curK, Double.NaN);
        java.util.Arrays.fill(curD, Double.NaN);
        int ga = G.group[act];
        {
            Consensus.Xform T = G.toRoot[act].t;
            double mid = (tr[act].first() + tr[act].lastStart()) / 2.0;
            double kT = T.scaleAt(mid), dT = T.offsetAt(mid);
            curK[ga] = 1.0 / kT;
            curD[ga] = -dT / kT;
        }
        ArrayList<Window> heard = new ArrayList<>();
        ArrayList<Long> starts = new ArrayList<>();
        long[][] plan = AudioSyncSession.planNear(subs[act].cues, durMs, 3, lenMs, posMs, 300_000);
        Arbiter.Verdict v = null;
        int maxWins = AB.maxRegions;
        while (true) {
            int added = 0;
            for (long[] p : plan) {
                if (heard.size() >= maxWins) break;
                Window w = grab.get(p[0], p[1]);
                if (w == null) continue;
                heard.add(w);
                starts.add(w.startMs);
                added++;
                long ta = System.nanoTime();
                for (GroupInfo x : gi) {
                    if (!x.hasPt) continue;
                    Arbiter.Obs[] ob = Arbiter.observe(x.mask, new Window[]{w}, AP, AB);
                    for (Arbiter.Obs q : ob) { q.win = heard.size() - 1; x.obs.add(q); }
                }
                o.arbiterNs += System.nanoTime() - ta;
            }
            Arbiter.Obs[][] all = new Arbiter.Obs[G.nGroups][];
            long ta = System.nanoTime();
            for (GroupInfo x : gi) {
                if (!x.hasPt) { all[x.g] = new Arbiter.Obs[0]; continue; }
                Arbiter.regionize(x.obs, AB);
                all[x.g] = x.obs.toArray(new Arbiter.Obs[0]);
            }
            v = Arbiter.decide(all, curK, curD, durMs, AB);
            o.arbiterNs += System.nanoTime() - ta;
            o.rounds++;
            if (v.state != Arbiter.NEED_MORE || added == 0 || heard.size() >= maxWins) break;
            // 2 janelas mais, longe das ouvidas, no sítio onde a melhor hipótese espera mais fala
            long[] have = new long[starts.size()];
            for (int i = 0; i < have.length; i++) have[i] = starts.get(i);
            Arbiter.Cand b = v.best;
            Cue[] m = b == null ? subs[G.root[ga]].cues : gi[b.g].mask;
            double bk = b == null ? 1.0 : b.k, bd = b == null ? 0.0 : b.deltaMs;
            plan = AudioSyncSession.planConfirm(m, bk, bd, durMs, 2, lenMs, have);
            if (plan.length == 0) break;
        }
        o.verdict = v;
        o.windows = heard.size();
        o.regions = v.regions;
        for (Window w : heard) o.audioMs += w.durationMs();
        Decision d = o.dec;
        d.note = v.describe();
        if (v.state == Arbiter.ALREADY_ALIGNED) {
            // a hipótese que ganhou é a do estado atual: nada se mexe (a legenda ativa fica)
            d.kind = Decision.OK;
            o.chosen = act;
            d.msg = "A legenda já está sincronizada.";
            return o;
        }
        if (v.state != Arbiter.APPLY) {
            d.kind = Decision.REFUSED;
            d.msg = v.state == Arbiter.SEGMENT_MISMATCH ? "A legenda parece ser de outra montagem do filme: não mexi." : "Sem confiança: o áudio não confirma esta legenda.";
            return o;
        }
        // APPLY: a PT a mostrar (a ativa se está no grupo vencedor; senão a melhor PT do grupo: PT-PT primeiro, depois a mais completa)
        Arbiter.Cand b = v.best;
        int pick = -1;
        if (G.group[act] == b.g && subs[act].pt) pick = act;
        else {
            for (int i : G.membersOf(b.g)) {
                if (!subs[i].pt) continue;
                if (pick < 0) { pick = i; continue; }
                boolean better = (subs[i].variant == 0 && subs[pick].variant != 0) || (subs[i].variant == subs[pick].variant && tr[i].n > tr[pick].n);
                if (better) pick = i;
            }
        }
        if (pick < 0) { d.kind = Decision.REFUSED; d.msg = "Sem legenda PT no grupo que o áudio confirma."; return o; }
        double dRef = Arbiter.refine(gi[b.g].mask, heard.toArray(new Window[0]), b.k, b.deltaMs, AP, AB);
        Consensus.Xform X = G.toRoot[pick].t.then(b.k, dRef);
        // refino por inícios de fala (como no v4): a legenda levada ao tempo do ficheiro; só quando vai ser mexida
        double corr = 0;
        if (AP.onsetRefine) {
            Cue[] mapped = new Cue[subs[pick].cues.length];
            for (int i = 0; i < mapped.length; i++) {
                Cue c = subs[pick].cues[i];
                mapped[i] = new Cue(X.mapMs(c.startMs), X.mapMs(c.endMs), c.chars, c.speech);
            }
            double[] on = AudioAligner.onsetCorr(mapped, heard.toArray(new Window[0]), 1.0, 0.0, AP);
            int n = (int) on[0];
            boolean ev = n >= AP.onsetMinN && on[2] >= AP.onsetMinContrast && Math.abs(on[1]) < AP.onsetMaxMs - 20 && on[3] >= Math.max(AP.onsetMinPeak, AP.onsetPeakFrac * n)
                    && on[3] >= AP.onsetPeakRatio * on[4] && on[5] >= AP.onsetMinWins && on[6] <= AP.onsetWinSpreadMs;
            if (ev) corr = Math.max(-AP.onsetClampMs, Math.min(AP.onsetClampMs, on[1] - AP.onsetLeadMs));
            d.note += String.format(Locale.ROOT, " | inícios n=%d med=%.0f corr=%.0f", n, on[1], corr);
        }
        if (corr != 0) {
            double[] oo = X.off.clone();
            for (int i = 0; i < oo.length; i++) oo[i] += corr;
            X = new Consensus.Xform(X.from, X.k, oo);
        }
        // a legenda ativa já fica a menos de noCorrTolMs do que a transformação diz em toda a sua extensão: não se mexe (o resíduo de ~250 ms de antecedência não justifica um salto)
        if (pick == act) {
            double dev = 0;
            Cue[] ac = subs[act].cues;
            for (int q = 0; q < 16 && ac.length > 0; q++) {
                long t = ac[(int) ((long) (ac.length - 1) * q / 15)].startMs;
                dev = Math.max(dev, Math.abs(X.map((double) t) - t));
            }
            if (dev <= AB.noCorrTolMs) {
                d.kind = Decision.OK;
                o.chosen = act;
                d.msg = "A legenda já está sincronizada.";
                d.note += String.format(Locale.ROOT, " | a correção calculada (%.0f ms no máximo) fica abaixo de %.0f ms: não mexo", dev, AB.noCorrTolMs);
                return o;
            }
        }
        o.chosen = pick;
        o.xform = X;
        d.kind = Decision.FIX;
        d.drift = Math.abs(X.k[0] - 1.0) > 1e-9;
        if (X.from.length == 1) {
            d.scale = X.k[0];
            d.offsetMs = X.off[0];
            double cue = (nowMs - d.offsetMs) / d.scale;
            double target = (d.scale - 1.0) * cue + d.offsetMs;
            target = Math.max(-600_000, Math.min(600_000, target));
            d.targetDelay = (int) (Math.round(target / 10.0) * 10);
        } else {
            Segment[] sg = new Segment[X.from.length];
            for (int i = 0; i < sg.length; i++) sg[i] = new Segment(X.from[i], X.k[i], X.off[i]);
            d.pieces = sg;
            d.scale = X.k[0];
            d.offsetMs = X.off[0];
        }
        d.note += (pick != act ? " | troca para " + subs[pick].id : "") + " | " + X.describe();
        return o;
    }
}
