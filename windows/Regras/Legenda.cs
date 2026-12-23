using System;
using System.Collections.Generic;
using System.Text;
using System.Text.RegularExpressions;

namespace FramePlay.Regras
{
    public sealed class Fala
    {
        public long Start, End;
        public string Text;
    }

    /// Uma legenda descarregada (SRT ou VTT), que a app desenha por cima do vídeo como o Mac: tamanho e atraso mudam na hora.
    public static class Legenda
    {
        static readonly Regex Time = new Regex(@"(?:(\d+):)?(\d{1,2}):(\d{2})[,.](\d{1,3})\s*-->\s*(?:(\d+):)?(\d{1,2}):(\d{2})[,.](\d{1,3})", RegexOptions.Compiled);
        static readonly Regex Tags = new Regex(@"</?[a-zA-Z][^>]*>|\{\\[^}]*\}", RegexOptions.Compiled);

        /// UTF-8 (com ou sem marca), UTF-16 com marca; o resto é o Windows-1252 das legendas antigas
        public static string Decode(byte[] b)
        {
            if (b.Length > 1 && b[0] == 0xFF && b[1] == 0xFE) return Encoding.Unicode.GetString(b, 2, b.Length - 2);
            if (b.Length > 1 && b[0] == 0xFE && b[1] == 0xFF) return Encoding.BigEndianUnicode.GetString(b, 2, b.Length - 2);
            try { return new UTF8Encoding(false, true).GetString(b).TrimStart('\uFEFF'); }
            catch (DecoderFallbackException) { return Encoding.GetEncoding(1252).GetString(b); }
        }

        public static List<Fala> Parse(string text)
        {
            var list = new List<Fala>();
            var lines = text.Replace("\r\n", "\n").Replace('\r', '\n').Split('\n');
            for (var i = 0; i < lines.Length; i++)
            {
                var m = Time.Match(lines[i]);
                if (!m.Success) continue;
                long start = Ms(m, 1), end = Ms(m, 5);
                var body = new StringBuilder();
                while (i + 1 < lines.Length && lines[i + 1].Trim().Length > 0 && !Time.IsMatch(lines[i + 1]))
                    body.Append(Tags.Replace(lines[++i], "").Trim()).Append('\n');
                var t = body.ToString().Trim('\n');
                if (end > start && t.Length > 0) list.Add(new Fala { Start = start, End = end, Text = t });
            }
            list.Sort((a, b) => a.Start.CompareTo(b.Start));
            return list;
        }

        static long Ms(Match m, int g) => (m.Groups[g].Success ? long.Parse(m.Groups[g].Value) * 3600000 : 0) +
            long.Parse(m.Groups[g + 1].Value) * 60000 + long.Parse(m.Groups[g + 2].Value) * 1000 + long.Parse(m.Groups[g + 3].Value.PadRight(3, '0'));

        /// o texto a mostrar no instante t (delay positivo = a legenda aparece mais tarde)
        public static string At(List<Fala> cues, long t, long delay)
        {
            var at = t - delay;
            string s = null;
            foreach (var c in cues)
            {
                if (c.Start > at) break;
                if (at < c.End) s = s == null ? c.Text : s + "\n" + c.Text;
            }
            return s ?? "";
        }
    }
}
