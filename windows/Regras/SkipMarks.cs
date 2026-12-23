using System;
using System.Collections.Generic;
using System.Text.RegularExpressions;

namespace FramePlay.Regras
{
    public struct Trecho { public long From, To; }

    /// Porte de mac/Sources/SkipMarks.swift: resumo só pelo capítulo; abertura pelo capítulo, senão a achada pelo som (motor, ainda não há no Windows).
    public sealed class SkipMarks
    {
        static readonly Regex IntroRx = new Regex(@"^(intro(duction)?|intro start|opening( (credits|titles?|theme|sequence))?|op|main titles?|title (sequence|credits)|titles|theme( song)?|abertura|introdu[cç][aã]o|vorspann|g[eé]n[eé]rique( de d[eé]but)?|cabecera|sigla)$", RegexOptions.IgnoreCase),
            RecapRx = new Regex(@"^(recap|previously( on\b.*)?|last time( on\b.*)?|resumo|anteriormente\b.*|r[uü]ckblick|was bisher geschah|r[eé]sum[eé]|pr[eé]c[eé]demment\b.*|resumen)$", RegexOptions.IgnoreCase);
        public Trecho? Recap, Intro;

        public static SkipMarks Of(IList<string> names, IList<long> starts, long length, Trecho? audioIntro = null)
        {
            var r = new SkipMarks();
            if (names != null && starts != null && length >= 4 * 60000)
                for (var k = 0; k < Math.Min(names.Count, starts.Count) - 1; k++)
                {
                    var n = (names[k] ?? "").Trim();
                    long a = starts[k], b = starts[k + 1], d = b - a;
                    if (d < 8000 || a > length * 2 / 5) continue;
                    if (r.Recap == null && d <= 300000 && RecapRx.IsMatch(n)) r.Recap = new Trecho { From = a, To = b };
                    else if (r.Intro == null && d <= 150000 && IntroRx.IsMatch(n)) r.Intro = new Trecho { From = a, To = b };
                }
            r.Intro = r.Intro ?? audioIntro;
            return r;
        }
    }
}
