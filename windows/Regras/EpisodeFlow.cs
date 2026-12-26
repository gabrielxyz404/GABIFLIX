using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text.RegularExpressions;

namespace FramePlay.Regras
{
    public sealed class Src
    {
        public string Addon = "", Name = "", Title = "", Url = "", Filename = "";
        public long Size;
    }
    public sealed class Episode { public string Series; public int Season, Number; }
    public sealed class CreditsAt { public long Ms; public string How; }

    /// Porte de mac/Sources/EpisodeFlow.swift (e EpisodeFlow.java): episódio seguinte, créditos, cartão e que fonte é «a mesma».
    public static class EpisodeFlow
    {
        public const int CountdownSeconds = 10;

        static int Int(IDictionary<string, object> d, string k) => d.TryGetValue(k, out var o) && (o is int || o is long || o is double || o is decimal) ? Convert.ToInt32(o, CultureInfo.InvariantCulture) : -1;
        static string Str(IDictionary<string, object> d, string k) => d.TryGetValue(k, out var v) && v is string s ? s : null;

        public static Episode ParseEpisodeId(string id)
        {
            var p = (id ?? "").Split(':');
            if (p.Length < 3 || !int.TryParse(p[p.Length - 2], out var s) || !int.TryParse(p[p.Length - 1], out var e)) return null;
            return new Episode { Series = string.Join(":", p.Take(p.Length - 2)), Season = s, Number = e };
        }
        public static string SeriesId(string videoId) => ParseEpisodeId(videoId)?.Series ?? videoId;

        /// o episódio depois de current (os «Especiais» só entram se o atual também for); today = "yyyy-MM-dd": estreias futuras não contam
        public static string NextEpisodeId(IEnumerable<IDictionary<string, object>> videos, string current, string today)
        {
            if (videos == null) return null;
            var list = new List<Tuple<string, int, int, string>>();
            foreach (var v in videos)
            {
                var id = Str(v, "id");
                if (string.IsNullOrEmpty(id)) continue;
                int s = Int(v, "season"), e = Int(v, "episode");
                if (e < 0) e = Int(v, "number");
                if (s < 0 || e < 0) continue;
                list.Add(Tuple.Create(id, s, e, Str(v, "released") ?? Str(v, "firstAired") ?? ""));
            }
            var cur = list.FirstOrDefault(v => v.Item1 == current);
            if (cur == null) return null;
            var special = cur.Item2 == 0;
            var seen = false;
            foreach (var v in list.OrderBy(v => v.Item2).ThenBy(v => v.Item3))
            {
                if (!seen) { seen = v.Item1 == current; continue; }
                if (v.Item2 == 0 && !special) continue;
                if (today != null && v.Item4.Length >= 10 && string.CompareOrdinal(v.Item4.Substring(0, 10), today) > 0) return null;
                return v.Item1;
            }
            return null;
        }

        static readonly Regex CreditsName = new Regex(@"(^|[^a-z])(credits?|end ?credits?|ending|outro|cr[eé]ditos?|encerramento|closing)([^a-z]|$)|^\s*end\s*$", RegexOptions.IgnoreCase);

        /// onde começa o genérico final: capítulo com esse nome, senão a cauda sem falas da legenda, senão os últimos 30 s (2 % até 90 s)
        /// as linhas de quem fez a legenda (e a publicidade dos sites), que ficam muitas vezes no fim do ficheiro, já dentro dos créditos (igual a SubtitleText.MAKER do Android)
        static readonly Regex Maker = new Regex(@"(?i)https?:|www\.|\.(com|org|net|tv)\b|opensubtitles|subscene|addic7ed|subtitles?( and sync(ed)?)? by|subtitles?\s*:|captions? by|captioned|sync(ed|hroni[sz]ed)?(,? .{0,20})? by|corrections? by|translated by|translation\s*:|transcripts? by|ripped by|encoded by|legendas?( e .{0,25})?( por\b|\s*:)|legendado|traduzido por|tradu[cç][aã]o( e .{0,25})?( de| por|\s*:)|revis[aã]o( de| por|\s*:)|sincroni[sz](ado|ação|a[cç][aã]o)( por|\s*:)|subt[ií]tulos( por|\s*:)|traducido por|untertitel( von|\s*:|ung)|übersetzung|sous-titres?( par|\s*:)|traduit par|traduction\s*:", RegexOptions.CultureInvariant);

        /// o fim da última fala a sério (ms), sem as linhas de quem fez a legenda nem as que não têm texto; 0 = nenhuma
        public static long SpeechEnd(IList<Fala> cues)
        {
            if (cues == null || cues.Count == 0) return 0;
            var real = cues.Skip(cues.Count - 200).Where(c => c.Text.Any(char.IsLetter) && !Maker.IsMatch(c.Text)).ToList();
            return (real.Count > 0 ? real : cues).Max(c => c.End);
        }

        /// a da legenda em uso (0 = não se sabe), salvo se duas ou mais das outras concordam (até 6 s) num fim bem mais cedo: então a em uso tem linhas a mais nos créditos
        public static long AgreedEnd(long mine, IList<long> others)
        {
            long best = 0; var most = 1;
            foreach (var a in others.Where(x => x > 0))
            {
                var near = others.Where(x => x > 0 && Math.Abs(x - a) <= 6000).ToList(); var last = near.Max();
                if (near.Count > most || (near.Count == most && most > 1 && last > best)) { most = near.Count; best = last; }
            }
            if (best <= 0) return mine;
            return mine <= 0 || mine - best > 20000 ? best : mine;
        }

        public static CreditsAt CreditsStart(long length, IList<string> names, IList<long> starts, long lastCueEnd)
        {
            if (names != null && starts != null)
                for (var i = 0; i < Math.Min(names.Count, starts.Count); i++)
                {
                    if (!CreditsName.IsMatch(names[i] ?? "")) continue;
                    var st = starts[i];
                    if (st >= length / 2 && length - st >= 10000 && length - st <= 15 * 60000) return new CreditsAt { Ms = st, How = "capítulo" };
                }
            if (lastCueEnd > 0 && lastCueEnd >= length / 2)
            {
                var tail = length - lastCueEnd;
                if (tail >= 45000 && tail <= 8 * 60000) return new CreditsAt { Ms = Math.Min(lastCueEnd + 4000, length - 25000), How = "legenda" };
            }
            return new CreditsAt { Ms = length - Math.Max(30000, Math.Min(90000, length / 50)), How = "fim" };
        }

        // ---------- fontes ----------
        public static Src From(IDictionary<string, object> s, string addon)
        {
            var r = new Src { Addon = addon, Name = (Str(s, "name") ?? "").Replace("\n", " ").Trim(), Title = (Str(s, "title") ?? Str(s, "description") ?? "").Trim() };
            var u = Str(s, "url") ?? "";
            r.Url = u.StartsWith("http") ? u : "";
            if (s.TryGetValue("behaviorHints", out var bh) && bh is IDictionary<string, object> h)
            {
                r.Filename = Str(h, "filename") ?? "";
                if (h.TryGetValue("videoSize", out var vs) && (vs is int || vs is long || vs is double || vs is decimal)) r.Size = Convert.ToInt64(vs, CultureInfo.InvariantCulture);
            }
            if (r.Size <= 0) r.Size = SizeFromText(r.Title);
            if (r.Filename.Length == 0) r.Filename = r.Title.Split('\n')[0].Trim();
            return r;
        }

        static readonly Regex SizeRe = new Regex(@"(\d+(?:[.,]\d+)?)\s*(GiB|GB|MiB|MB)", RegexOptions.IgnoreCase);
        public static long SizeFromText(string t)
        {
            var m = SizeRe.Match(t ?? "");
            if (!m.Success || !double.TryParse(m.Groups[1].Value.Replace(',', '.'), NumberStyles.Float, CultureInfo.InvariantCulture, out var v)) return 0;
            return (long)(v * (m.Groups[2].Value.ToLowerInvariant().StartsWith("g") ? 1073741824.0 : 1048576.0));
        }
        public static int SizeClass(long bytes)
        {
            if (bytes <= 0) return -1;
            var mb = bytes / 1048576;
            return mb < 700 ? 0 : mb < 2048 ? 1 : mb < 5120 ? 2 : mb < 12288 ? 3 : mb < 30720 ? 4 : 5;
        }
        static string Blob(Src s) => (s.Name + " " + s.Title + " " + s.Filename).ToLowerInvariant();
        public static int Height(Src s)
        {
            var t = Blob(s);
            if (t.Contains("2160") || t.Contains("4k") || t.Contains("uhd")) return 2160;
            foreach (var h in new[] { 1440, 1080, 720, 480 }) if (t.Contains(h.ToString())) return h;
            return 0;
        }

        static readonly Regex GroupBracket = new Regex(@"^\s*\[([^\]]{2,24})\]"), GroupDash = new Regex(@"-([A-Za-z0-9]{2,12})(?:\.[A-Za-z0-9]{2,4})?$"),
            NotGroup = new Regex(@"^(\d{3,4}p|x26[45]|hevc|dl|rip|ray)$", RegexOptions.IgnoreCase);
        /// o grupo de lançamento do nome do ficheiro; "" se não há
        public static string Group(Src s)
        {
            var f = s.Filename.Trim().Split('\n')[0].Trim();
            var b = GroupBracket.Match(f);
            if (b.Success) return b.Groups[1].Value.ToLowerInvariant();
            var d = GroupDash.Match(f);
            return d.Success && !NotGroup.IsMatch(d.Groups[1].Value) ? d.Groups[1].Value.ToLowerInvariant() : "";
        }

        static string Tag(Src s, params string[] opts)
        {
            var t = Blob(s).Replace('.', ' ').Replace('-', ' ').Replace('_', ' ');
            return opts.FirstOrDefault(o => t.Contains(o)) ?? "";
        }
        static string SourceTag(Src s) => Tag(s, "remux", "blu ray", "bluray", "web dl", "webdl", "webrip", "hdtv", "bdrip").Replace(" ", "");
        static string CodecTag(Src s) => Tag(s, "x265", "hevc", "h265", "x264", "h264", "av1").Replace("hevc", "x265").Replace("h265", "x265").Replace("h264", "x264");
        static bool Hdr(Src s) { var t = Blob(s); return t.Contains("hdr") || t.Contains("dolby vision") || t.Contains(" dv "); }

        /// nota de parecença (-1 = não serve: outra qualidade ou sem link direto)
        public static int Similarity(Src cur, Src c)
        {
            if (c.Url.Length == 0 || Height(cur) != Height(c)) return -1;
            var s = 0;
            string gc = Group(cur), gd = Group(c);
            if (gc.Length > 0 && gc == gd) s += 40; else if (gc.Length == 0 && gd.Length == 0) s += 20;
            if (cur.Addon == c.Addon) s += 20;
            if (SourceTag(cur).Length > 0 && SourceTag(cur) == SourceTag(c)) s += 15;
            if (CodecTag(cur).Length > 0 && CodecTag(cur) == CodecTag(c)) s += 10;
            if (Hdr(cur) == Hdr(c)) s += 10;
            int a = SizeClass(cur.Size), b = SizeClass(c.Size);
            if (a >= 0 && b >= 0) s += a == b ? 15 : Math.Abs(a - b) == 1 ? 5 : -10;
            return s;
        }

        /// a fonte do episódio seguinte que «é a mesma» (nota mínima 60); null = abre a janela de fontes
        public static Src MatchNext(Src cur, IEnumerable<Src> cands)
        {
            Src best = null; var bs = -1;
            foreach (var c in cands.Where(c => c.Addon == cur.Addon)) { var s = Similarity(cur, c); if (s > bs) { bs = s; best = c; } }
            return bs >= 60 ? best : null;
        }

        public static string Identity(Src s) => s.Addon + "|" + (s.Filename.Length == 0 ? s.Title : s.Filename).ToLowerInvariant().Trim() + "|" + s.Size;

        /// o mesmo ficheiro com o link renovado
        public static Src Refresh(Src cur, IEnumerable<Src> cands)
        {
            var id = Identity(cur);
            Src best = null;
            foreach (var c in cands)
            {
                if (c.Url.Length == 0 || c.Addon != cur.Addon) continue;
                if (Identity(c) != id && !(cur.Filename.Length > 8 && string.Equals(cur.Filename, c.Filename, StringComparison.OrdinalIgnoreCase))) continue;
                if (c.Url != cur.Url) return c;
                best = best ?? c;
            }
            return best;
        }

        /// a próxima fonte da MESMA qualidade ainda não tentada, com bónus para outro addon
        public static Src Fallback(Src cur, IEnumerable<Src> cands, ICollection<string> triedIds, ICollection<string> triedUrls)
        {
            Src best = null; var bs = int.MinValue;
            foreach (var c in cands)
            {
                if (c.Url.Length == 0 || triedUrls.Contains(c.Url) || triedIds.Contains(Identity(c))) continue;
                var s = Similarity(cur, c);
                if (s < 0) continue;
                if (cur.Addon != c.Addon) s += 25;
                if (s > bs) { bs = s; best = c; }
            }
            return best;
        }

        // ---------- áudio ----------
        static readonly string[] Langs = ("portuguese português portugues brazil english inglês ingles japanese japonês spanish español french français german deutsch italian korean chinese russian " +
            "hindi arabic turkish polish dutch swedish por eng jpn spa fre fra ger deu ita kor chi zho rus").Split(' ');
        static readonly Dictionary<string, string> Canon = new[] { "pt portuguese português portugues brazil por", "en english inglês ingles eng", "ja japanese japonês jpn", "es spanish español spa",
            "fr french français fre fra", "de german deutsch ger deu", "it italian ita", "ko korean kor", "zh chinese chi zho", "ru russian rus" }
            .Select(x => x.Split(' ')).SelectMany(x => x.Skip(1).Select(n => new { n, code = x[0] })).ToDictionary(x => x.n, x => x.code);

        public static string LangOfTrackName(string name)
        {
            var t = (name ?? "").ToLowerInvariant();
            foreach (var l in Langs)
                if (Regex.IsMatch(t, "(^|[^a-zà-ú])" + Regex.Escape(l) + "([^a-zà-ú]|$)")) return Canon.TryGetValue(l, out var c) ? c : l;
            return "";
        }
        public static int? PickAudioByPreference(string wanted, IList<string> names)
        {
            if (wanted == null) return null;
            var i = names.IndexOf(wanted);
            if (i >= 0) return i;
            var lang = LangOfTrackName(wanted);
            if (lang.Length == 0) return null;
            for (var k = 0; k < names.Count; k++) if (LangOfTrackName(names[k]) == lang) return k;
            return null;
        }
    }

    /// o cartão do próximo episódio: aparece nos créditos; depois de Cancelar não volta; recuar esconde-o
    public sealed class Gate
    {
        public bool Cancelled, Shown;
        public long MinLenMs = 4 * 60000;
        public enum Change { None, Show, Hide }
        public bool Cancel() { Cancelled = true; var was = Shown; Shown = false; return was; }
        public Change Step(long time, long length, long credits, bool paused, bool enabled)
        {
            if (!enabled || Cancelled || length < MinLenMs) return Shown ? Hide() : Change.None;
            var inside = time >= credits && time <= length + 2000;
            if (Shown) return inside ? Change.None : Hide();
            if (inside && !paused) { Shown = true; return Change.Show; }
            return Change.None;
        }
        Change Hide() { Shown = false; return Change.Hide; }
    }
}
