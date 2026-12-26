using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;

namespace FramePlay.Regras
{
    /// Porte de mac/Sources/SlowSource.swift (e SlowSource.java): avisa uma vez com ≥ 3 paragens ou ≥ 10 s parado nos últimos 180 s.
    public sealed class SlowDetector
    {
        public const double WindowS = 180.0, MinStalledS = 10.0;
        public const int MinStops = 3;
        public bool Warned;
        public int StopsTotal;
        public double StalledTotalS;
        List<double[]> stops = new List<double[]>();
        double open = -1, last;

        public bool Tick(double now, bool stalled, bool ignore)
        {
            var dt = last > 0 ? Math.Max(0, Math.Min(now - last, 2.0)) : 0;
            last = now;
            if (ignore) { if (open >= 0) { stops.Add(new[] { open, now }); open = -1; } return false; }
            if (stalled)
            {
                if (open < 0) { open = now; StopsTotal++; }
                StalledTotalS += dt;
            }
            else if (open >= 0) { stops.Add(new[] { open, now }); open = -1; }
            stops.RemoveAll(s => s[1] < now - WindowS);
            if (Warned) return false;
            var from = now - WindowS;
            var n = stops.Count;
            var secs = stops.Sum(s => Math.Max(0, s[1] - Math.Max(s[0], from)));
            if (open >= 0) { n++; secs += Math.Max(0, now - Math.Max(open, from)); }
            return Warned = n >= MinStops || secs >= MinStalledS;
        }
    }

    public static class SlowSource
    {
        public const string TitleWarn = "Esta fonte está lenta", BtnLighter = "Trocar para uma mais leve", BtnSamePrefix = "Trocar para outra fonte ", BtnPicker = "Escolher outra fonte", BtnKeep = "Continuar";
        public const double ShowSeconds = 12.0;
        public enum Kind { Same, Lighter, None }
        public sealed class Choice { public Src Src; public Kind Kind = Kind.None; }

        public enum StartStep { Wait, Search, Show, Swap }

        /// o filme ainda não abriu: aos 10 s procura outra fonte em segundo plano, aos 15 s mostra o aviso e aos 25 s troca sozinho, só por outra da MESMA resolução
        /// (nunca desce sem a pessoa mandar). waitedMs = à espera do primeiro quadro; found = o que se achou (null = ainda não respondeu)
        public static StartStep Start(long waitedMs, bool asked, Choice found, bool shown)
        {
            if (!asked) return waitedMs >= 10000 ? StartStep.Search : StartStep.Wait;
            if (found == null) return StartStep.Wait;
            if (waitedMs >= 25000 && found.Src != null && found.Kind == Kind.Same) return StartStep.Swap;
            return !shown && waitedMs >= 15000 ? StartStep.Show : StartStep.Wait;
        }

        static int HeightRank(int h) => h == 1080 ? 5 : h == 1440 ? 4 : h == 2160 ? 3 : h == 720 ? 2 : h == 0 ? 1 : 0;

        static bool Greater(long[] a, long[] b)
        {
            for (var i = 0; i < a.Length; i++) if (a[i] != b[i]) return a[i] > b[i];
            return false;
        }

        static IEnumerable<Src> Untried(Src cur, IEnumerable<Src> cands, ICollection<string> triedIds, ICollection<string> triedUrls)
        {
            var curId = EpisodeFlow.Identity(cur);
            return cands.Where(c => c.Url.Length > 0 && c.Url != cur.Url && !triedUrls.Contains(c.Url) && EpisodeFlow.Identity(c) != curId && !triedIds.Contains(EpisodeFlow.Identity(c)));
        }

        public static Src Lighter(Src cur, IEnumerable<Src> cands, ICollection<string> triedIds, ICollection<string> triedUrls)
        {
            var ch = EpisodeFlow.Height(cur);
            const long minIdeal = 700L * 1024 * 1024;
            Src best = null; long[] bestKey = null;
            foreach (var c in Untried(cur, cands, triedIds, triedUrls))
            {
                var h = EpisodeFlow.Height(c);
                var light = cur.Size > 0 && c.Size > 0 ? c.Size * 10 <= cur.Size * 8 : ch > 0 && h > 0 && h < ch;
                if (!light) continue;
                var ideal = cur.Size > 0 && c.Size >= minIdeal && c.Size * 10 <= cur.Size * 6;
                var key = new long[] { HeightRank(h), c.Addon == cur.Addon ? 1 : 0, ideal ? 1 : 0, ideal ? c.Size : c.Size > 0 ? -c.Size : 0 };
                if (best == null || Greater(key, bestKey)) { best = c; bestKey = key; }
            }
            return best;
        }

        /// já em cache no debrid (SourceVersion.debridBonus do Mac ≥ 60)
        static bool Cached(Src s)
        {
            var t = (s.Name + " " + s.Title).ToLowerInvariant();
            return t.Contains("[rd+]") || t.Contains("[tb+]") || t.Contains("⚡") || t.Contains("cached");
        }

        /// primeiro outra fonte da MESMA resolução; só sem nenhuma, uma mais leve
        public static Choice Choose(Src cur, IEnumerable<Src> cands, ICollection<string> triedIds, ICollection<string> triedUrls)
        {
            var ch = EpisodeFlow.Height(cur);
            var curFile = cur.Filename.Trim().ToLowerInvariant();
            double lo = ch >= 1440 ? 15 : ch >= 1080 ? 4 : ch >= 720 ? 0.6 : 0, hi = ch >= 1440 ? 40 : ch >= 1080 ? 15 : ch >= 720 ? 4 : 1e9;
            Src best = null; long[] bestKey = null;
            var list = cands.ToList();
            if (ch > 0)
                foreach (var c in Untried(cur, list, triedIds, triedUrls).Where(c => EpisodeFlow.Height(c) == ch))
                {
                    var gb = c.Size / 1073741824.0;
                    var lighter = cur.Size > 0 && c.Size > 0 && c.Size < cur.Size;
                    long tier = lighter && gb >= lo && gb <= hi ? 2 : lighter ? 1 : 0;
                    var key = new long[] { Cached(c) ? 1 : 0, c.Filename.Trim().ToLowerInvariant() != curFile ? 1 : 0, c.Addon != cur.Addon ? 1 : 0, tier, tier > 0 ? c.Size : c.Size > 0 ? -c.Size : long.MinValue / 2 };
                    if (best == null || Greater(key, bestKey)) { best = c; bestKey = key; }
                }
            if (best != null) return new Choice { Src = best, Kind = Kind.Same };
            var l = Lighter(cur, list, triedIds, triedUrls);
            return new Choice { Src = l, Kind = l != null ? Kind.Lighter : Kind.None };
        }

        static string ResLabel(int h) => h >= 2160 ? "4K" : h + "p";
        public static string ButtonText(Choice c, int curHeight) => c?.Src == null ? BtnPicker : c.Kind == Kind.Same ? BtnSamePrefix + ResLabel(curHeight) : BtnLighter;
        public static string ReportText(Choice c, int curHeight) => c?.Src == null ? "página de fontes" : c.Kind == Kind.Same ? "mesma resolucao " + curHeight + "p" : "mais leve";

        static string Pt(double v) => v.ToString("0.0", CultureInfo.InvariantCulture).Replace('.', ',');
        public static string SizeText(long b) => b <= 0 ? "?" : b >= 1073741824 ? Pt(b / 1073741824.0) + " GB" : (long)Math.Round(b / 1048576.0) + " MB";
        public static double VideoMbps(long size, long durationMs) => size <= 0 || durationMs <= 0 ? 0 : size * 8.0 / (durationMs / 1000.0) / 1e6;

        /// a linha «rede:» dos relatórios: só números
        public static string RedeLine(long size, long durationMs, int width, int height, double downloadMbps, int stops, int stalledS)
        {
            var v = VideoMbps(size, durationMs);
            var s = "rede: ficheiro=" + SizeText(size) + " video=" + width + "x" + height +
                " debito_video=" + (v > 0 ? Math.Round(v) + " Mbps" : "?") + " download=" + (downloadMbps > 0 ? Math.Round(downloadMbps) + " Mbps" : "?") +
                " paragens=" + stops + " parado_s=" + stalledS;
            if (v > 0 && downloadMbps > 0) s += downloadMbps < v * 1.1 ? " → a fonte é mais pesada do que a ligação" : " → a ligação chega para o vídeo";
            else if (stops > 0) s += " → sem dados para comparar a ligação com o vídeo";
            return s;
        }
    }
}
