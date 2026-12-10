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
        /** quantos termos de release a legenda tem em comum com o nome do ficheiro (relScore); só desempata a escolha da PT dentro do grupo */
        public final int rel;
        public SubIn(String id, Cue[] cues, boolean pt, int variant) { this(id, cues, pt, variant, 0); }
        public SubIn(String id, Cue[] cues, boolean pt, int variant, int rel) { this.id = id; this.cues = cues; this.pt = pt; this.variant = variant; this.rel = rel; }
    }

    public static final class Out {
        public Decision dec = new Decision();
        public Arbiter.Verdict verdict;
        public Consensus.Groups groups;
        /** índice (em subs) da legenda a mostrar; -1 = nenhuma */
        public int chosen = -1;
        public boolean noGroup;
        public int windows, regions, rounds;
        public long audioMs, consensusNs, arbiterNs, bytesEst, extraBytes;
        /** quantas janelas curtas extra se pediram e se o orçamento de bytes as limitou */
        public int extraWins;
        public boolean budgetStop;
        /** inícios de fala (VAD) contra os da legenda levada ao tempo final: n, mediana (ms), correção proposta (ms), se tem evidência (so para registo e para a regra do ALREADY_ALIGNED) */
        public int onN = -1;
        public double onMed = Double.NaN, onCorr = Double.NaN;
        public boolean onEv;
        /** só diagnóstico: por membro PT do grupo vencedor (que não o pivô), o que o árbitro diria se a máscara fosse a dele ("p<i>:ESTADO:total:k:delta:apoio:cob") */
        public String members = "";
        public String note = "";
        /** a transformação aplicada (tempo da legenda escolhida -> tempo do ficheiro); null se OK/recusada (para guardar e desfazer) */
        public Consensus.Xform xform;
        /** trocos: o veredicto da correção por troços (null = não correu: desligada ou o árbitro já decidiu) e as janelas curtas que pediu */
        public Trocos.Result trocos;
        public int trocosWins;
        /** CPU (ns) gasto no módulo de troços (sem o VAD) */
        public long trocosNs;
    }

    /** uma linha só com números (sem endereços nem nomes): estado, melhor e segunda hipótese, regiões, cobertura, grupos, janelas, bytes estimados */
    public static String summary(Out o) {
        if (o == null) return "";
        StringBuilder b = new StringBuilder("v5");
        if (o.noGroup) return b.append(" sem_grupo").toString();
        Arbiter.Verdict v = o.verdict;
        b.append(" estado=").append(v == null ? "?" : Arbiter.STATE[v.state]);
        if (o.groups != null) b.append(" grupos=").append(o.groups.nGroups);
        b.append(" janelas=").append(o.windows).append(" extra=").append(o.extraWins).append(" regioes=").append(o.regions);
        b.append(" bytes_est_mb=").append(o.bytesEst >> 20);
        if (v != null) {
            if (v.best != null && v.second != null) b.append(String.format(Locale.ROOT, " margem=%.1f", v.best.total - v.second.total));
            if (v.best != null) b.append(" melhor{").append(v.best.label()).append('}');
            if (v.second != null) b.append(" segunda{").append(v.second.label()).append('}');
        }
        return b.toString();
    }

    static final class GroupInfo { int g; Cue[] mask; boolean hasPt; ArrayList<Arbiter.Obs> obs = new ArrayList<>(); }

    public static Out run(SubIn[] subs, int act, long durMs, long posMs, long lenMs, Grab grab, AudioAligner.Params AP, Arbiter.Params AB, Consensus.Params CP, long nowMs) throws Exception {
        return run(subs, act, durMs, posMs, lenMs, grab, AP, AB, CP, nowMs, null);
    }

    /** @param TP parâmetros da correção por troços; null = desligada (o comportamento é o do v5 sem troços, bit a bit) */
    public static Out run(SubIn[] subs, int act, long durMs, long posMs, long lenMs, Grab grab, AudioAligner.Params AP, Arbiter.Params AB, Consensus.Params CP, long nowMs, Trocos.Params TP) throws Exception {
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
        // o consenso diz que o grupo é "inteiro": pelo menos 2 legendas e todas ligadas ao pivô por uma transformação de um só troço, sem parcialidade
        boolean[] whole = new boolean[G.nGroups];
        for (int g = 0; g < G.nGroups; g++) {
            int[] mm = G.membersOf(g);
            boolean w = mm.length >= 2;
            for (int i : mm) if (i != G.root[g] && (G.toRoot[i] == null || G.toRoot[i].partial || G.toRoot[i].t.from.length != 1)) w = false;
            whole[g] = w;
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
        ArrayList<Integer> blk = new ArrayList<>();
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
                o.bytesEst += (long) (w.durationMs() / 1000.0 * AB.bytesPerSec);
                heard.add(w);
                blk.add(0);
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
            v = Arbiter.decide(all, curK, curD, durMs, AB, whole);
            o.arbiterNs += System.nanoTime() - ta;
            o.rounds++;
            if (v.state != Arbiter.NEED_MORE || added == 0 || heard.size() >= maxWins) break;
            Arbiter.Cand b = v.best;
            Cue[] m = b == null ? subs[G.root[ga]].cues : gi[b.g].mask;
            double bk = b == null ? 1.0 : b.k, bd = b == null ? 0.0 : b.deltaMs;
            if (AB.extraLenMs > 0 && AB.extraWins > 0) break;   // as janelas curtas entram a seguir (fase extra)
            // 2 janelas mais, longe das ouvidas, no sítio onde a melhor hipótese espera mais fala (F2: janelas longas)
            long[] have = new long[starts.size()];
            for (int i = 0; i < have.length; i++) have[i] = starts.get(i);
            plan = AudioSyncSession.planConfirm(m, bk, bd, durMs, 2, lenMs, have);
            if (plan.length == 0) break;
        }
        if (v.state == Arbiter.NEED_MORE && AB.extraLenMs > 0 && AB.extraWins > 0 && heard.size() < AB.maxRegions + AB.extraWins) {
            // F3: janelas curtas (8-15 s) longe das já ouvidas, nas zonas com fala (segundo a melhor hipótese): perto de 20 %, 50 % e 80 % do filme, depois mais; decide-se a cada janela
            AudioAligner.Params shortAp = AP;
            int bms = (int) (AB.extraLenMs / AB.frameMs - 5) * AB.frameMs;
            Arbiter.Cand b0 = v.best;
            int extra = 0;
            long extraBytes = 0;
            int fi = 0, triedThirds = 0;
            while (true) {
                if (extra >= AB.extraWins || v.state != Arbiter.NEED_MORE) break;
                double f;
                int want = v.missingThirds & ~triedThirds;
                if (want != 0) {
                    int t = Integer.numberOfTrailingZeros(want);
                    triedThirds |= 1 << t;
                    f = (2 * t + 1) / 6.0;
                } else if (fi < AB.extraFracs.length) f = AB.extraFracs[fi++];
                else break;
                if (AB.byteBudget > 0 && AB.bytesPerSec > 0 && extraBytes + AB.extraLenMs / 1000.0 * AB.bytesPerSec > AB.byteBudget) { o.budgetStop = true; break; }
                Cue[] m = b0 == null ? subs[G.root[ga]].cues : gi[b0.g].mask;
                double bk = b0 == null ? 1.0 : b0.k, bd = b0 == null ? 0.0 : b0.deltaMs;
                long st = planSpread(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.regionGapMs);
                if (st < 0) continue;
                Window w = grab.get(st, AB.extraLenMs);
                if (w == null) continue;
                heard.add(w);
                blk.add(bms);
                starts.add(w.startMs);
                extra++;
                extraBytes += (long) (w.durationMs() / 1000.0 * AB.bytesPerSec);
                long ta = System.nanoTime();
                for (GroupInfo x : gi) {
                    if (!x.hasPt) continue;
                    Arbiter.Obs[] ob = Arbiter.observe(x.mask, new Window[]{w}, shortAp, AB, bms);
                    for (Arbiter.Obs q : ob) { q.win = heard.size() - 1; x.obs.add(q); }
                }
                Arbiter.Obs[][] all = new Arbiter.Obs[G.nGroups][];
                for (GroupInfo x : gi) {
                    if (!x.hasPt) { all[x.g] = new Arbiter.Obs[0]; continue; }
                    Arbiter.regionize(x.obs, AB);
                    all[x.g] = x.obs.toArray(new Arbiter.Obs[0]);
                }
                v = Arbiter.decide(all, curK, curD, durMs, AB, whole);
                o.arbiterNs += System.nanoTime() - ta;
                o.rounds++;
            }
            o.extraWins = extra;
            o.extraBytes = extraBytes;
        }
        o.verdict = v;
        // os outros membros PT do grupo da melhor hipótese, cada um com a SUA máscara (um corte do pivô não é um corte dos outros): só se avaliam quando o veredicto do pivô não é APPLY/ALREADY
        ArrayList<Member> mem = new ArrayList<>();
        if ((v.state != Arbiter.APPLY && v.state != Arbiter.ALREADY_ALIGNED) && v.best != null) {
            for (int i : G.membersOf(v.best.g)) {
                if (!subs[i].pt || i == G.root[v.best.g]) continue;
                ArrayList<Arbiter.Obs> ob = new ArrayList<>();
                for (int wi = 0; wi < heard.size(); wi++) {
                    Arbiter.Obs[] q = blk.get(wi) == 0 ? Arbiter.observe(subs[i].cues, new Window[]{heard.get(wi)}, AP, AB) : Arbiter.observe(subs[i].cues, new Window[]{heard.get(wi)}, AP, AB, blk.get(wi));
                    for (Arbiter.Obs x : q) { x.win = wi; ob.add(x); }
                }
                Arbiter.regionize(ob, AB);
                Member m = new Member();
                m.i = i;
                m.v = Arbiter.decide(new Arbiter.Obs[][]{ob.toArray(new Arbiter.Obs[0])}, new double[]{1.0}, new double[]{0.0}, durMs, AB, new boolean[]{whole[v.best.g]});
                mem.add(m);
            }
        }
        o.windows = heard.size();
        o.regions = v.regions;
        for (Window w : heard) o.audioMs += w.durationMs();
        o.bytesEst = (long) (o.audioMs / 1000.0 * AB.bytesPerSec);
        Decision d = o.dec;
        d.note = v.describe();
        // o refino fino (Huber e inícios de fala) só usa as janelas longas: as curtas servem para provar, não para medir ao milissegundo
        ArrayList<Window> longW = new ArrayList<>();
        for (Window w : heard) if (w.durationMs() >= AB.refineMinMs) longW.add(w);
        if (longW.isEmpty()) longW.addAll(heard);
        Window[] hw = longW.toArray(new Window[0]);
        if (v.state == Arbiter.ALREADY_ALIGNED) {
            // a hipótese que ganhou é a do estado atual: NÃO há refino nenhum (uma legenda já certa nunca leva um empurrão). Os inícios só se medem para o registo
            o.chosen = act;
            if (AP.onsetRefine) {
                double[] on = AudioAligner.onsetCorr(subs[act].cues, hw, 1.0, 0.0, AP);
                int n = (int) on[0];
                boolean ev = onsetEvidence(AP, on, n);
                double corr = Math.max(-AP.onsetClampMs, Math.min(AP.onsetClampMs, on[1] - AB.leadMs));
                o.onN = n; o.onMed = on[1]; o.onCorr = corr; o.onEv = ev;
                d.note += String.format(Locale.ROOT, " | inícios n=%d med=%.0f corr=%.0f ev=%b (só registo)", n, on[1], corr, ev);
            }
            d.kind = Decision.OK;
            d.msg = "A legenda já está sincronizada.";
            return o;
        }
        if (v.state != Arbiter.APPLY) {
            // outro membro do grupo que o árbitro aceite com a sua máscara, "sem cortes", de Z alto e a concordar com o referencial do grupo
            if (AB.memberRetry && !mem.isEmpty()) {
                Member sel = chooseMember(mem, subs, G, v, durMs, AB, o);
                if (sel != null) {
                    d.note += String.format(Locale.ROOT, " | membro %s aceite com a sua máscara: %s", subs[sel.i].id, sel.v.describe());
                    return finish(o, subs, act, sel.i, Consensus.Xform.affine(1.0, 0.0), subs[sel.i].cues, sel.v.best, sel.v.state == Arbiter.ALREADY_ALIGNED, hw, AP, AB, nowMs);
                }
            }
            if (TP != null) {
                Out t = tryTrocos(o, subs, act, G, tr, gi, heard, blk, starts, v, curK, curD, grab, AP, AB, CP, TP, durMs, nowMs);
                if (t != null) return t;
            }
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
                boolean better = subs[i].rel != subs[pick].rel ? subs[i].rel > subs[pick].rel
                        : (subs[i].variant == 0 && subs[pick].variant != 0) || (subs[i].variant == subs[pick].variant && tr[i].n > tr[pick].n);
                if (better) pick = i;
            }
        }
        if (pick < 0) { d.kind = Decision.REFUSED; d.msg = "Sem legenda PT no grupo que o áudio confirma."; return o; }
        d.note += (pick != act ? " | troca para " + subs[pick].id : "");
        return finish(o, subs, act, pick, G.toRoot[pick].t, gi[b.g].mask, b, false, hw, AP, AB, nowMs);
    }

    /** o estado partilhado da correção por troços: as janelas ouvidas (que crescem), as observações por grupo e o contador de janelas extra pedidas */
    static final class TCtx {
        Out o; Grab grab; AudioAligner.Params AP; Arbiter.Params AB; Trocos.Params TP; GroupInfo[] gi;
        ArrayList<Window> heard; ArrayList<Integer> blk; ArrayList<Long> starts;
        long durMs; int extra;
        long len() { return AB.extraLenMs > 0 ? AB.extraLenMs : 20_000; }
        int bms(long len) { return (int) (len / AB.frameMs - 5) * AB.frameMs; }
        /** ouve uma janela e põe as suas observações em todos os grupos com PT; devolve null se não veio */
        Window add(long st, long len) throws Exception {
            Window w = grab.get(st, len);
            if (w == null) return null;
            heard.add(w);
            blk.add(bms(len));
            starts.add(w.startMs);
            extra++;
            o.extraBytes += (long) (w.durationMs() / 1000.0 * AB.bytesPerSec);
            for (GroupInfo x : gi) {
                if (!x.hasPt) continue;
                Arbiter.Obs[] ob = Arbiter.observe(x.mask, new Window[]{w}, AP, AB, bms(len));
                for (Arbiter.Obs q : ob) { q.win = heard.size() - 1; x.obs.add(q); }
            }
            return w;
        }
    }

    /** avalia os cortes dados no grupo g, pedindo janelas curtas extra enquanto o módulo disser NEED_MORE (no máximo TP.extraWins no total) */
    static Trocos.Result evalLoop(TCtx t, int g, ArrayList<Trocos.Cut> cuts, double[] kSet, double ck, double cd) throws Exception {
        Trocos.Result r;
        while (true) {
            Arbiter.regionize(t.gi[g].obs, t.AB);
            r = Trocos.evaluate(t.gi[g].obs.toArray(new Arbiter.Obs[0]), g, t.gi[g].mask, cuts, kSet, ck, cd, t.durMs, t.AB, t.TP);
            if (r.state != Trocos.NEED_MORE || t.extra >= t.TP.extraWins) break;
            boolean got = false;
            for (double[] nd : Trocos.needFor(r, t.durMs, t.TP)) {
                long st = planSpread(t.gi[g].mask, nd[2], nd[1], t.durMs, nd[0], t.len(), t.heard, t.AB.regionGapMs, nd[5]);
                if (st < 0) continue;
                if (t.add(st, t.len()) != null) { got = true; break; }
            }
            if (!got) break;
        }
        return r;
    }

    /**
     * Correção por troços (só depois de o árbitro e a troca de membro não terem aplicado). Devolve o se aplicou (FIX por partes), null se não (o chamador recusa como antes).
     * Modo A: cortes propostos pelo consenso. Modo B (TP.modeB): cortes só pelo áudio (DP sobre as regiões), localizados por busca binária com sondas curtas.
     */
    static Out tryTrocos(Out o, SubIn[] subs, int act, Consensus.Groups G, Consensus.Track[] tr, GroupInfo[] gi, ArrayList<Window> heard, ArrayList<Integer> blk, ArrayList<Long> starts,
                         Arbiter.Verdict v, double[] curK, double[] curD, Grab grab, AudioAligner.Params AP, Arbiter.Params AB, Consensus.Params CP, Trocos.Params TP, long durMs, long nowMs) throws Exception {
        ArrayList<Integer> gs = new ArrayList<>();
        if (v.best != null && gi[v.best.g].hasPt) gs.add(v.best.g);
        int ga = G.group[act];
        if (ga >= 0 && gi[ga].hasPt && !gs.contains(ga)) gs.add(ga);
        long tn0 = System.nanoTime();
        TCtx t = new TCtx();
        t.o = o; t.grab = grab; t.AP = AP; t.AB = AB; t.TP = TP; t.gi = gi; t.heard = heard; t.blk = blk; t.starts = starts; t.durMs = durMs;
        Trocos.Result bestR = null;
        for (int g : gs) {
            ArrayList<Double> ks = new ArrayList<>();
            if (v.best != null && v.best.g == g) ks.add(v.best.k);
            if (v.second != null && v.second.g == g && !ks.contains(v.second.k)) ks.add(v.second.k);
            if (g < curK.length && !Double.isNaN(curK[g]) && !ks.contains(curK[g])) ks.add(curK[g]);
            if (!ks.contains(1.0)) ks.add(1.0);
            double[] kSet = new double[ks.size()];
            for (int i = 0; i < kSet.length; i++) kSet[i] = ks.get(i);
            double ck = g < curK.length ? curK[g] : Double.NaN, cd = g < curD.length ? curD[g] : Double.NaN;
            ArrayList<Trocos.Cut> cuts = Trocos.consensusCuts(tr, G, g, CP, TP);
            Trocos.Result r = evalLoop(t, g, cuts, kSet, ck, cd);
            bestR = better(bestR, r);
            if (r.state != Trocos.APPLY && TP.modeB) {
                Arbiter.regionize(gi[g].obs, AB);
                ArrayList<Trocos.AudioCand> cands = Trocos.audioCandidates(gi[g].obs.toArray(new Arbiter.Obs[0]), kSet, AB, TP);
                int tried = 0;
                for (Trocos.AudioCand ac : cands) {
                    if (ac.cuts <= 0 || tried >= 2) continue;
                    tried++;
                    ArrayList<Trocos.Cut> bc = new ArrayList<>();
                    boolean okLoc = true;
                    StringBuilder loc = new StringBuilder();
                    for (int j = 0; j < ac.cuts && okLoc; j++) {
                        double lo = ac.tA[j], hi = ac.tB[j], d1 = ac.d[j], d2 = ac.d[j + 1];
                        int pr = 0;
                        while (pr < TP.probes && hi - lo > TP.locMaxUncertMs && t.extra < TP.extraWins + 2 * TP.probes) {
                            double mid = (lo + hi) / 2;
                            long st = Math.max(0, Math.round(mid - TP.probeLenMs / 2.0)) / 10 * 10;
                            Window w = t.add(st, TP.probeLenMs);
                            pr++;
                            if (w == null) break;
                            Arbiter.Obs[] po = Arbiter.observe(gi[g].mask, new Window[]{w}, AP, AB, t.bms(TP.probeLenMs));
                            if (po.length == 0) break;
                            double s1 = Trocos.zAt(po[0], ac.k, d1, AB), s2 = Trocos.zAt(po[0], ac.k, d2, AB);
                            if (s1 - s2 >= TP.probeDecide) lo = st + w.durationMs();
                            else if (s2 - s1 >= TP.probeDecide) hi = st;
                            else break;
                        }
                        if (hi - lo > TP.locAcceptMs) { okLoc = false; loc.append(String.format(Locale.ROOT, "[corte %d: incerteza %.0f s > %.0f s: recusa]", j, (hi - lo) / 1000, TP.locAcceptMs / 1000)); break; }
                        double loP = (lo - d1) / ac.k, hiP = (hi - d2) / ac.k;
                        if (hiP < loP) { double x = loP; loP = hiP; hiP = x; }
                        double at = Trocos.snapPositioned(gi[g].mask, loP - 1000, hiP + 1000, TP);
                        loc.append(String.format(Locale.ROOT, "[corte %d: incerteza %.0f s, tc %.0f s]", j, (hi - lo) / 1000, at / 1000));
                        Trocos.Cut c = new Trocos.Cut();
                        c.pb = at; c.pa = at; c.jumpS = -(d2 - d1); c.audioOnly = true; c.srcs = "a";
                        bc.add(c);
                    }
                    if (okLoc) {
                        // sonda fora da amostra de 1 bit: 1 janela NOVA no troço mais fraco; só d_fraco contra d_vizinho, exige ell(d_fraco) - ell(d_viz) >= oosNats
                        String oos = oosProbe(t, g, ac, bc, AP, AB, TP);
                        loc.append(' ').append(oos);
                        if (!oos.startsWith("[oos ok")) okLoc = false;
                    }
                    if (!okLoc) { if (bestR == null || bestR.state == Trocos.NONE) { bestR = r; } r.why += " | B: " + ac.note + " " + loc + " sem pausa >= " + (long) (TP.snapPauseMs / 1000) + " s;"; continue; }
                    Trocos.Result rb = evalLoop(t, g, bc, new double[]{ac.k}, ck, cd);
                    rb.why = "B " + ac.note + " " + loc + " | " + rb.why;
                    bestR = better(bestR, rb);
                    if (rb.state == Trocos.APPLY) break;
                }
            }
        }
        o.trocosNs = System.nanoTime() - tn0;
        o.trocosWins = t.extra;
        o.windows = heard.size();
        o.audioMs = 0;
        for (Window w : heard) o.audioMs += w.durationMs();
        o.bytesEst = (long) (o.audioMs / 1000.0 * AB.bytesPerSec);
        o.trocos = bestR;
        if (bestR == null || bestR.state != Trocos.APPLY) return null;
        Trocos.Result r = bestR;
        int g = r.g;
        // a PT a mostrar: a ativa se está no grupo; senão a melhor PT do grupo (como no APPLY)
        int pick = -1;
        if (G.group[act] == g && subs[act].pt) pick = act;
        else {
            for (int i : G.membersOf(g)) {
                if (!subs[i].pt) continue;
                if (pick < 0) { pick = i; continue; }
                boolean better = subs[i].rel != subs[pick].rel ? subs[i].rel > subs[pick].rel
                        : (subs[i].variant == 0 && subs[pick].variant != 0) || (subs[i].variant == subs[pick].variant && tr[i].n > tr[pick].n);
                if (better) pick = i;
            }
        }
        if (pick < 0 || G.toRoot[pick] == null || (G.toRoot[pick].partial && pick != G.root[g])) { r.state = Trocos.REJECT; r.why += " sem PT inteira no grupo;"; return null; }
        // refino por troço (Huber nas janelas do troço: as longas se as há, senão as que houver), só vale se somar pouco
        int J = r.d.length;
        double[] dd = r.d.clone();
        for (int j = 0; j < J; j++) {
            double lo = j == 0 ? -1e9 : r.k * r.cutPivot[j - 1] + r.d[j], hi = j == J - 1 ? 1e12 : r.k * r.cutPivot[j] + r.d[j];
            ArrayList<Window> lw = new ArrayList<>(), aw = new ArrayList<>();
            for (Window w : heard) {
                double c = w.startMs + w.durationMs() / 2.0;
                if (c < lo + 5000 || c > hi - 5000) continue;
                aw.add(w);
                if (w.durationMs() >= AB.refineMinMs) lw.add(w);
            }
            ArrayList<Window> use = lw.isEmpty() ? aw : lw;
            if (use.isEmpty()) continue;
            double dRef = Arbiter.refine(gi[g].mask, use.toArray(new Window[0]), r.k, r.d[j], AP, AB);
            if (Math.abs(dRef - r.d[j]) <= TP.refineMaxMs) dd[j] = dRef;
        }
        Consensus.Xform X = Trocos.compose(G.toRoot[pick].t, r.cutPivot, r.k, dd);
        Decision d = o.dec;
        o.chosen = pick;
        o.xform = X;
        d.kind = Decision.FIX;
        d.drift = false;
        Segment[] sg = new Segment[X.from.length];
        for (int i = 0; i < sg.length; i++) sg[i] = new Segment(X.from[i], X.k[i], X.off[i]);
        d.pieces = sg.length > 1 ? sg : null;
        d.scale = X.k[0];
        d.offsetMs = X.off[0];
        if (sg.length == 1) {
            double cue = (nowMs - d.offsetMs) / d.scale;
            double target = (d.scale - 1.0) * cue + d.offsetMs;
            target = Math.max(-600_000, Math.min(600_000, target));
            d.targetDelay = (int) (Math.round(target / 10.0) * 10);
        }
        d.note += " | TROCOS " + r.best + (pick != act ? " | troca para " + subs[pick].id : "") + " | " + X.describe();
        return o;
    }

    /** devolve "[oos ok ...]" ou "[oos recusa ...]" */
    static String oosProbe(TCtx t, int g, Trocos.AudioCand ac, ArrayList<Trocos.Cut> bc, AudioAligner.Params AP, Arbiter.Params AB, Trocos.Params TP) throws Exception {
        int J = ac.d.length;
        // fronteiras em tempo de ficheiro (meio do intervalo de incerteza de cada corte)
        double[] bound = new double[J + 1];
        bound[0] = 0; bound[J] = t.durMs;
        for (int j = 0; j < J - 1; j++) bound[j + 1] = (ac.tA[j] + ac.tB[j]) / 2;
        int w = 0;
        for (int j = 1; j < J; j++) {
            boolean weaker = ac.supportPerPiece[j] < ac.supportPerPiece[w] || (ac.supportPerPiece[j] == ac.supportPerPiece[w] && bound[j + 1] - bound[j] < bound[w + 1] - bound[w]);
            if (weaker) w = j;
        }
        int o2 = w > 0 ? w - 1 : w + 1;
        double margin = 20_000;
        double lo = bound[w] + (w > 0 ? margin + Math.abs(ac.tB[w - 1] - ac.tA[w - 1]) / 2 : 0), hi = bound[w + 1] - (w < J - 1 ? margin + Math.abs(ac.tB[w] - ac.tA[w]) / 2 : 0);
        if (hi - lo < TP.probeLenMs) return "[oos recusa: troço fraco sem espaço]";
        Cue[] mask = t.gi[g].mask;
        double bestScore = -1, bestSt = Double.NaN;
        for (int q = 1; q <= 9; q++) {
            double st = Math.floor((lo + (hi - lo - TP.probeLenMs) * (q - 1) / 8.0) / 10) * 10;
            boolean heardOverlap = false;
            for (Window h : t.heard) if (st < h.startMs + h.durationMs() && st + TP.probeLenMs > h.startMs) { heardOverlap = true; break; }
            if (heardOverlap) continue;
            double a = (st - ac.d[w]) / ac.k, b = (st + TP.probeLenMs - ac.d[w]) / ac.k;
            double speech = 0;
            for (Cue c : mask) if (c.speech && c.endMs > a && c.startMs < b) speech += Math.min(c.endMs, b) - Math.max(c.startMs, a);
            if (speech > bestScore) { bestScore = speech; bestSt = st; }
        }
        if (Double.isNaN(bestSt) || bestScore < 3000) return "[oos recusa: sem janela nova com fala]";
        Window win = t.add((long) bestSt, TP.probeLenMs);
        if (win == null) return "[oos recusa: janela não veio]";
        Arbiter.Obs[] po = Arbiter.observe(mask, new Window[]{win}, AP, AB, t.bms(TP.probeLenMs));
        if (po.length == 0) return "[oos recusa: janela sem observação]";
        double lw = Arbiter.llr(Trocos.zAt(po[0], ac.k, ac.d[w], AB), AB), lv = Arbiter.llr(Trocos.zAt(po[0], ac.k, ac.d[o2], AB), AB);
        String m = String.format(Locale.ROOT, "troço %d @%.0f s: ell(d)-ell(vizinho)=%.1f (>= %.1f)", w, bestSt / 1000, lw - lv, TP.oosNats);
        return lw - lv >= TP.oosNats ? "[oos ok " + m + "]" : "[oos recusa " + m + "]";
    }

    static Trocos.Result better(Trocos.Result a, Trocos.Result b) {
        if (a == null) return b;
        if (b.state == Trocos.APPLY && a.state != Trocos.APPLY) return b;
        if (a.state == Trocos.APPLY && b.state != Trocos.APPLY) return a;
        if (b.state != Trocos.NONE && a.state == Trocos.NONE) return b;
        return b.total > a.total && b.state != Trocos.NONE ? b : a;
    }

    static final class Member { int i; Arbiter.Verdict v; }

    /** o tempo da legenda cujo tempo no pivô é r (inversa por bisecção da transformação por partes, crescente) */
    static double invert(Consensus.Xform X, double r) {
        double lo = -1e7, hi = 2e8;
        for (int it = 0; it < 80; it++) {
            double mid = (lo + hi) / 2;
            if (X.map(mid) < r) lo = mid; else hi = mid;
        }
        return (lo + hi) / 2;
    }

    /** o maior desvio (ms) entre o que a hipótese (k, delta) da legenda m diz e o que diz a de j (os dois levados ao tempo do ficheiro por amostras da legenda m via pivô) */
    static double memberDev(SubIn[] subs, Consensus.Groups G, int m, Arbiter.Cand cm, int j, Arbiter.Cand cj) {
        double dev = 0;
        Cue[] ac = subs[m].cues;
        for (int q = 0; q < 16 && ac.length > 0; q++) {
            double t = ac[(int) ((long) (ac.length - 1) * q / 15)].startMs;
            double r = G.toRoot[m].t.map(t);
            double fm = cm.k * t + cm.deltaMs;
            double fj = cj.k * invert(G.toRoot[j].t, r) + cj.deltaMs;
            dev = Math.max(dev, Math.abs(fm - fj));
        }
        return dev;
    }

    /** a hipótese do pivô (k, delta no tempo do pivô) contra a do membro m */
    static double mainDev(SubIn[] subs, Consensus.Groups G, int m, Arbiter.Cand cm, Arbiter.Cand H) {
        double dev = 0;
        Cue[] ac = subs[m].cues;
        for (int q = 0; q < 16 && ac.length > 0; q++) {
            double t = ac[(int) ((long) (ac.length - 1) * q / 15)].startMs;
            double r = G.toRoot[m].t.map(t);
            dev = Math.max(dev, Math.abs((cm.k * t + cm.deltaMs) - (H.k * r + H.deltaMs)));
        }
        return dev;
    }

    /** o membro de maior Z entre os que o árbitro aceita (APPLY/ALREADY) com a sua máscara, com Z e cobertura fortes e a concordar com o referencial do grupo; null = nenhum serve */
    static String evid(Arbiter.Cand c) {
        StringBuilder b = new StringBuilder("[");
        if (c.eRegion != null) for (int r = 0; r < c.eRegion.length; r++) b.append(r > 0 ? "," : "").append(String.format(Locale.ROOT, "%.1f", c.eRegion[r]));
        return b.append("]").toString();
    }

    static Member chooseMember(ArrayList<Member> mem, SubIn[] subs, Consensus.Groups G, Arbiter.Verdict main, long durMs, Arbiter.Params AB, Out o) {
        ArrayList<Member> acc = new ArrayList<>();
        for (Member m : mem) if ((m.v.state == Arbiter.APPLY || m.v.state == Arbiter.ALREADY_ALIGNED) && m.v.best != null) acc.add(m);
        acc.sort((x, y) -> Double.compare(y.v.best.total, x.v.best.total));
        StringBuilder lg = new StringBuilder();
        Member sel = null;
        for (Member m : acc) {
            Arbiter.Cand c = m.v.best;
            boolean strong = c.total >= AB.memberMinZ && c.coverage >= AB.memberMinCov;
            int agree = 0, dis = 0;
            for (Member n : acc) {
                if (n == m) continue;
                if (memberDev(subs, G, m.i, c, n.i, n.v.best) <= AB.memberAgreeMs) agree++; else dis++;
            }
            double dMain = main.best == null ? 1e9 : mainDev(subs, G, m.i, c, main.best);
            boolean agrees = acc.size() > 1 ? (agree >= 2 && agree >= dis) || dMain <= AB.memberAgreeMs : dMain <= AB.memberAgreeMs;   // um só membro aceite: tem de concordar com a hipótese do pivô (sem exceção por cobertura fraca do pivô)
            lg.append(String.format(Locale.ROOT, "%s[Z=%.1f cob=%.2f forte=%b concordam=%d discordam=%d dPivo=%.0f eRegiao=%s regioes=%d] ", subs[m.i].id, c.total, c.coverage, strong, agree, dis, dMain, evid(c), m.v.regions));
            if (sel == null && strong && agrees) sel = m;
        }
        o.members = lg.toString();
        return sel;
    }

    /**
     * O fim do APPLY (e de um membro aceite): X0 = a hipótese sem refino; se a legenda ativa já fica a menos de noCorrTolMs dela, não se mexe e não há refino.
     * Senão o refino (Huber e inícios, só janelas longas) só vale se somar no máximo refineMaxMs à hipótese; se discordar mais, fica a hipótese sem refino.
     * @param base tempo da legenda escolhida -> tempo da máscara; mask a máscara (pivô ou o próprio membro); alreadyHyp a hipótese é a do estado atual do membro (sem correção)
     */
    static Out finish(Out o, SubIn[] subs, int act, int pick, Consensus.Xform base, Cue[] mask, Arbiter.Cand b, boolean alreadyHyp, Window[] hw, AudioAligner.Params AP, Arbiter.Params AB, long nowMs) {
        Decision d = o.dec;
        Consensus.Xform X0 = base.then(b.k, b.deltaMs);
        Consensus.Xform X = alreadyHyp ? Consensus.Xform.affine(1.0, 0.0) : X0;
        if (!alreadyHyp) {
            double dev0 = pick == act ? devFromIdentity(subs[act].cues, X0) : 1e18;
            if (pick == act && dev0 <= AB.noCorrTolMs) {
                d.kind = Decision.OK;
                o.chosen = act;
                d.msg = "A legenda já está sincronizada.";
                d.note += String.format(Locale.ROOT, " | a hipótese move %.0f ms no máximo (<= %.0f ms): não mexo e não refino", dev0, AB.noCorrTolMs);
                return o;
            }
            double dRef = Arbiter.refine(mask, hw, b.k, b.deltaMs, AP, AB);
            Consensus.Xform X1 = base.then(b.k, dRef);
            double corr = 0;
            if (AP.onsetRefine) {
                Cue[] mapped = new Cue[subs[pick].cues.length];
                for (int i = 0; i < mapped.length; i++) {
                    Cue c = subs[pick].cues[i];
                    mapped[i] = new Cue(X1.mapMs(c.startMs), X1.mapMs(c.endMs), c.chars, c.speech);
                }
                double[] on = AudioAligner.onsetCorr(mapped, hw, 1.0, 0.0, AP);
                int n = (int) on[0];
                boolean ev = onsetEvidence(AP, on, n);
                o.onN = n; o.onMed = on[1]; o.onEv = ev;
                if (ev) corr = Math.max(-AP.onsetClampMs, Math.min(AP.onsetClampMs, on[1] - AB.leadMs));
                o.onCorr = corr;
                d.note += String.format(Locale.ROOT, " | inícios n=%d med=%.0f corr=%.0f", n, on[1], corr);
            }
            double shift = (dRef - b.deltaMs) + corr;
            if (Math.abs(shift) > AB.refineMaxMs) {
                d.note += String.format(Locale.ROOT, " | o refino somaria %.0f ms (> %.0f): fica a hipótese sem refino", shift, AB.refineMaxMs);
            } else {
                X = X1;
                if (corr != 0) {
                    double[] oo = X.off.clone();
                    for (int i = 0; i < oo.length; i++) oo[i] += corr;
                    X = new Consensus.Xform(X.from, X.k, oo);
                }
            }
            if (pick == act && devFromIdentity(subs[act].cues, X) <= AB.noCorrTolMs) {
                d.kind = Decision.OK;
                o.chosen = act;
                d.msg = "A legenda já está sincronizada.";
                return o;
            }
        } else if (pick == act) {
            d.kind = Decision.OK;
            o.chosen = act;
            d.msg = "A legenda já está sincronizada.";
            return o;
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
        d.note += " | " + X.describe();
        return o;
    }

    static double devFromIdentity(Cue[] ac, Consensus.Xform X) {
        double dev = 0;
        for (int q = 0; q < 16 && ac.length > 0; q++) {
            long t = ac[(int) ((long) (ac.length - 1) * q / 15)].startMs;
            dev = Math.max(dev, Math.abs(X.map((double) t) - t));
        }
        return dev;
    }

    static boolean onsetEvidence(AudioAligner.Params AP, double[] on, int n) {
        return n >= AP.onsetMinN && on[2] >= AP.onsetMinContrast && Math.abs(on[1]) < AP.onsetMaxMs - 20 && on[3] >= Math.max(AP.onsetMinPeak, AP.onsetPeakFrac * n)
                && on[3] >= AP.onsetPeakRatio * on[4] && on[5] >= AP.onsetMinWins && on[6] <= AP.onsetWinSpreadMs;
    }

    /**
     * onde pôr uma janela curta de lenMs perto da fração frac do filme: a de mais fala (segundo a hipótese k, delta aplicada à máscara) numa faixa de +-5 % da duração, a mais de gapMs (centro a centro)
     * de todas as ouvidas (uma região só conta uma vez). -1 = não há lugar.
     */
    public static long planSpread(Cue[] mask, double k, double delta, long durMs, double frac, long lenMs, java.util.List<Window> heard, double gapMs) {
        return planSpread(mask, k, delta, durMs, frac, lenMs, heard, gapMs, 0.05);
    }

    /** como acima com a banda de procura (fração do filme) à volta de frac */
    public static long planSpread(Cue[] mask, double k, double delta, long durMs, double frac, long lenMs, java.util.List<Window> heard, double gapMs, double bandFrac) {
        final int bin = 1000;
        int nb = (int) (durMs / bin) + 1;
        double[] sp = new double[nb + 1];
        for (Cue c : mask) {
            if (!c.speech) continue;
            double a = k * c.startMs + delta, e = k * c.speechEnd(true) + delta;
            for (long t = (long) Math.max(0, a) / bin * bin; t < e && t < durMs; t += bin) {
                double ov = Math.min(t + bin, e) - Math.max(t, a);
                if (ov > 0) sp[(int) (t / bin)] += ov / bin;
            }
        }
        double[] pre = new double[nb + 2];
        for (int i = 0; i <= nb; i++) pre[i + 1] = pre[i] + sp[i];
        int wb = (int) Math.max(1, lenMs / bin);
        long lo = Math.max(durMs / 25, (long) (frac * durMs - bandFrac * durMs)), hi = Math.min(durMs - durMs / 25 - lenMs, (long) (frac * durMs + bandFrac * durMs));
        double best = -1;
        long pick = -1;
        for (long s0 = lo / bin * bin; s0 <= hi; s0 += bin) {
            long center = s0 + lenMs / 2;
            boolean clash = false;
            for (Window w : heard) if (Math.abs(center - (w.startMs + w.durationMs() / 2)) < gapMs) { clash = true; break; }
            if (clash) continue;
            int i = (int) (s0 / bin);
            if (i + wb > nb) break;
            double d = (pre[i + wb] - pre[i]) / wb - Math.abs(s0 + lenMs / 2 - frac * durMs) / (0.5 * durMs) * 0.05;   // desempate: o mais perto da fração
            if (d > best) { best = d; pick = s0; }
        }
        return best < 0.25 ? -1 : pick / 10 * 10;
    }

    /**
     * Regra da reserva v4 (F3): a decisão do v4 so conta se o v5 ficou em NEED_MORE (nunca REJECT, SEGMENT_MISMATCH nem APPLY/ALREADY: ai o v5 decide sozinho) E o que o v4 propoe
     * para a legenda {@code sub} (escala/deslocamento globais, nunca por troços) coincide, em todas as falas, a menos de tolMs, com a melhor ou a segunda hipótese do árbitro.
     * @param v4scale, v4offsetMs tempoCorrigido = scale * tempoLegenda + offset (da Decision FIX do v4)
     */
    public static boolean v4Agrees(Out o, SubIn[] subs, int sub, double v4scale, double v4offsetMs, double tolMs) {
        if (o == null || o.groups == null || o.verdict == null || o.verdict.state != Arbiter.NEED_MORE) return false;
        int g = o.groups.group[sub];
        if (g < 0) return false;
        Arbiter.Cand[] cs = {o.verdict.best, o.verdict.second};
        Cue[] ac = subs[sub].cues;
        for (Arbiter.Cand c : cs) {
            if (c == null || c.g != g) continue;
            Consensus.Xform X = o.groups.toRoot[sub].t.then(c.k, c.deltaMs);
            double dev = 0;
            for (int q = 0; q < 16 && ac.length > 0; q++) {
                long t = ac[(int) ((long) (ac.length - 1) * q / 15)].startMs;
                dev = Math.max(dev, Math.abs(X.map((double) t) - (v4scale * t + v4offsetMs)));
            }
            if (dev <= tolMs) return true;
        }
        return false;
    }

    /**
     * O atraso que o leitor aplica AGORA conta: o v5 mede a legenda tal como está no ficheiro (atraso 0). "Já alinhada" com um atraso antigo diferente de 0 é uma correção (voltar a 0);
     * uma correção sem escala cujo atraso certo já é o atual (a menos da banda morta) é "já certa". Escala diferente de 1 é sempre FIX (o acompanhamento da escala mexe no atraso).
     */
    public static void adjustToDelay(Out o, int currentDelay, double deadbandMs) {
        Decision d = o.dec;
        if (o.chosen != 0 && o.chosen >= 0) return;   // outra legenda: quem a liga começa do atraso dela
        if (d.kind == Decision.OK && Math.abs(currentDelay) >= deadbandMs) {
            d.kind = Decision.FIX;
            d.scale = 1.0; d.offsetMs = 0; d.targetDelay = 0; d.drift = false; d.pieces = null;
            d.note += " | atraso atual " + currentDelay + " ms: volta a 0";
        } else if (d.kind == Decision.FIX && d.pieces == null && Math.abs(d.scale - 1.0) < 1e-9 && Math.abs(d.targetDelay - currentDelay) < deadbandMs) {
            d.kind = Decision.OK;
            d.note += " | o atraso atual (" + currentDelay + " ms) já é o certo";
        }
    }

    private static final java.util.Set<String> COMMON = new java.util.HashSet<>(java.util.Arrays.asList("the", "and", "mkv", "mp4", "avi", "srt", "sub", "subs", "por", "pob", "eng", "pt", "br", "br", "movie", "film", "filme", "com", "www", "net", "org", "dvd", "cd1", "cd2"));

    /** termos de release em comum (resolução, fonte, codec, grupo) entre o nome do vídeo e o da legenda: 0 = nada em comum / sem nomes. Só serve de desempate */
    public static int relScore(String video, String rel) {
        if (video == null || rel == null || video.isEmpty() || rel.isEmpty()) return 0;
        java.util.HashSet<String> a = new java.util.HashSet<>();
        for (String t : video.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if (t.length() >= 3 && !COMMON.contains(t) && !t.matches("[0-9]{4}")) a.add(t);
        int n = 0;
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (String t : rel.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if (t.length() >= 3 && !COMMON.contains(t) && seen.add(t) && a.contains(t)) n++;
        return n;
    }
}
