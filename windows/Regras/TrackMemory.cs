using System.Collections.Generic;
using System.Linq;
using System.Text.RegularExpressions;

namespace FramePlay.Regras
{
    /// Porte de mac/Sources/TrackMemory.swift (e TrackMemory.java): áudio e legenda lembrados por série e por perfil, pela língua (nunca pelo número).
    public static class TrackMemory
    {
        public const string SubOff = "off", SubEn = "en", SubTr = "tr", SubPt = "pt";
        static readonly string[] Langs = { "pt", "en", "de", "es", "fr", "it" };

        public static string NormSubLang(string v) { var t = v?.Trim().ToLowerInvariant(); return t != null && Langs.Contains(t) ? t : null; }
        /// escolha do título > perfil > áudio alemão > português
        public static string DecideSubLang(string remembered, string profileLang, string audioKey) =>
            NormSubLang(remembered) ?? NormSubLang(profileLang) ?? (audioKey == "l:de" ? "de" : "pt");
        public static string[] LangChoices(string profileLang, string current)
        {
            var p = NormSubLang(profileLang);
            var second = p == null || p == "pt" ? "de" : p;
            var c = NormSubLang(current);
            return c == null || c == "pt" || c == second ? new[] { "pt", second } : new[] { "pt", second, c };
        }
        public static string Scoped(string profileId, string key) => string.IsNullOrEmpty(profileId) ? key : "p:" + profileId + "|" + key;
        public static string ShortProfile(string profileId)
        {
            var t = new string((profileId ?? "").Where(c => c < 128 && char.IsLetterOrDigit(c)).ToArray());
            return t.Length == 0 ? "-" : t.Substring(0, System.Math.Min(6, t.Length));
        }
        public static string SubLangKey(string seriesOrMovieId) => "slang:" + seriesOrMovieId;

        static string NormName(string n)
        {
            var t = n.ToLowerInvariant().Trim();
            if (t.StartsWith("track ") && t.IndexOf('-') >= 0) t = t.Substring(t.IndexOf('-') + 1).Trim();
            return Regex.Replace(t.Replace("[", "").Replace("]", ""), "[ \t]+", " ").Trim();
        }
        public static string AudioKey(string trackName)
        {
            if (trackName == null) return null;
            var lang = EpisodeFlow.LangOfTrackName(trackName);
            if (lang.Length > 0) return "l:" + lang;
            var n = NormName(trackName);
            return n.Length == 0 ? null : "n:" + n;
        }
        public static int? PickAudio(string key, IList<string> names, int cur)
        {
            if (key == null) return null;
            if (cur >= 0 && cur < names.Count && AudioKey(names[cur]) == key) return cur;
            for (var i = 0; i < names.Count; i++) if (AudioKey(names[i]) == key) return i;
            return null;
        }
        /// série (à mão) > língua do perfil > última escolhida à mão; nunca uma língua que o ficheiro não tem
        public static int? DecideAudio(string seriesKey, string profileLang, string globalKey, IList<string> names, int cur)
        {
            var k = seriesKey != null ? PickAudio(seriesKey, names, cur) : null;
            if (k != null) return k;
            var p = NormSubLang(profileLang);
            if (p != null && (k = PickAudio("l:" + p, names, cur)) != null) return k;
            return seriesKey != null ? null : PickAudio(globalKey, names, cur);
        }
        public static string SubKind(string label)
        {
            var t = label?.ToLowerInvariant().Trim();
            if (string.IsNullOrEmpty(t)) return null;
            if (t == "desativado" || t == "desativada" || t == "off") return SubOff;
            if (t.StartsWith("inglês") || t.StartsWith("ingles") || t.StartsWith("english")) return SubEn;
            if (t.Contains("tradu")) return SubTr;
            return t.StartsWith("português") || t.StartsWith("portugues") || t.StartsWith("pt") ? SubPt : null;
        }
        /// «pt» (a escolha automática) dá null de propósito
        public static int? PickSub(string kind, IList<string> labels)
        {
            if (kind == null || kind == SubPt) return null;
            for (var i = 0; i < labels.Count; i++) if (SubKind(labels[i]) == kind) return i;
            return null;
        }
    }
}
