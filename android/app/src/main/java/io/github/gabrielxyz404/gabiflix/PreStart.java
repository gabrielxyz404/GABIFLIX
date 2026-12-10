package io.github.gabrielxyz404.gabiflix;

import io.github.gabrielxyz404.gabiflix.audiosync.Consensus;
import io.github.gabrielxyz404.gabiflix.audiosync.Cue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * "Legenda certa no 1.º fotograma": a escolha DETERMINÍSTICA da legenda (e da escala/deslocamento que a levam ao ficheiro) ANTES de o filme tocar. Lógica PURA (sem Android, sem rede,
 * sem áudio). Só usa o que se sabe antes de tocar: a duração e o fps REAL do contentor ({@link HeaderInfo}), o fim de cada legenda, o fps declarado (que mente), o hash
 * (m="h", raro), o nome da release e o CONSENSO (audiosync.Consensus: as legendas da mesma montagem e a razão exata entre elas).
 *
 * A regra de ouro: ESCALA E DESLOCAMENTO SÓ COM PROVA.
 * - escala: o consenso prova que dois troços de legendas diferem pela razão de fps conhecida (25/23,976 = 1,04271...), o contentor diz qual dos dois é o do ficheiro e o fim
 *   (já na escala certa) bate com a duração. Sem as três coisas não se mexe.
 * - deslocamento: só com uma ÂNCORA (legenda do hash m="h" de qualquer idioma, ou legenda embutida no ficheiro) cujo fim é compatível com a duração, e só se a transformação
 *   legenda->âncora for uma reta (um só troço) com resíduo pequeno.
 *
 * Níveis (o primeiro que decide, ganha):
 *  0: o grupo da âncora tem uma legenda PT (ou é a própria): aplica já a transformação PT -> âncora;
 *  1: tokens raros de release coincidentes entre o nome do ficheiro e o da legenda, fps compatível com o do contentor e 0 <= duração - fim <= 360 s;
 *  2: por grupo e subfamília (a razão de fps provada): 2,0 x membros + 1,5 x [tem PT e outra língua] + 3,0 x [fps compatível com o contentor] + a pontuação da duração.
 */
public final class PreStart {
    private PreStart() {}

    /** a cauda de créditos admitida depois da última fala: o nível 1 e a duração relativa */
    public static final long TAIL_STRICT_MS = 150_000L, TAIL_LOOSE_MS = 360_000L;
    /** razão PAL (25 / 23,976) e a vizinha 25/24; uma subfamília só se declara com a razão a esta distância */
    static final double PAL = 25.0 / 23.976, PAL24 = 25.0 / 24.0, RATIO_TOL = 0.0012, SAME_TOL = 0.0025;
    /** o deslocamento só se aplica com resíduo (do alinhamento à âncora) até aqui */
    static final double ANCHOR_RESID_MS = 180;
    /** pesos do nível 2 (do pedido) e a penalização de ter de aplicar escala (um passo a mais: só desempata contra uma subfamília que já está na escala do ficheiro) */
    static final double W_MEMBERS = 2.0, W_BOTH = 1.5, W_FPS = 3.0, PEN_SCALE = 1.0;

    /** uma legenda candidata (PT, a mostrar) ou de referência (outra língua, só para o consenso) */
    public static final class Item {
        public String id = "";
        public boolean pt = true;
        /** o addon diz que casa com o hash do ficheiro (m="h") */
        public boolean hash;
        /** legenda EMBUTIDA no ficheiro (os tempos são os do ficheiro) */
        public boolean embedded;
        /** já reescalada por prova de duração antes (SubtitleSync.prepareByDuration): conta como estando na família do contentor */
        public boolean scaledByDuration;
        /** fps declarado pelo addon (milésimos; 0 = não declarado) */
        public int fps;
        public String rel = "";
        public Cue[] cues = new Cue[0];
        public long lastMs;
        /** a posição na lista do player (desempate: a ordem do addon) */
        public int rank;
        /** PT-PT (0) antes de PT-BR (1), só desempata */
        public int variant = 1;
        public Item(String id, boolean pt) { this.id = id; this.pt = pt; }
    }

    /** o que se sabe do ficheiro */
    public static final class Ctr {
        public long durMs;
        /** família de fps do contentor (HeaderInfo.fpsClassOf): 24, 25 ou 0 = não se sabe */
        public int fpsClass;
        public int embeddedText;
        public String fname = "";
        /** MKV: início do último capítulo (ms; 0 = não há): referência auxiliar do fim do diálogo se cair entre dur-600 s e dur-45 s */
        public long lastChapterMs;
        public Ctr(long durMs, int fpsClass, int embeddedText, String fname) { this.durMs = durMs; this.fpsClass = fpsClass; this.embeddedText = embeddedText; this.fname = fname == null ? "" : fname; }
        public static final Ctr NONE = new Ctr(0, 0, 0, "");
    }

    /** a escolha: o índice (em items) da legenda PT; -1 = nada decidido (fica a ordem do addon) */
    public static final class Pick {
        public int item = -1;
        public int level = -1;
        /** a transformar a legenda: tempo_ficheiro = scale * tempo + offsetMs (scale 1 e offset 0 = não mexer) */
        public double scale = 1.0, offsetMs = 0;
        public boolean proven;   // há prova do que se aplica (ou nada se aplica)
        public double score;
        public String why = "";
        public boolean applies() { return Math.abs(scale - 1.0) > 0.0015 || Math.abs(offsetMs) >= 1; }
        /** por item: a escala provada para o contentor (1 = nenhuma; 0 = sem prova de escala/família) e a família (24/25; 0 = desconhecida) */
        public double[] scaleOf = new double[0];
        public int[] classOf = new int[0];
        public int[] groupOf = new int[0], subOf = new int[0];
        public String groups = "";
    }

    // ------------------------------------------------------------------------------------------------ o consenso e as subfamílias

    /** subfamília de um membro em relação ao pivô do grupo: 0 = mesma escala; 1 = tempos mais curtos (PAL se o pivô é 23,976); 2 = tempos mais longos; 3 = outra (ou troços/parcial) */
    static int subOf(double k) {
        if (Math.abs(k - 1.0) <= SAME_TOL) return 0;
        if (Math.abs(k - PAL) <= RATIO_TOL || Math.abs(k - PAL24) <= RATIO_TOL) return 1;
        if (Math.abs(k - 1.0 / PAL) <= RATIO_TOL || Math.abs(k - 1.0 / PAL24) <= RATIO_TOL) return 2;
        return 3;
    }

    static boolean isBlankToken(String t) { return t.length() < 3 || COMMON.contains(t) || isNumeric(t); }
    private static boolean isNumeric(String t) { for (int i = 0; i < t.length(); i++) if (!Character.isDigit(t.charAt(i))) return false; return true; }

    private static final HashSet<String> COMMON = new HashSet<>(java.util.Arrays.asList(
            "the", "and", "for", "bluray", "blu", "ray", "brrip", "bdrip", "webrip", "web", "dl", "webdl", "hdtv", "dvdrip", "dvd", "dvdscr", "remux", "x264", "x265", "h264", "h265", "hevc", "avc", "aac", "ac3", "dts",
            "ddp", "dd5", "atmos", "truehd", "flac", "1080p", "720p", "480p", "2160p", "4k", "uhd", "hdr", "hdr10", "sdr", "10bit", "8bit", "mkv", "mp4", "avi", "srt", "sub", "subs", "por", "pob", "eng", "pt", "br", "ptbr",
            "english", "portuguese", "legendado", "legenda", "dual", "audio", "proper", "repack", "extended", "unrated", "directors", "cut", "internal", "rerip", "pal", "ntsc", "fps", "movie", "film", "hdrip", "xvid", "divx", "cd1", "cd2", "cam"));

    /** os tokens raros de release (minúsculas, sem os comuns, sem números) de um nome */
    static HashSet<String> tokens(String s) {
        HashSet<String> out = new HashSet<>();
        if (s == null) return out;
        for (String t : s.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if (!isBlankToken(t)) out.add(t);
        return out;
    }

    // ------------------------------------------------------------------------------------------------ a decisão

    /**
     * Decide. {@code items} = as PT candidatas (pt=true) e as referências (pt=false) já com os tempos como estão agora; devolve a escolha e, por item, a escala/família provadas.
     * Nunca lança: sem prova, devolve item = -1 (e scale/offset neutros).
     */
    public static Pick decide(List<Item> items, Ctr ctr, Consensus.Params P) {
        Pick pick = new Pick();
        int n = items.size();
        pick.scaleOf = new double[n];
        pick.classOf = new int[n];
        pick.groupOf = new int[n];
        pick.subOf = new int[n];
        java.util.Arrays.fill(pick.groupOf, -1);
        java.util.Arrays.fill(pick.subOf, -1);
        if (ctr == null) ctr = Ctr.NONE;
        if (n == 0) return pick;
        try {
            return decide0(items, ctr, P == null ? new Consensus.Params() : P, pick);
        } catch (RuntimeException e) {
            pick.item = -1; pick.why = "erro: " + e;
            return pick;
        }
    }

    private static Pick decide0(List<Item> items, Ctr ctr, Consensus.Params P, Pick pick) {
        int n = items.size();
        // 1) o consenso entre todas as que têm falas que cheguem
        ArrayList<Integer> use = new ArrayList<>();
        ArrayList<Consensus.Track> tr = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Consensus.Track t = Consensus.track(items.get(i).id, items.get(i).cues);
            if (t.n >= P.minTrackCues) { use.add(i); tr.add(t); }
        }
        Consensus.Groups G = tr.size() >= 2 ? Consensus.cluster(tr.toArray(new Consensus.Track[0]), P) : null;
        int[] grp = new int[n], tIdx = new int[n];
        java.util.Arrays.fill(grp, -1);
        java.util.Arrays.fill(tIdx, -1);
        if (G != null) for (int q = 0; q < use.size(); q++) { grp[use.get(q)] = G.group[q]; tIdx[use.get(q)] = q; }
        // 2) subfamílias por grupo (a razão de fps PROVADA entre membros) e a classe de fps de cada uma
        int[] sub = new int[n];
        double[] kRoot = new double[n];
        boolean[] affine = new boolean[n];
        java.util.Arrays.fill(sub, -1);
        int ng = G == null ? 0 : G.nGroups;
        int[] rootClass = new int[Math.max(1, ng)];   // classe do pivô: 24, 25 ou 0
        double[][] kSub = new double[Math.max(1, ng)][4];
        for (int g = 0; g < ng; g++) {
            boolean anyP = false, anyL = false;
            double[] sum = new double[4];
            int[] cnt = new int[4];
            for (int q : G.membersOf(g)) {
                int i = use.get(q);
                Consensus.Edge e = G.toRoot[q];
                if (e == null) continue;
                boolean aff = e.t != null && e.t.pieces() == 1 && !e.partial;
                affine[i] = aff;
                kRoot[i] = aff ? e.t.k[0] : 1.0;
                int s = q == G.root[g] ? 0 : aff ? subOf(kRoot[i]) : 3;
                sub[i] = s;
                if (s == 1) anyP = true;
                if (s == 2) anyL = true;
                if (s < 3) { sum[s] += kRoot[i]; cnt[s]++; }
            }
            for (int s = 0; s < 3; s++) kSub[g][s] = cnt[s] > 0 ? sum[s] / cnt[s] : (s == 0 ? 1.0 : 0);
            // tempos mais curtos que os do pivô, pela razão PAL: o pivô é do ritmo do filme (24) e eles são PAL (25); mais longos: ao contrário
            rootClass[g] = anyP && !anyL ? 24 : anyL && !anyP ? 25 : 0;
        }
        // 3) a classe de cada item e a escala PROVADA para o contentor
        int C = ctr.fpsClass;
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            pick.groupOf[i] = grp[i];
            pick.subOf[i] = sub[i];
            int cls = 0;
            double f = 0;   // 0 = sem prova
            if (it.scaledByDuration && C > 0) { cls = C; f = 1.0; }
            else if (grp[i] >= 0 && sub[i] >= 0 && sub[i] < 3 && rootClass[grp[i]] != 0) {
                int rc = rootClass[grp[i]];
                cls = sub[i] == 0 ? rc : sub[i] == 1 ? 25 : 24;
                if (C > 0) {
                    // a escala que leva esta legenda ao ritmo do contentor: k_i / k_{subfamília do contentor}
                    int target = -1;
                    for (int s = 0; s < 3; s++) if (kSub[grp[i]][s] > 0 && (s == 0 ? rc : s == 1 ? 25 : 24) == C) target = s;
                    if (target >= 0) f = snap((sub[i] == 0 ? 1.0 : kRoot[i]) / kSub[grp[i]][target]); else f = 0;
                }
            }
            pick.classOf[i] = cls;
            pick.scaleOf[i] = f;
        }
        StringBuilder gs = new StringBuilder();
        for (int g = 0; g < ng; g++) {
            int[] c = new int[4];
            for (int i = 0; i < n; i++) if (grp[i] == g && sub[i] >= 0) c[sub[i]]++;
            gs.append(String.format(Locale.ROOT, "g%d(pivo=%s,classe=%d: s0=%d,curta=%d,longa=%d,outra=%d) ", g, items.get(use.get(G.root[g])).id, rootClass[g], c[0], c[1], c[2], c[3]));
        }
        pick.groups = gs.toString().trim();
        long D = ctr.durMs;

        // 4) NÍVEL 0: a âncora (hash m="h" de qualquer idioma, ou embutida) com o fim compatível com a duração
        if (D >= SourceVersion.MIN_REAL_MS) {
            int anchor = -1;
            for (int i = 0; i < n; i++) {
                Item it = items.get(i);
                if ((it.hash || it.embedded) && SubtitlePre.endsAt(D, it.lastMs)) { if (anchor < 0 || (it.embedded && !items.get(anchor).embedded)) anchor = i; }
            }
            if (anchor >= 0) {
                Item a = items.get(anchor);
                if (a.pt) {   // a própria âncora é PT: já está no tempo do ficheiro
                    pick.item = anchor; pick.level = 0; pick.proven = true; pick.score = 100; pick.why = "nível 0: a legenda " + a.id + (a.embedded ? " é a embutida" : " casa com o hash") + " e o fim bate com a duração";
                    return pick;
                }
                if (grp[anchor] >= 0 && affine[anchor] || grp[anchor] >= 0 && sub[anchor] == 0 && G.root[grp[anchor]] == tIdx[anchor]) {
                    int g = grp[anchor];
                    int bestI = -1;
                    double bestQ = -1;
                    for (int i = 0; i < n; i++) {
                        if (!items.get(i).pt || grp[i] != g || sub[i] < 0 || sub[i] > 2) continue;
                        Consensus.Edge e = G.toRoot[tIdx[i]];
                        if (e == null || e.partial || e.t.pieces() != 1 || e.residMs > ANCHOR_RESID_MS) continue;
                        double q = e.quality - 0.001 * items.get(i).rank + (items.get(i).variant == 0 ? 0.02 : 0);
                        if (q > bestQ) { bestQ = q; bestI = i; }
                    }
                    if (bestI >= 0) {
                        Consensus.Edge ep = G.toRoot[tIdx[bestI]], ea = G.toRoot[tIdx[anchor]];
                        double ka = ea.t.k[0], oa = ea.t.off[0];
                        double k = ep.t.k[0] / ka, off = (ep.t.off[0] - oa) / ka;
                        // a escala tem de ser uma razão de fps conhecida (ou 1): a deriva sem nome não se aplica antes de tocar
                        if (Math.abs(k - 1.0) <= SAME_TOL || subOf(k) <= 2 && Math.abs(k - 1.0) > SAME_TOL) {
                            if (Math.abs(k - 1.0) <= SAME_TOL) k = 1.0;
                            pick.item = bestI; pick.level = 0; pick.scale = k; pick.offsetMs = off; pick.proven = true; pick.score = 90;
                            pick.why = String.format(Locale.ROOT, "nível 0: âncora %s (%s), %s -> âncora escala %.5f desloc %+.0f ms (resíduo %.0f ms)", a.id, a.embedded ? "embutida" : "hash", items.get(bestI).id, k, off, ep.residMs);
                            return pick;
                        }
                    }
                }
            }
        }

        // 5) NÍVEL 1: tokens raros de release + fps compatível com o contentor + 0 <= duração - fim <= 360 s
        ArrayList<Integer> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) if (items.get(i).pt) pts.add(i);
        if (pts.isEmpty()) return pick;
        HashSet<String> ft = tokens(ctr.fname);
        if (!ft.isEmpty() && D >= SourceVersion.MIN_REAL_MS && C > 0) {
            // um token que está em (quase) todas as legendas (o título, o ano) não distingue nada
            java.util.HashMap<String, Integer> docFreq = new java.util.HashMap<>();
            for (int i : pts) for (String t : tokens(items.get(i).rel)) docFreq.merge(t, 1, Integer::sum);
            int bestI = -1, bestN = 0, secondN = 0;
            for (int i : pts) {
                int m = 0;
                for (String t : tokens(items.get(i).rel)) if (ft.contains(t) && docFreq.get(t) * 2 <= pts.size() + 1) m++;
                if (m <= 0) continue;
                double f = fitScale(items.get(i), pick.scaleOf[i], C);
                if (f <= 0) continue;
                double tail = D - f * items.get(i).lastMs;
                if (tail < -SourceVersion.tolMs(D) || tail > TAIL_LOOSE_MS) continue;
                if (m > bestN) { secondN = bestN; bestN = m; bestI = i; }
                else if (m > secondN) secondN = m;
            }
            // um único token coincidente (ou empate com outra) não prova nada: a bancada mostrou um nível 1 a trocar a legenda certa por uma com UM termo em comum; exigem-se 2 termos e vencer a segunda
            if (bestI >= 0 && bestN >= 2 && bestN > secondN) {
                double f = fitScale(items.get(bestI), pick.scaleOf[bestI], C);
                pick.item = bestI; pick.level = 1; pick.scale = f; pick.proven = true; pick.score = 50 + bestN;
                pick.why = String.format(Locale.ROOT, "nível 1: %d token(s) raros de release coincidem, fps compatível (contentor %d), duração-fim %.0f s", bestN, C, (D - f * items.get(bestI).lastMs) / 1000.0);
                return pick;
            }
        }

        // 6) NÍVEL 2: por grupo e subfamília
        double best = -1e9;
        int bestItem = -1;
        double bestScale = 1.0;
        String bestWhy = "";
        // as chaves (grupo, subfamília): os sem grupo são cada um a sua subfamília
        ArrayList<int[]> keys = new ArrayList<>();
        for (int i : pts) {
            int[] k = grp[i] >= 0 && sub[i] >= 0 ? new int[]{grp[i], sub[i]} : new int[]{-1 - i, 0};
            boolean has = false;
            for (int[] x : keys) if (x[0] == k[0] && x[1] == k[1]) has = true;
            if (!has) keys.add(k);
        }
        // o fim (tempo próprio, mediana dos membros) de cada subfamília e quantas subfamílias válidas há por grupo (DurScore do nível 2)
        double[] rawEnd = new double[keys.size()];
        for (int q = 0; q < keys.size(); q++) {
            int[] key = keys.get(q);
            ArrayList<Double> e = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                boolean inKey = key[0] >= 0 ? grp[i] == key[0] && sub[i] == key[1] : i == -1 - key[0];
                if (inKey && items.get(i).lastMs > 0) e.add((double) items.get(i).lastMs);
            }
            java.util.Collections.sort(e);
            rawEnd[q] = e.isEmpty() ? 0 : e.get(e.size() / 2);
        }
        double[] durSc = durScores(D, ctr == null ? 0 : ctr.lastChapterMs, keys, rawEnd);
        for (int qk = 0; qk < keys.size(); qk++) {
            int[] key = keys.get(qk);
            int members = 0;
            boolean anyPt = false, anyOther = false;
            ArrayList<Integer> mem = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                boolean inKey = key[0] >= 0 ? grp[i] == key[0] && sub[i] == key[1] : i == -1 - key[0];
                if (!inKey) continue;
                members++;
                mem.add(i);
                if (items.get(i).pt) anyPt = true; else anyOther = true;
            }
            // a classe de fps da subfamília: a provada pelo consenso; senão o voto dos fps declarados
            int cls = 0;
            for (int i : mem) if (pick.classOf[i] != 0) cls = pick.classOf[i];
            boolean declared = false;
            if (cls == 0) {
                int v24 = 0, v25 = 0;
                for (int i : mem) { int c = HeaderInfo.fpsClassOf(items.get(i).fps); if (c == 24) v24++; else if (c == 25) v25++; }
                cls = v24 > v25 ? 24 : v25 > v24 ? 25 : 0;
                declared = cls != 0;
            }
            boolean compat = C > 0 && cls == C;
            // a escala para o contentor: a provada; sem prova, 1 (nunca se aplica por palpite)
            double f = 1.0;
            boolean needScale = false;
            for (int i : mem) if (pick.scaleOf[i] > 0) { f = pick.scaleOf[i]; break; }
            if (Math.abs(f - 1.0) > 0.0015) needScale = true;
            // a duração: o fim mediano dos membros na escala do contentor
            double[] ends = new double[mem.size()];
            for (int q = 0; q < ends.length; q++) { Item it = items.get(mem.get(q)); double ff = pick.scaleOf[mem.get(q)] > 0 ? pick.scaleOf[mem.get(q)] : 1.0; ends[q] = ff * it.lastMs; }
            java.util.Arrays.sort(ends);
            double medEnd = ends.length == 0 ? 0 : ends[ends.length / 2];
            double dur = durSc[qk];
            // só contam por inteiro os membros que concordam com o ficheiro: o fim (na escala da subfamília) cabe na duração e, com o fps do contentor conhecido, a classe bate ou a escala provada leva-os lá
            int agree = 0;
            for (int i : mem) {
                double ff = pick.scaleOf[i] > 0 ? pick.scaleOf[i] : f;
                double tl = D - ff * items.get(i).lastMs;
                boolean fits = D < SourceVersion.MIN_REAL_MS || items.get(i).lastMs <= 0 || (tl >= -SourceVersion.tolMs(D) && tl <= TAIL_LOOSE_MS);
                int mc = pick.classOf[i] != 0 ? pick.classOf[i] : HeaderInfo.fpsClassOf(items.get(i).fps);
                boolean fpsOk = C == 0 || mc == 0 || mc == C || Math.abs(ff - 1.0) > 0.0015;
                if (fits && fpsOk) agree++;
            }
            double eff = agree + 0.5 * (members - agree);
            double score = W_MEMBERS * eff + (anyPt && anyOther ? W_BOTH : 0) + (compat ? W_FPS : 0) + dur - (needScale ? PEN_SCALE : 0);
            // dentro da subfamília, a PT melhor: hash > mais completa > PT-PT > ordem do addon
            int bi = -1;
            double bq = -1e9;
            for (int i : mem) {
                Item it = items.get(i);
                if (!it.pt) continue;
                double q = (it.hash ? 5 : 0) + it.cues.length / 10000.0 + (it.variant == 0 ? 0.02 : 0) - 0.001 * it.rank;
                if (q > bq) { bq = q; bi = i; }
            }
            if (bi < 0) continue;
            if (score > best || (score == best && bi >= 0 && bestItem >= 0 && items.get(bi).rank < items.get(bestItem).rank)) {
                best = score; bestItem = bi; bestScale = needScale ? f : 1.0;
                bestWhy = String.format(Locale.ROOT, "nível 2: %s membros=%d(concordam %d) PT+outra=%b fps(classe %d%s, contentor %d)=%b duração=%.1f escala=%.5f", key[0] >= 0 ? "g" + key[0] + "/s" + key[1] : "sem grupo", members, agree, anyPt && anyOther, cls, declared ? " declarada" : "", C, compat, dur, f);
            }
        }
        if (bestItem >= 0) {
            pick.item = bestItem; pick.level = 2; pick.scale = bestScale; pick.proven = pick.scaleOf[bestItem] > 0 || Math.abs(bestScale - 1.0) <= 0.0015; pick.score = best; pick.why = bestWhy;
        }
        return pick;
    }

    /** encaixa uma razão medida numa razão de fps conhecida (1, 25/23,976, 25/24 e os inversos) quando está a menos de RATIO_TOL; senão devolve-a como está */
    static double snap(double f) {
        double[] known = {1.0, PAL, 1.0 / PAL, PAL24, 1.0 / PAL24};
        for (double r : known) if (Math.abs(f - r) <= (r == 1.0 ? SAME_TOL : RATIO_TOL)) return r;
        return f;
    }

    /** a escala a usar com um item para o contentor: a provada (> 0); sem prova, 1 só se o fps declarado é da família do contentor ou desconhecido; 0 = não serve (declara outra família sem prova) */
    private static double fitScale(Item it, double proven, int C) {
        if (proven > 0) return proven;
        int dc = HeaderInfo.fpsClassOf(it.fps);
        if (dc == 0 || dc == C) return 1.0;
        return 0;
    }

    /**
     * DurScore do nível 2 (auditoria externa). g = dur - fim (tempo próprio da legenda). Capítulos: se o último começa entre dur-600 s e dur-45 s serve de referência auxiliar do fim do diálogo.
     * Caso A (2 ou mais subfamílias no mesmo grupo): g < -15 s veta (-10); entre as válidas a mais longa (menor g) +3, a mais curta -3.
     * Caso B (1 só): g < -15 s: -10; [-15,30): +1; [30,240]: +2,5; (240, min(450, dPAL+180)]: decai de +2,5 a 0; g > max(420, dPAL+180): -2,5. Nunca se reescala só pela duração.
     */
    public static double[] durScores(long D, long chapMs, ArrayList<int[]> keys, double[] rawEnd) {
        int n = keys.size();
        double[] r = new double[n];
        if (D < SourceVersion.MIN_REAL_MS) return r;
        boolean chap = chapMs >= D - 600_000L && chapMs <= D - 45_000L;
        double dPal = 0.04271 * D;
        boolean[] done = new boolean[n];
        for (int a = 0; a < n; a++) {
            if (done[a]) continue;
            ArrayList<Integer> same = new ArrayList<>();
            for (int b = a; b < n; b++) if (!done[b] && keys.get(b)[0] == keys.get(a)[0] && keys.get(a)[0] >= 0) same.add(b);
            if (same.isEmpty()) same.add(a);
            for (int b : same) done[b] = true;
            if (same.size() >= 2) {
                // caso A
                int lo = -1, hi = -1;
                double gLo = 1e18, gHi = -1e18;
                for (int b : same) {
                    if (rawEnd[b] <= 0) continue;
                    double g = D - rawEnd[b];
                    if (g < -15_000) { r[b] = -10; continue; }
                    if (g < gLo) { gLo = g; lo = b; }
                    if (g > gHi) { gHi = g; hi = b; }
                }
                if (lo >= 0 && hi >= 0 && lo != hi) { r[lo] = 3.0; r[hi] = -3.0; }
                else if (lo >= 0) r[lo] = 0;
            } else {
                int b = same.get(0);
                if (rawEnd[b] <= 0) continue;
                double g = (D - rawEnd[b]) / 1000.0, dp = dPal / 1000.0;
                double up = Math.min(450, dp + 180);
                if (g < -15) r[b] = -10;
                else if (g < 30) r[b] = 1.0;
                else if (g <= 240) r[b] = 2.5;
                else if (g <= up) r[b] = up > 240 ? 2.5 * (up - g) / (up - 240) : 0;
                else if (g > Math.max(420, dp + 180)) r[b] = -2.5;
                if (chap) {
                    // auxiliar: o fim do diálogo perto do início dos créditos (capítulo final) reforça; muito antes dele, enfraquece
                    double de = rawEnd[b] - chapMs;
                    if (de >= -60_000 && de <= 120_000) r[b] += 0.5; else if (de < -300_000) r[b] -= 0.5;
                }
            }
        }
        return r;
    }

    /** a pontuação da duração (relativa): -1 a +2 pela distância entre a duração do ficheiro e o fim da legenda (na escala do contentor) */
    static double durScore(long D, double endMs) {
        if (D < SourceVersion.MIN_REAL_MS || endMs <= 0) return 0;
        double tail = D - endMs;
        double tol = SourceVersion.tolMs(D);
        if (tail < -tol) return -1.0;                       // a legenda acaba depois do ficheiro: não é este ficheiro
        if (tail < 0) return 1.5;
        if (tail <= TAIL_STRICT_MS) return 2.0;
        if (tail <= TAIL_LOOSE_MS) return 1.0 - (tail - TAIL_STRICT_MS) / (double) (TAIL_LOOSE_MS - TAIL_STRICT_MS) * 0.5;
        return -0.5;
    }
}
