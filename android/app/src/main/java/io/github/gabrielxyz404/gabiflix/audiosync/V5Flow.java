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
        /** chave canónica de ordenação (hasHash desc, língua, addon, subId) usada por `determ`; null = o id */
        public String key;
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
        /** EXPERIMENTAL (bancada): todas as janelas ouvidas (longas e curtas), para o refino fino extra */
        public Window[] heardAll;
        /** EXPERIMENTAL: deslocamento fino extra aplicado (ms), NaN se nenhum */
        public double fineShift = Double.NaN;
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

    public static Out run(SubIn[] subs0, int act0, long durMs, long posMs, long lenMs, Grab grab0, AudioAligner.Params AP, Arbiter.Params AB, Consensus.Params CP, long nowMs) throws Exception {
        boolean doOrder = AB.determ || AB.detOrder, doRetry = AB.determ || AB.detRetry;
        if (!(doOrder || doRetry) || subs0.length < 2) return run0(subs0, act0, durMs, posMs, lenMs, grab0, AP, AB, CP, nowMs);
        // determ: ordem canónica das legendas (o consenso e os desempates deixam de depender da ordem de chegada) e 1 repetição por janela falhada (nunca uma posição substituta)
        Integer[] ord = new Integer[subs0.length];
        for (int i = 0; i < ord.length; i++) ord[i] = i;
        if (doOrder) java.util.Arrays.sort(ord, (a, b) -> {
            String ka = subs0[a].key != null ? subs0[a].key : subs0[a].id, kb = subs0[b].key != null ? subs0[b].key : subs0[b].id;
            int c = ka.compareTo(kb);
            return c != 0 ? c : Integer.compare(a, b);
        });
        SubIn[] subs = new SubIn[subs0.length];
        int act = 0;
        for (int i = 0; i < ord.length; i++) { subs[i] = subs0[ord[i]]; if (ord[i] == act0) act = i; }
        final boolean retry = doRetry;
        Grab grab = (st, ln) -> { Window w = grab0.get(st, ln); return w != null || !retry ? w : grab0.get(st, ln); };
        Out o = run0(subs, act, durMs, posMs, lenMs, grab, AP, AB, CP, nowMs);
        if (o.chosen >= 0 && o.chosen < ord.length) o.chosen = ord[o.chosen];
        return o;
    }

    static Out run0(SubIn[] subs, int act, long durMs, long posMs, long lenMs, Grab grab, AudioAligner.Params AP, Arbiter.Params AB, Consensus.Params CP, long nowMs) throws Exception {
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
            boolean w = true;
            int corro = 0;   // membros (PT ou referência) ligados ao pivô por um só troço, sem parcialidade: corroboram que a legenda é inteira
            for (int i : mm) {
                if (i == G.root[g]) continue;
                Consensus.Edge e = G.toRoot[i];
                if (e == null) { w = false; continue; }
                if (e.partial) { if (subs[i].pt) w = false; continue; }   // uma referência parcial (outro idioma, mais curta) não desfaz a prova dos outros
                if (e.t.from.length != 1) w = false; else corro++;
            }
            whole[g] = w && corro >= 1;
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
        Arbiter.Cand capLead = null;   // capConfirm: a lider ao chegar ao orcamento de janelas da base v5.1
        if (AB.capConfirm && heard.size() >= AB.capWins) capLead = v.best;
        Arbiter.Cand lead0 = null;   // a hipótese que liderava ao entrar na fase das janelas extra (para adaptConfirm)
        if (v.state == Arbiter.NEED_MORE && AB.extraLenMs > 0 && AB.extraWins > 0 && heard.size() < AB.maxRegions + AB.extraWins) {
            lead0 = v.best;
            // F3: janelas curtas (8-15 s) longe das já ouvidas, nas zonas com fala (segundo a melhor hipótese): perto de 20 %, 50 % e 80 % do filme, depois mais; decide-se a cada janela
            AudioAligner.Params shortAp = AP;
            int bms = (int) (AB.extraLenMs / AB.frameMs - 5) * AB.frameMs;
            Arbiter.Cand b0 = v.best;
            int extra = 0;
            long extraBytes = 0;
            int fi = 0, triedThirds = 0, extremesTried = 0;
            while (true) {
                if (extra >= AB.extraWins || v.state != Arbiter.NEED_MORE) break;
                double f;
                int want = v.missingThirds & ~triedThirds;
                if (v.extremeNeed && extremesTried < 2) {
                    f = extremesTried == 0 ? 0.10 : 0.88;
                    extremesTried++;
                } else if (want != 0) {
                    int t = Integer.numberOfTrailingZeros(want);
                    triedThirds |= 1 << t;
                    f = (2 * t + 1) / 6.0;
                } else if (fi < AB.extraFracs.length) f = AB.extraFracs[fi++];
                else if ((AB.adaptPlan || AB.adaptFallback) && fi < AB.extraFracs.length + 12) f = 0.05 + ((fi++ - AB.extraFracs.length) * 0.137 + 0.06) % 0.9;
                else break;
                if (AB.byteBudget > 0 && AB.bytesPerSec > 0 && extraBytes + AB.extraLenMs / 1000.0 * AB.bytesPerSec > AB.byteBudget) { o.budgetStop = true; break; }
                Cue[] m = b0 == null ? subs[G.root[ga]].cues : gi[b0.g].mask;
                double bk = b0 == null ? 1.0 : b0.k, bd = b0 == null ? 0.0 : b0.deltaMs;
                long st;
                if (AB.adaptPlan) {
                    Cue[] m2 = null; double k2 = 1.0, d2 = 0.0;
                    if (v.second != null && v.second.g >= 0 && v.second.g < gi.length) { m2 = gi[v.second.g].mask; k2 = v.second.k; d2 = v.second.deltaMs; }
                    st = planSpreadX(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.regionGapMs, 0.05, m2, k2, d2);
                    if (st < 0) st = planSpreadX(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.adaptGapMs, 0.05, m2, k2, d2);
                    if (st < 0) st = planSpreadX(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.adaptGapMs, 0.15, m2, k2, d2);
                } else {
                    st = planSpread(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.regionGapMs);
                    if (st < 0 && AB.adaptFallback) {
                        st = planSpreadX(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.adaptGapMs, 0.05, null, 1.0, 0.0);
                        if (st < 0) st = planSpreadX(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.adaptGapMs, 0.15, null, 1.0, 0.0);
                    }
                }
                if (st < 0) continue;
                Window w = grab.get(st, AB.extraLenMs);
                if (w == null) { if (AB.determ && !AB.detNext) extra++; continue; }   // determ: saltar a posicao (gasta orcamento) ou, com detNext, passar a proxima da lista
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
                b0 = v.best;   // as janelas extra seguintes planeiam-se pela melhor hipótese ATUAL
                if (AB.capConfirm && capLead == null && heard.size() >= AB.capWins) capLead = v.best;
                o.arbiterNs += System.nanoTime() - ta;
                o.rounds++;
            }
            o.extraWins = extra;
            o.extraBytes = extraBytes;
        }
        if (AB.capConfirm && capLead != null && v.state == Arbiter.APPLY && v.best != null && !v.best.cur) {
            double dv = v.best.g != capLead.g ? 1e18 : hypDev(capLead, v.best, durMs);
            if (dv > (AB.postTolMs >= 0 ? AB.postTolMs : AB.noCorrTolMs)) {
                v.state = Arbiter.REJECT;
                v.note = String.format(Locale.ROOT, "capConfirm: as janelas alem de %d viraram a decisao (final k=%.5f d=%+.0f; lider k=%.5f d=%+.0f; desvio %.0f ms): recusa; ", AB.capWins, v.best.k, v.best.deltaMs, capLead.k, capLead.deltaMs, Math.min(dv, 99999)) + v.note;
            }
        }
        if (AB.refineMore && v.state == Arbiter.APPLY && v.best != null && !v.best.cur && v.best.coverage < AB.refineMoreCov) {
            Arbiter.Verdict v0 = v;
            int add = 0, fj = 0;
            Cue[] m = gi[v0.best.g].mask;
            double[] fr = {0.20, 0.50, 0.80, 0.35, 0.65, 0.92, 0.12, 0.42, 0.72};
            int bms = (int) (AB.extraLenMs / AB.frameMs - 5) * AB.frameMs;
            ArrayList<Window> extraW = new ArrayList<>();
            while (add < AB.refineMoreWins && fj < fr.length) {
                long st = planSpread(m, v0.best.k, v0.best.deltaMs, durMs, fr[fj++], AB.extraLenMs, heard, AB.regionGapMs);
                if (st < 0) continue;
                Window w = grab.get(st, AB.extraLenMs);
                if (w == null) continue;
                heard.add(w); blk.add(bms); starts.add(w.startMs); extraW.add(w); add++;
                for (GroupInfo x : gi) {
                    if (!x.hasPt) continue;
                    Arbiter.Obs[] ob = Arbiter.observe(x.mask, new Window[]{w}, AP, AB, bms);
                    for (Arbiter.Obs q : ob) { q.win = heard.size() - 1; x.obs.add(q); }
                }
            }
            if (add > 0) {
                Arbiter.Obs[][] all2 = new Arbiter.Obs[G.nGroups][];
                for (GroupInfo x : gi) {
                    if (!x.hasPt) { all2[x.g] = new Arbiter.Obs[0]; continue; }
                    Arbiter.regionize(x.obs, AB);
                    all2[x.g] = x.obs.toArray(new Arbiter.Obs[0]);
                }
                Arbiter.Verdict v2 = Arbiter.decide(all2, curK, curD, durMs, AB, whole);
                o.extraWins += add;
                if (v2.state == Arbiter.APPLY && v2.best != null && v2.best.g == v0.best.g && hypDev(v0.best, v2.best, durMs) <= AB.refineMoreMaxMs) {
                    v2.note = String.format(Locale.ROOT, "refineMore: +%d janelas, delta %+.0f -> %+.0f; ", add, v0.best.deltaMs, v2.best.deltaMs) + v2.note;
                    v = v2;
                } else {
                    v0.note = String.format(Locale.ROOT, "refineMore: +%d janelas não confirmam a mesma hipótese (%s): fica a anterior; ", add, Arbiter.STATE[v2.state]) + v0.note;
                }
            }
        }
        if (AB.adaptPlan && AB.adaptConfirm && lead0 != null && v.state == Arbiter.APPLY && v.best != null) {
            double dv = v.best.g != lead0.g ? 1e18 : hypDev(lead0, v.best, durMs);
            if (dv > AB.adaptConfirmMs) {
                v.state = Arbiter.REJECT;
                v.note = String.format(Locale.ROOT, "adapt-confirm: a hipótese final (k=%.5f d=%+.0f) difere %.0f ms da que liderava (k=%.5f d=%+.0f): recusa; ", v.best.k, v.best.deltaMs, Math.min(dv, 99999), lead0.k, lead0.deltaMs) + v.note;
            }
        }
        if (AB.snapK && v.state == Arbiter.APPLY && v.best != null && !heard.isEmpty()) {
            double tc = 0;
            for (Window w : heard) tc += w.startMs + w.durationMs() / 2.0;
            tc /= heard.size();
            double[] kd = snapScale(v.best.k, v.best.deltaMs, tc, CP.scales, AB.snapKTol);
            if (kd != null) {
                v.note = String.format(Locale.ROOT, "snapK: k %.5f -> %.6f, d %+.0f -> %+.0f; ", v.best.k, kd[0], v.best.deltaMs, kd[1]) + v.note;
                v.best.k = kd[0]; v.best.deltaMs = kd[1];
            }
        }
        if (AB.lowCov && v.state != Arbiter.APPLY && v.state != Arbiter.ALREADY_ALIGNED && v.coverOnly && v.best != null) {
            String why = lowCovGates(v.best, gi, heard, AB, durMs);
            if (why == null) why = loro(v, gi, curK, curD, durMs, AB, whole, G.nGroups);
            if (why == null) {
                v.note = String.format(Locale.ROOT, "lowcov: cobertura %.0f%% aceite (IQR, rho e LORO); ", v.best.coverage * 100) + v.note;
                v.state = Arbiter.APPLY;
            } else v.note = "lowcov recusa: " + why + "; " + v.note;
        }
        if (AB.lowCovVeto && v.state == Arbiter.APPLY && v.best != null && !v.best.cur) {
            String why = lowCovGates(v.best, gi, heard, AB, durMs);
            if (why == null) why = loro(v, gi, curK, curD, durMs, AB, whole, G.nGroups);
            if (why != null && !why.startsWith("INCONCL")) { v.state = Arbiter.REJECT; v.note = "veto (lowcov): " + why + "; " + v.note; }
            else if (why != null) v.note = "(veto inconclusivo: " + why + ") " + v.note;
        }
        if (AB.detStab && v.state == Arbiter.APPLY && v.best != null && !v.best.cur) {
            int good = 0, bad = 0;
            StringBuilder sb = new StringBuilder();
            for (int t = 0; t < 3; t++) {
                Arbiter.Obs[][] all = new Arbiter.Obs[G.nGroups][];
                for (GroupInfo x : gi) {
                    if (!x.hasPt) { all[x.g] = new Arbiter.Obs[0]; continue; }
                    ArrayList<Arbiter.Obs> keep = new ArrayList<>();
                    for (Arbiter.Obs q : x.obs) if (x.g != v.best.g || (int) Math.min(2, 3L * q.winCenterMs / Math.max(1, durMs)) != t) keep.add(q);
                    all[x.g] = keep.toArray(new Arbiter.Obs[0]);
                }
                Arbiter.Verdict v2 = Arbiter.decide(all, curK, curD, durMs, AB, whole);
                Arbiter.Cand c = v2.best;
                boolean same = c != null && c.g == v.best.g && Math.abs(c.k - v.best.k) <= AB.kFamily && Math.abs(c.deltaMs - v.best.deltaMs) <= Math.max(AB.distinctSepMs, 0.0015 * durMs);
                if (v2.regions < AB.minRegions) { sb.append(" t" + t + "=poucas"); continue; }
                if (same && v2.state == Arbiter.APPLY) { good++; sb.append(" t" + t + "=ok"); } else { bad++; sb.append(" t" + t + "=" + Arbiter.STATE[v2.state]); }
            }
            if (bad > 0 && good > 0) { v.state = Arbiter.NEED_MORE; v.note = "estabilidade por subamostras: o APPLY so aparece em alguns (" + sb.toString().trim() + "); " + v.note; }
            else v.note = "(estabilidade:" + sb + ") " + v.note;
        }
        if ((AB.loroGate || (AB.determ && !AB.detNoLoro)) && v.state == Arbiter.APPLY && v.best != null && !v.best.cur) {
            String why = loro(v, gi, curK, curD, durMs, AB, whole, G.nGroups);
            if (why != null) { v.state = Arbiter.REJECT; v.note = "LORO trava o APPLY: " + why + "; " + v.note; }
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
        o.heardAll = heard.toArray(new Window[0]);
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
            if (AB.fineMode > 0) {
                double fs = fineShift(subs[act].cues, o.heardAll, hw, AP, AB);
                if (!Double.isNaN(fs)) {
                    o.fineShift = fs;
                    d.note += String.format(Locale.ROOT, " | fino(%d) %.0f ms sobre a já-certa", AB.fineMode, fs);
                    return commit(o, act, shifted(Consensus.Xform.affine(1.0, 0.0), fs), nowMs);
                }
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
        if (pick >= 0 && AB.pickWhole && pick == act && (G.toRoot[act].partial || G.toRoot[act].t.from.length != 1)) {
            // a ativa só se relaciona com o pivô por um troço parcial/partido: prefere outro membro PT do grupo com ligação inteira, de troço único e pelo menos igual em qualidade
            int alt = -1;
            for (int i : G.membersOf(b.g)) {
                if (!subs[i].pt || i == act || G.toRoot[i].partial || G.toRoot[i].t.from.length != 1 || G.toRoot[i].quality < G.toRoot[act].quality) continue;
                if (alt < 0) { alt = i; continue; }
                boolean better = subs[i].rel != subs[alt].rel ? subs[i].rel > subs[alt].rel
                        : (subs[i].variant == 0 && subs[alt].variant != 0) || (subs[i].variant == subs[alt].variant && tr[i].n > tr[alt].n);
                if (better) alt = i;
            }
            if (alt >= 0) { d.note += " | pickw: a ativa só liga ao pivô por troço parcial/partido"; pick = alt; }
        }
        if (pick >= 0 && AB.pickEvid && (AB.pickEvAny || pick == act) && !heard.isEmpty()) {
            Member best = null; double actEv = -1;
            StringBuilder lg = new StringBuilder();
            if (pick == G.root[b.g]) actEv = b.total;
            ArrayList<Member> cand = new ArrayList<>();
            for (int i : G.membersOf(b.g)) {
                if (!subs[i].pt || i == G.root[b.g]) continue;
                ArrayList<Arbiter.Obs> ob = new ArrayList<>();
                for (int wi = 0; wi < heard.size(); wi++) {
                    Arbiter.Obs[] q = blk.get(wi) == 0 ? Arbiter.observe(subs[i].cues, new Window[]{heard.get(wi)}, AP, AB) : Arbiter.observe(subs[i].cues, new Window[]{heard.get(wi)}, AP, AB, blk.get(wi));
                    for (Arbiter.Obs x : q) { x.win = wi; ob.add(x); }
                }
                Arbiter.regionize(ob, AB);
                Member m = new Member();
                m.i = i;
                m.v = Arbiter.decide(new Arbiter.Obs[][]{ob.toArray(new Arbiter.Obs[0])}, new double[]{1.0}, new double[]{0.0}, durMs, AB, new boolean[]{whole[b.g]});
                boolean acc = (m.v.state == Arbiter.APPLY || m.v.state == Arbiter.ALREADY_ALIGNED) && m.v.best != null;
                if (i == pick) actEv = acc ? m.v.best.total : 0;
                else if (acc) cand.add(m);
                lg.append(String.format(Locale.ROOT, "%s[%s Z=%.1f cob=%.2f] ", subs[i].id, Arbiter.STATE[m.v.state], m.v.best == null ? 0 : m.v.best.total, m.v.best == null ? 0 : m.v.best.coverage));
            }
            for (Member m : cand) {
                Arbiter.Cand c = m.v.best;
                if (c.total < AB.memberMinZ || c.coverage < AB.memberMinCov) continue;
                if (actEv > 0 && c.total < actEv * AB.pickEvRatio) continue;
                if (mainDev(subs, G, m.i, c, b) > AB.memberAgreeMs) continue;
                if (best == null || c.total > best.v.best.total) best = m;
            }
            o.members = (o.members == null ? "" : o.members) + "pickev: " + lg + "escolhida Z=" + String.format(Locale.ROOT, "%.1f", actEv) + (best == null ? " -> mantém" : " -> troca para " + subs[best.i].id);
            if (best != null) {
                d.note += String.format(Locale.ROOT, " | pickev: membro %s tem prova própria (%s) e a ativa não (Z=%.1f)", subs[best.i].id, best.v.describe(), actEv);
                return finish(o, subs, act, best.i, Consensus.Xform.affine(1.0, 0.0), subs[best.i].cues, best.v.best, best.v.state == Arbiter.ALREADY_ALIGNED, hw, AP, AB, nowMs);
            }
        }
        if (pick >= 0 && (AB.mscore || AB.mscoreShadow) && !heard.isEmpty()) {
            int nm = subs.length;
            double[] sc = new double[nm], ll = new double[nm], ct = new double[nm];
            boolean[] has = new boolean[nm];
            for (int i : G.membersOf(b.g)) {
                if (!subs[i].pt) continue;
                Consensus.Xform Xm = G.toRoot[i].t.then(b.k, b.deltaMs);
                Cue[] mc = mapCues(subs[i].cues, Xm);
                ArrayList<Arbiter.Obs> ob = new ArrayList<>();
                for (int wi = 0; wi < heard.size(); wi++) {
                    Arbiter.Obs[] q = blk.get(wi) == 0 ? Arbiter.observe(mc, new Window[]{heard.get(wi)}, AP, AB) : Arbiter.observe(mc, new Window[]{heard.get(wi)}, AP, AB, blk.get(wi));
                    for (Arbiter.Obs x : q) { x.win = wi; ob.add(x); }
                }
                Arbiter.regionize(ob, AB);
                double[] lc = Arbiter.llrAtZero(ob.toArray(new Arbiter.Obs[0]), AB);
                boolean bordas = mc.length > 0 && mc[0].startMs >= -5000 && (durMs - mc[mc.length - 1].endMs) >= -15000 && (durMs - mc[mc.length - 1].endMs) <= 360000;
                ll[i] = lc[0]; ct[i] = lc[1]; has[i] = true;
                sc[i] = lc[0] - 3 * lc[1] - (G.toRoot[i].t.pieces() > 1 ? 2 : 0) + (bordas ? 1.5 : 0) + (subs[i].variant == 0 ? 0.5 : 0);
            }
            int top = -1;
            for (int i = 0; i < nm; i++) if (has[i] && (top < 0 || sc[i] > sc[top])) top = i;
            int choice = top;
            if (top >= 0) {
                int pref = -1;
                if (has[act] && ct[act] == 0 && ll[top] - ll[act] < AB.mscoreTol) pref = act;
                else for (int i = 0; i < nm; i++) if (has[i] && subs[i].variant == 0 && ct[i] == 0 && ll[top] - ll[i] < AB.mscoreTol && (pref < 0 || sc[i] > sc[pref])) pref = i;
                if (pref >= 0) choice = pref;
            }
            boolean sw = top >= 0 && has[pick] && choice != pick && sc[choice] - sc[pick] >= AB.mscoreMargin;
            o.members = (o.members == null ? "" : o.members) + String.format(Locale.ROOT, "mscore: pick=%s(%.1f) choice=%s(%.1f) troca=%b ", subs[pick].id, has[pick] ? sc[pick] : Double.NaN, top < 0 ? "-" : subs[choice].id, top < 0 ? Double.NaN : sc[choice], sw);
            if (sw && AB.mscore && !AB.mscoreShadow) { d.note += " | mscore: troca para " + subs[choice].id; pick = choice; }
        }
        if (pick < 0) { d.kind = Decision.REFUSED; d.msg = "Sem legenda PT no grupo que o áudio confirma."; return o; }
        d.note += (pick != act ? " | troca para " + subs[pick].id : "");
        return finish(o, subs, act, pick, G.toRoot[pick].t, gi[b.g].mask, b, false, hw, AP, AB, nowMs);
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
    /** o estado atual da ativa tem apoio: não se troca de legenda por membro (só quando está claramente contrariado) */
    static boolean b0blocked(Arbiter.Verdict main, Arbiter.Params AB) {
        return main.curSupport >= AB.swapBlockSupport || main.curNearBest;
    }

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
            boolean agrees = acc.size() > 1 ? (agree >= 2 && agree >= dis) || dMain <= AB.memberAgreeMs : true;   // um só membro aceite: não se exige acordo com um pivô que falhou (a prova é a do membro: forte, e o estado atual sem apoio)
            lg.append(String.format(Locale.ROOT, "%s[Z=%.1f cob=%.2f forte=%b concordam=%d discordam=%d dPivo=%.0f eRegiao=%s regioes=%d] ", subs[m.i].id, c.total, c.coverage, strong, agree, dis, dMain, evid(c), m.v.regions));
            boolean vote = AB.memberVote && !strong && c.total >= AB.memberVoteMinZ && c.coverage >= AB.memberVoteMinCov && agree >= AB.memberVoteMinAgree && agree >= dis && (agree + 1) * 2 > acc.size();
            if (vote) lg.append("[voto] ");
            if (sel == null && (strong && agrees || vote)) sel = m;
        }
        if (sel != null && !b0blocked(main, AB)) { /* troca permitida */ }
        else if (sel != null) {
            lg.append(String.format(Locale.ROOT, "TROCA BLOQUEADA: o estado atual tem apoio (regioes=%d, 2.a hipotese e o estado atual=%b) ", main.curSupport, main.curNearBest));
            sel = null;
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
                if (AB.fineMode > 0) {
                    double fs = fineShift(mapCues(subs[act].cues, X0), o.heardAll, hw, AP, AB);
                    if (!Double.isNaN(fs)) {
                        o.fineShift = fs;
                        d.note += String.format(Locale.ROOT, " | fino(%d) %.0f ms (a hipótese move %.0f ms)", AB.fineMode, fs, dev0);
                        return commit(o, pick, shifted(X0, fs), nowMs);
                    }
                }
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
            if (pick == act && devFromIdentity(subs[act].cues, X) <= (AB.postTolMs >= 0 ? AB.postTolMs : AB.noCorrTolMs)) {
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
        return commit(o, pick, X, nowMs);
    }

    /** a transformação final fica no resultado: FIX com escala/deslocamento (ou troços) e o atraso alvo */
    static Out commit(Out o, int pick, Consensus.Xform X, long nowMs) {
        Decision d = o.dec;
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

    /** leave-one-region-out: sem a região de maior LLR a hipótese tem de continuar 1.ª (mesmo grupo/escala/deslocamento), com LLR líquido > 0 e margem >= loroMargin; null = passa */
    static String loro(Arbiter.Verdict v, GroupInfo[] gi, double[] curK, double[] curD, long durMs, Arbiter.Params AB, boolean[] whole, int nGroups) {
        Arbiter.Cand b = v.best;
        if (b == null || b.eRegion == null || b.eRegion.length < 2) return "poucas regiões";
        int rmax = 0;
        double mx = -1e18;
        for (int r = 0; r < b.eRegion.length; r++) { double l = Arbiter.llr(Math.min(b.eRegion[r], AB.zCap), AB); if (l > mx) { mx = l; rmax = r; } }
        Arbiter.Obs[][] all = new Arbiter.Obs[nGroups][];
        for (GroupInfo x : gi) {
            if (!x.hasPt) { all[x.g] = new Arbiter.Obs[0]; continue; }
            ArrayList<Arbiter.Obs> keep = new ArrayList<>();
            for (Arbiter.Obs q : x.obs) if (x.g != b.g || q.region != rmax) keep.add(q);
            all[x.g] = keep.toArray(new Arbiter.Obs[0]);
        }
        Arbiter.Verdict v2 = Arbiter.decide(all, curK, curD, durMs, AB, whole);
        Arbiter.Cand c = v2.best;
        if (c == null) return "sem hipótese sem a região " + rmax;
        boolean same = c.g == b.g && Math.abs(c.k - b.k) <= AB.kFamily && Math.abs(c.deltaMs - b.deltaMs) <= Math.max(AB.distinctSepMs, 0.0015 * durMs);
        if (!same) return String.format(Locale.ROOT, "sem a região %d a 1.ª passa a k=%.5f d=%+.0f", rmax, c.k, c.deltaMs);
        if (c.total <= 0) return String.format(Locale.ROOT, "sem a região %d o LLR líquido é %.1f", rmax, c.total);
        double mg = v2.second == null ? 99 : c.total - v2.second.total;
        if (mg < AB.loroMargin) return String.format(Locale.ROOT, "sem a região %d a margem cai para %.1f (< %.1f)", rmax, mg, AB.loroMargin);
        return null;
    }

    /** as 3 provas do lowcov (IQR dos inícios nas regiões de apoio; rho = regiões de apoio / regiões com fala; 0 contradições e >= 3 regiões de apoio); null = passam */
    static String lowCovGates(Arbiter.Cand b, GroupInfo[] gi, ArrayList<Window> heard, Arbiter.Params AB, long durMs) {
        if (b.contra != 0) return "contradições " + b.contra;
        if (b.support < 3) return "apoio " + b.support + " < 3";
        GroupInfo x = gi[b.g];
        int R = b.eRegion.length;
        double[] sf = new double[R]; int[] sn = new int[R];
        boolean[] sup = new boolean[R];
        for (int r = 0; r < R; r++) sup[r] = b.eRegion[r] >= AB.zSupport;
        java.util.HashSet<Integer> wins = new java.util.HashSet<>();
        java.util.HashSet<Long> seen = new java.util.HashSet<>();
        for (Arbiter.Obs q : x.obs) {
            if (q.region < 0 || q.region >= R || q.win < 0 || q.win >= heard.size()) continue;
            if (!seen.add(((long) q.region << 32) | q.win)) continue;
            Window w = heard.get(q.win);
            int sp = 0;
            for (float pv : w.p) if (pv > 0.5f) sp++;
            sf[q.region] += sp / (double) Math.max(1, w.p.length); sn[q.region]++;
            if (sup[q.region]) wins.add(q.win);
        }
        int rFala = 0;
        for (int r = 0; r < R; r++) if (sn[r] > 0 && sf[r] / sn[r] >= 0.10) rFala++;
        double rho = rFala == 0 ? 0 : b.support / (double) rFala;
        if (rho < AB.lowCovRho) return String.format(Locale.ROOT, "rho %.2f < %.2f", rho, AB.lowCovRho);
        // IQR dos inícios: cada início de fala da máscara (hipótese b) emparelhado com o início do VAD mais próximo a +-500 ms
        ArrayList<Double> res = new ArrayList<>();
        for (int wi : wins) {
            Window w = heard.get(wi);
            ArrayList<Double> on = new ArrayList<>();
            for (int i = 26; i < w.p.length; i++) {
                if (!(w.p[i] > 0.5f)) continue;
                boolean sil = true;
                for (int j = i - 25; j < i; j++) if (w.p[j] > 0.5f) { sil = false; break; }
                if (sil) on.add(w.startMs + i * 10.0 + 5.0);
            }
            double lo = w.startMs + 800, hi = w.startMs + w.p.length * 10.0 - 800;
            Cue[] m = x.mask;
            for (int k = 0; k < m.length; k++) {
                if (!m[k].speech) continue;
                double cs = b.k * m[k].startMs + b.deltaMs;
                if (cs < lo || cs > hi) continue;
                if (k > 0 && cs - (b.k * m[k - 1].endMs + b.deltaMs) < 1500) continue;
                double bestE = 1e18;
                for (double t : on) { double e = t - cs; if (Math.abs(e) <= 500 && Math.abs(e) < Math.abs(bestE)) bestE = e; }
                if (Math.abs(bestE) <= 500) res.add(bestE);
            }
        }
        if (res.size() < 20) return "INCONCL: so " + res.size() + " inícios emparelhados (< 20)";
        java.util.Collections.sort(res);
        int n = res.size();
        double med = res.get(n / 2), iqr = res.get((int) (n * 0.75)) - res.get((int) (n * 0.25));
        int near = 0;
        for (double e : res) if (Math.abs(e - med) <= 200) near++;
        if (AB.lowCovPerm) {
            // teste de permutacao: a associacao inicio<->fala de cada janela e baralhada entre janelas (K=200, semente fixa); o estatistico e a fracao a <= 200 ms da mediana
            java.util.ArrayList<Window> wl = new java.util.ArrayList<>();
            for (int wi : wins) wl.add(heard.get(wi));
            if (wl.size() < 3) return "INCONCL: so " + wl.size() + " janelas de apoio para a permutacao";
            double obsStat = near / (double) n;
            java.util.Random rnd = new java.util.Random(20240611L + wl.size());
            int ge = 0, K = 200;
            for (int kk = 0; kk < K; kk++) {
                ArrayList<Double> rr = new ArrayList<>();
                int[] pi = new int[wl.size()];
                for (int i = 0; i < pi.length; i++) pi[i] = i;
                for (int i = pi.length - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int t = pi[i]; pi[i] = pi[j]; pi[j] = t; }
                for (int i = 0; i < wl.size(); i++) {
                    Window wa = wl.get(i), wb = wl.get(pi[i]);
                    ArrayList<Double> on = new ArrayList<>();
                    for (int q = 26; q < wb.p.length; q++) {
                        if (!(wb.p[q] > 0.5f)) continue;
                        boolean sil = true;
                        for (int j = q - 25; j < q; j++) if (wb.p[j] > 0.5f) { sil = false; break; }
                        if (sil) on.add(q * 10.0 + 5.0);
                    }
                    double hiA = wa.p.length * 10.0 - 800;
                    for (int k = 0; k < x.mask.length; k++) {
                        if (!x.mask[k].speech) continue;
                        double cs = b.k * x.mask[k].startMs + b.deltaMs - wa.startMs;
                        if (cs < 800 || cs > hiA) continue;
                        if (k > 0 && (b.k * x.mask[k].startMs + b.deltaMs) - (b.k * x.mask[k - 1].endMs + b.deltaMs) < 1500) continue;
                        double bestE = 1e18;
                        for (double t : on) { double e = t - cs; if (Math.abs(e) <= 500 && Math.abs(e) < Math.abs(bestE)) bestE = e; }
                        if (Math.abs(bestE) <= 500) rr.add(bestE);
                    }
                }
                if (rr.size() < 10) continue;
                java.util.Collections.sort(rr);
                double md = rr.get(rr.size() / 2);
                int nn = 0;
                for (double e : rr) if (Math.abs(e - md) <= 200) nn++;
                if (nn / (double) rr.size() >= obsStat) ge++;
            }
            double pval = (1.0 + ge) / (K + 1.0);
            if (pval >= 0.01) return String.format(Locale.ROOT, "permutacao p=%.3f >= 0,01", pval);
        }
        if (iqr > AB.lowCovIqrMs) return String.format(Locale.ROOT, "IQR dos inícios %.0f ms > %.0f", iqr, AB.lowCovIqrMs);
        if (near < AB.lowCovFrac * n) return String.format(Locale.ROOT, "so %.0f%% dos inícios a <= 200 ms da mediana (< %.0f%%)", 100.0 * near / n, 100 * AB.lowCovFrac);
        return null;
    }

    /** o maior desvio (ms) entre duas hipóteses (k, delta) do mesmo grupo, aos tempos 0, 1/2 e fim do pivô */
    static double hypDev(Arbiter.Cand a, Arbiter.Cand b, long durMs) {
        double dev = 0;
        for (double t : new double[]{0, durMs / 2.0, (double) durMs}) dev = Math.max(dev, Math.abs((a.k * t + a.deltaMs) - (b.k * t + b.deltaMs)));
        return dev;
    }

    /** a escala física mais próxima (a menos de tol, e diferente de k): {k', delta'} que dá o mesmo valor que (k, delta) no ponto do vídeo tcVideo; null se nenhuma */
    static double[] snapScale(double k, double delta, double tcVideo, double[] scales, double tol) {
        double best = Double.NaN;
        for (double p : scales) if (Math.abs(p - k) <= tol && Math.abs(p - k) > 1e-9 && (Double.isNaN(best) || Math.abs(p - k) < Math.abs(best - k))) best = p;
        if (Double.isNaN(best)) return null;
        double t = (tcVideo - delta) / k;
        return new double[]{best, tcVideo - best * t};
    }

    static Cue[] mapCues(Cue[] cues, Consensus.Xform X) {
        Cue[] m = new Cue[cues.length];
        for (int i = 0; i < m.length; i++) { Cue c = cues[i]; m[i] = new Cue(X.mapMs(c.startMs), X.mapMs(c.endMs), c.chars, c.speech); }
        return m;
    }

    static Consensus.Xform shifted(Consensus.Xform X, double sh) {
        double[] oo = X.off.clone();
        for (int i = 0; i < oo.length; i++) oo[i] += sh;
        return new Consensus.Xform(X.from, X.k, oo);
    }

    /**
     * EXPERIMENTAL (bancada): deslocamento fino (ms) a somar a "mapped" (a legenda já levada ao tempo da hipótese), ou NaN se não há prova ou se é < fineMinMs.
     * fineMode 1 = pico dos inícios de fala sobre TODAS as janelas, 2 = o mesmo só sobre as longas (o refino de hoje), 3 = mediana dos resíduos por fala (início mais próximo do VAD a +-onsetMaxMs) sobre todas as janelas; sempre com a antecedência leadMs (130 ms) da legenda humana.
     */
    static double fineShift(Cue[] mapped, Window[] allW, Window[] longW, AudioAligner.Params AP, Arbiter.Params AB) {
        double sh;
        if (AB.fineMode == 1 || AB.fineMode == 2) {
            Window[] ws = AB.fineMode == 1 ? allW : longW;
            if (ws == null || ws.length == 0) return Double.NaN;
            double[] on = AudioAligner.onsetCorr(mapped, ws, 1.0, 0.0, AP);
            int n = (int) on[0];
            if (!onsetEvidence(AP, on, n)) return Double.NaN;
            sh = Math.max(-AP.onsetClampMs, Math.min(AP.onsetClampMs, on[1] - AB.leadMs));
        } else if (AB.fineMode == 3) {
            sh = onsetMedianShift(mapped, allW, AP, AB);
        } else return Double.NaN;
        return Double.isNaN(sh) || Math.abs(sh) < AB.fineMinMs ? Double.NaN : sh;
    }

    /** mediana dos resíduos (início do VAD mais próximo menos início da fala da legenda) com os mesmos filtros de onsetCorr; NaN se poucas falas ou dispersão alta */
    static double onsetMedianShift(Cue[] cues, Window[] ws, AudioAligner.Params P, Arbiter.Params AB) {
        if (ws == null) return Double.NaN;
        double range = P.onsetMaxMs, pad = range + 3 * P.onsetSigmaMs;
        ArrayList<Double> res = new ArrayList<>();
        for (Window w : ws) {
            ArrayList<Double> on = new ArrayList<>();
            for (int i = 26; i < w.p.length; i++) {
                if (!(w.p[i] > 0.5f)) continue;
                boolean sil = true;
                for (int j = i - 25; j < i; j++) if (w.p[j] > 0.5f) { sil = false; break; }
                if (sil) on.add(w.startMs + i * 10.0 + 5.0);
            }
            double lo = w.startMs + 300, hi = w.startMs + w.p.length * 10.0 - 300;
            for (int k = 0; k < cues.length; k++) {
                if (!cues[k].speech) continue;
                double cs = cues[k].startMs;
                if (cs - pad < lo || cs + pad > hi) continue;
                if (k > 0 && cs - cues[k - 1].endMs < P.onsetGapMs) continue;
                double best = Double.NaN;
                for (double t : on) { double e = t - cs; if (Math.abs(e) <= range && (Double.isNaN(best) || Math.abs(e) < Math.abs(best))) best = e; }
                if (!Double.isNaN(best)) res.add(best);
            }
        }
        if (res.size() < P.onsetMinN) return Double.NaN;
        double[] r = new double[res.size()];
        for (int i = 0; i < r.length; i++) r[i] = res.get(i);
        java.util.Arrays.sort(r);
        double med = r.length % 2 == 1 ? r[r.length / 2] : 0.5 * (r[r.length / 2 - 1] + r[r.length / 2]);
        double[] ad = new double[r.length];
        for (int i = 0; i < r.length; i++) ad[i] = Math.abs(r[i] - med);
        java.util.Arrays.sort(ad);
        double mad = ad[ad.length / 2];
        if (mad > P.onsetMaxMad) return Double.NaN;
        return Math.max(-P.onsetClampMs, Math.min(P.onsetClampMs, med - AB.leadMs));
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
        return planSpreadX(mask, k, delta, durMs, frac, lenMs, heard, gapMs, 0.05, null, 1.0, 0.0);
    }

    /** como planSpread, com a largura da faixa em torno de frac e (opcional) a 2.ª hipótese: os inícios da melhor que a 2.ª não prevê (a +-1 s) pesam 1, os que ela também prevê pesam 0,25 */
    static long planSpreadX(Cue[] mask, double k, double delta, long durMs, double frac, long lenMs, java.util.List<Window> heard, double gapMs, double band, Cue[] mask2, double k2, double d2) {
        final int bin = 1000;
        int nb = (int) (durMs / bin) + 1;
        double[] sp = new double[nb + 1];
        double[] on = new double[nb + 1];
        for (Cue c : mask) {
            if (!c.speech) continue;
            double a = k * c.startMs + delta, e = k * c.speechEnd(true) + delta;
            if (a >= 0 && a < durMs) on[(int) (a / bin)] += 1;
            for (long t = (long) Math.max(0, a) / bin * bin; t < e && t < durMs; t += bin) {
                double ov = Math.min(t + bin, e) - Math.max(t, a);
                if (ov > 0) sp[(int) (t / bin)] += ov / bin;
            }
        }
        if (mask2 != null) {
            double[] on2 = new double[nb + 1];
            for (Cue c : mask2) {
                if (!c.speech) continue;
                double a = k2 * c.startMs + d2;
                if (a >= 0 && a < durMs) on2[(int) (a / bin)] += 1;
            }
            for (int i = 0; i <= nb; i++) {
                if (on[i] <= 0) continue;
                boolean both = on2[i] > 0 || (i > 0 && on2[i - 1] > 0) || (i < nb && on2[i + 1] > 0);
                on[i] *= both ? 0.25 : 1.0;
            }
        }
        double[] pre = new double[nb + 2], preOn = new double[nb + 2];
        for (int i = 0; i <= nb; i++) { pre[i + 1] = pre[i] + sp[i]; preOn[i + 1] = preOn[i] + on[i]; }
        int wb = (int) Math.max(1, lenMs / bin);
        long lo = Math.max(durMs / 25, (long) (frac * durMs - band * durMs)), hi = Math.min(durMs - durMs / 25 - lenMs, (long) (frac * durMs + band * durMs));
        double best = -1;
        long pick = -1;
        for (long s0 = lo / bin * bin; s0 <= hi; s0 += bin) {
            long center = s0 + lenMs / 2;
            boolean clash = false;
            for (Window w : heard) if (Math.abs(center - (w.startMs + w.durationMs() / 2)) < gapMs) { clash = true; break; }
            if (clash) continue;
            int i = (int) (s0 / bin);
            if (i + wb > nb) break;
            double fala = (pre[i + wb] - pre[i]) / wb, nOn = preOn[i + wb] - preOn[i];
            if (fala < PLAN_MIN_DENSITY || nOn <= 0) continue;
            // score = inícios de fala na janela x (1 - |fração de fala - 0,5|): muitos inícios e uma janela nem toda falada nem toda calada (só com os tempos das legendas)
            double d = nOn * (1.0 - Math.abs(fala - 0.5)) - Math.abs(s0 + lenMs / 2 - frac * durMs) / (0.5 * durMs) * 0.05;
            if (d > best) { best = d; pick = s0; }
        }
        return best < 0 ? -1 : pick / 10 * 10;
    }

    /** densidade mínima de fala (fração da janela) para uma janela extra valer a pena (era 0,25) */
    static final double PLAN_MIN_DENSITY = 0.10;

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
