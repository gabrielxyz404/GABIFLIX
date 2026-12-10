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
            v = Arbiter.decide(all, curK, curD, durMs, AB);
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
            for (double f : AB.extraFracs) {
                if (extra >= AB.extraWins || v.state != Arbiter.NEED_MORE) break;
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
                v = Arbiter.decide(all, curK, curD, durMs, AB);
                o.arbiterNs += System.nanoTime() - ta;
                o.rounds++;
            }
            o.extraWins = extra;
            o.extraBytes = extraBytes;
        }
        o.verdict = v;
        if ((v.state != Arbiter.APPLY && v.state != Arbiter.ALREADY_ALIGNED) && v.best != null) {
            // diagnóstico: a máscara de cada outro membro PT do grupo da melhor hipótese (o pivô é só um deles; um corte do pivô não é um corte dos outros)
            StringBuilder mb = new StringBuilder();
            for (int i : G.membersOf(v.best.g)) {
                if (!subs[i].pt || i == G.root[v.best.g]) continue;
                ArrayList<Arbiter.Obs> ob = new ArrayList<>();
                for (int wi = 0; wi < heard.size(); wi++) {
                    Arbiter.Obs[] q = blk.get(wi) == 0 ? Arbiter.observe(subs[i].cues, new Window[]{heard.get(wi)}, AP, AB) : Arbiter.observe(subs[i].cues, new Window[]{heard.get(wi)}, AP, AB, blk.get(wi));
                    for (Arbiter.Obs x : q) { x.win = wi; ob.add(x); }
                }
                Arbiter.regionize(ob, AB);
                Arbiter.Verdict mv = Arbiter.decide(new Arbiter.Obs[][]{ob.toArray(new Arbiter.Obs[0])}, new double[]{1.0}, new double[]{0.0}, durMs, AB);
                Arbiter.Cand mc = mv.best;
                mb.append(mb.length() == 0 ? "" : ";").append(String.format(Locale.ROOT, "%s:%s:%.1f:%.5f:%.0f:%d:%.2f", subs[i].id, Arbiter.STATE[mv.state], mc == null ? 0 : mc.total, mc == null ? 0 : mc.k, mc == null ? 0 : mc.deltaMs, mc == null ? 0 : mc.support, mc == null ? 0 : mc.coverage));
            }
            o.members = mb.toString();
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
            // a hipótese que ganhou é a do estado atual (a menos de noCorrTolMs): a tolerância vem do RESÍDUO MEDIDO nos inícios de fala, não de uma banda fixa:
            // com evidência de inícios (n, contraste, pico) e correção >= alreadyOnsetTolMs, aplica-se um deslocamento puro (escala 1); senão a legenda ativa fica
            o.chosen = act;
            if (AP.onsetRefine) {
                double[] on = AudioAligner.onsetCorr(subs[act].cues, hw, 1.0, 0.0, AP);
                int n = (int) on[0];
                boolean ev = onsetEvidence(AP, on, n);
                double corr = Math.max(-AP.onsetClampMs, Math.min(AP.onsetClampMs, on[1] - AP.onsetLeadMs));
                o.onN = n; o.onMed = on[1]; o.onCorr = corr; o.onEv = ev;
                d.note += String.format(Locale.ROOT, " | inícios n=%d med=%.0f corr=%.0f ev=%b", n, on[1], corr, ev);
                if (ev && AB.alreadyOnsetTolMs > 0 && Math.abs(corr) >= AB.alreadyOnsetTolMs) {
                    Consensus.Xform X0 = Consensus.Xform.affine(1.0, corr);
                    o.xform = X0;
                    d.kind = Decision.FIX;
                    d.drift = false;
                    d.scale = 1.0;
                    d.offsetMs = corr;
                    double target = Math.max(-600_000, Math.min(600_000, corr));
                    d.targetDelay = (int) (Math.round(target / 10.0) * 10);
                    d.note += " | resíduo medido acima de " + (int) AB.alreadyOnsetTolMs + " ms: aplico o deslocamento";
                    return o;
                }
            }
            d.kind = Decision.OK;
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
                boolean better = subs[i].rel != subs[pick].rel ? subs[i].rel > subs[pick].rel
                        : (subs[i].variant == 0 && subs[pick].variant != 0) || (subs[i].variant == subs[pick].variant && tr[i].n > tr[pick].n);
                if (better) pick = i;
            }
        }
        if (pick < 0) { d.kind = Decision.REFUSED; d.msg = "Sem legenda PT no grupo que o áudio confirma."; return o; }
        double dRef = Arbiter.refine(gi[b.g].mask, hw, b.k, b.deltaMs, AP, AB);
        Consensus.Xform X = G.toRoot[pick].t.then(b.k, dRef);
        // refino por inícios de fala (como no v4): a legenda levada ao tempo do ficheiro; só quando vai ser mexida
        double corr = 0;
        if (AP.onsetRefine) {
            Cue[] mapped = new Cue[subs[pick].cues.length];
            for (int i = 0; i < mapped.length; i++) {
                Cue c = subs[pick].cues[i];
                mapped[i] = new Cue(X.mapMs(c.startMs), X.mapMs(c.endMs), c.chars, c.speech);
            }
            double[] on = AudioAligner.onsetCorr(mapped, hw, 1.0, 0.0, AP);
            int n = (int) on[0];
            boolean ev = onsetEvidence(AP, on, n);
            o.onN = n; o.onMed = on[1]; o.onEv = ev;
            if (ev) corr = Math.max(-AP.onsetClampMs, Math.min(AP.onsetClampMs, on[1] - AP.onsetLeadMs));
            o.onCorr = corr;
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

    static boolean onsetEvidence(AudioAligner.Params AP, double[] on, int n) {
        return n >= AP.onsetMinN && on[2] >= AP.onsetMinContrast && Math.abs(on[1]) < AP.onsetMaxMs - 20 && on[3] >= Math.max(AP.onsetMinPeak, AP.onsetPeakFrac * n)
                && on[3] >= AP.onsetPeakRatio * on[4] && on[5] >= AP.onsetMinWins && on[6] <= AP.onsetWinSpreadMs;
    }

    /**
     * onde pôr uma janela curta de lenMs perto da fração frac do filme: a de mais fala (segundo a hipótese k, delta aplicada à máscara) numa faixa de +-5 % da duração, a mais de gapMs (centro a centro)
     * de todas as ouvidas (uma região só conta uma vez). -1 = não há lugar.
     */
    public static long planSpread(Cue[] mask, double k, double delta, long durMs, double frac, long lenMs, java.util.List<Window> heard, double gapMs) {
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
        long lo = Math.max(durMs / 25, (long) (frac * durMs - 0.05 * durMs)), hi = Math.min(durMs - durMs / 25 - lenMs, (long) (frac * durMs + 0.05 * durMs));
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
