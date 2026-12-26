using System.Collections.Generic;
using System.Text.RegularExpressions;

namespace FramePlay.Regras
{
    /// Nomes das faixas nos menus: a língua e o formato, nunca «Track 1».
    public static class Faixas
    {
        static readonly Dictionary<string, string> Names = new Dictionary<string, string> { { "pt", "Português" }, { "en", "Inglês" }, { "ja", "Japonês" }, { "es", "Espanhol" }, { "fr", "Francês" },
            { "de", "Alemão" }, { "it", "Italiano" }, { "ko", "Coreano" }, { "zh", "Chinês" }, { "ru", "Russo" }, { "hindi", "Hindi" }, { "arabic", "Árabe" }, { "turkish", "Turco" }, { "polish", "Polaco" },
            { "dutch", "Neerlandês" }, { "swedish", "Sueco" } };
        static readonly Dictionary<string, string> Codecs = new Dictionary<string, string> { { "a52", "AC3" }, { "eac3", "E-AC3" }, { "dts", "DTS" }, { "trhd", "TrueHD" }, { "mlp", "TrueHD" }, { "mp4a", "AAC" },
            { "opus", "Opus" }, { "flac", "FLAC" }, { "mpga", "MP3" }, { "mp3", "MP3" }, { "vorb", "Vorbis" } };
        static readonly Regex Generic = new Regex(@"^\s*(track|faixa|pista)\s*\d+\s*(-\s*)?", RegexOptions.IgnoreCase), Bracket = new Regex(@"\s*-?\s*\[[^\]]*\]\s*$");

        /// a língua (em português) e o título próprio da faixa, se tiver; «fallback N» quando não diz nada
        static string Base(string vlcName, string language, string fallback, int number)
        {
            var name = vlcName ?? "";
            var lang = EpisodeFlow.LangOfTrackName(language);
            if (lang.Length == 0) lang = EpisodeFlow.LangOfTrackName(name);
            Names.TryGetValue(lang, out var label);
            var title = Bracket.Replace(Generic.Replace(name, ""), "").Trim();
            if (title.Length > 0 && EpisodeFlow.LangOfTrackName(title) == lang && lang.Length > 0 && title.Split(' ').Length == 1) title = "";
            if (label == null) return title.Length > 0 ? title : fallback + " " + number;
            return title.Length > 0 ? label + " · " + title : label;
        }

        /// «E-AC3 5.1»; vazio se não se sabe
        public static string Formato(string fourcc, int channels)
        {
            Codecs.TryGetValue((fourcc ?? "").Trim().ToLowerInvariant(), out var codec);
            var ch = channels == 1 ? "1.0" : channels == 2 ? "2.0" : channels == 6 ? "5.1" : channels == 8 ? "7.1" : "";
            return ((codec ?? "") + " " + ch).Trim();
        }

        public static string Audio(string vlcName, string language, string fourcc, int channels, int number)
        {
            var format = Formato(fourcc, channels);
            var b = Base(vlcName, language, "Áudio", number);
            return format.Length > 0 ? b + " · " + format : b;
        }

        public static string Sub(string vlcName, string language, int number) => Base(vlcName, language, "Legenda", number) + " (do vídeo)";
    }
}
