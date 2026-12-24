using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;

namespace FramePlay
{
    /// Os textos do leitor e da janela na língua da app. O código continua todo em português: traduz-se só no momento de mostrar (Textos.T(s)), por isso nada do que o
    /// leitor decide pelos nomes muda. Igual a Textos.java (a tabela é a mesma: tools/textos/leitor.txt). Sem tradução fica o próprio texto.
    static class Textos
    {
        static readonly string[] Linguas = { "pt", "en", "es", "fr", "de" };
        static readonly object Porta = new object();
        static string lingua, carregada = "pt";
        static Dictionary<string, string> exatos = new Dictionary<string, string>();
        static List<string[][]> modelos = new List<string[][]>();
        static readonly Dictionary<string, string> cache = new Dictionary<string, string>();

        static bool Teste => Args.Has("--test-data");
        /// a última que o site pediu; no primeiro arranque, a do Windows. Nos testes: português, ou a de --test-lang
        public static string Lingua => lingua ?? (lingua = Teste ? Args.Get("--test-lang") ?? "pt" :
            Boa(Data.Read("lingua.json").Str("l")) ?? Boa(System.Globalization.CultureInfo.CurrentUICulture.TwoLetterISOLanguageName) ?? "pt");
        static string Boa(string l) => Array.IndexOf(Linguas, l) >= 0 ? l : null;

        /// a língua que o site está a usar; true se mudou (o menu da janela desenha-se de novo)
        public static bool Usar(string l)
        {
            if (Teste || Boa(l) == null) return false;
            var mudou = l != Lingua;
            if (mudou || Data.Read("lingua.json") == null) { lingua = l; Data.Write("lingua.json", new { l }); }
            return mudou;
        }

        public static string T(string s)
        {
            if (string.IsNullOrEmpty(s) || Lingua == "pt") return s;
            lock (Porta)
            {
                Carregar();
                if (cache.TryGetValue(s, out var r)) return r;
                r = Traduzir(s, 0);
                if (r == null) { r = s; if (Teste && Regex.IsMatch(s, @"\p{L}{3}")) Data.Log("TEXTO SEM TRADUÇÃO: " + s); }
                if (Lingua == "en") r = Regex.Replace(r, @"(\d),(\d)", "$1.$2");
                if (cache.Count > 500) cache.Clear();
                return cache[s] = r;
            }
        }

        /// os textos sem partes variáveis, para o leitor.html («{}» em português)
        public static Dictionary<string, string> ParaPagina() { lock (Porta) { if (Lingua != "pt") Carregar(); return Lingua == "pt" ? new Dictionary<string, string>() : exatos; } }

        static void Carregar()
        {
            if (carregada == Lingua) return;
            carregada = Lingua;
            cache.Clear();
            using (var r = new StreamReader(typeof(Textos).Assembly.GetManifestResourceStream("leitor-textos.json"))) Tabela(Json.Obj(r.ReadToEnd()), Lingua);
        }

        static void Tabela(Dictionary<string, object> o, string l)
        {
            exatos = new Dictionary<string, string>(); modelos = new List<string[][]>();
            var k = o.List("linguas").ToList().IndexOf(l);
            if (k < 0) return;
            foreach (var x in (Dictionary<string, object>)o["textos"])
            {
                var tr = (string)((object[])x.Value)[k];
                if (x.Key.Contains("{}")) modelos.Add(new[] { Partes(x.Key), Partes(tr) }); else exatos[x.Key] = tr;
            }
            modelos = modelos.OrderByDescending(m => Fixo(m[0])).ToList();   // o modelo com mais texto fixo primeiro
        }
        static string[] Partes(string s) => s.Split(new[] { "{}" }, StringSplitOptions.None);
        static int Fixo(string[] p) => p.Sum(x => x.Length);

        /// null = a tabela não o tem
        static string Traduzir(string s, int fundo)
        {
            var c = s.Trim();
            if (c.Length == 0) return null;
            if (!exatos.TryGetValue(c, out var r)) exatos.TryGetValue(s, out r);
            if (fundo < 4)
            {
                if (r == null) foreach (var m in modelos) if ((r = Casar(c, m, fundo)) != null) break;
                // várias linhas, ou colunas separadas por espaços (a lista de atalhos): bocado a bocado
                if (r == null) r = AosBocados(c, c.Contains("\n") ? "\n" : "  ", fundo);
                // o tempo que se junta ao fim ("A ouvir o filme… 12 s") e a frase a meio de outra, com a primeira letra pequena
                if (r == null) { var f = Regex.Match(c, @" \d+ s$"); if (f.Success) { r = Traduzir(c.Substring(0, f.Index), fundo + 1); if (r != null) r += f.Value; } }
                if (r == null && char.IsLower(c[0])) { r = Traduzir(char.ToUpperInvariant(c[0]) + c.Substring(1), fundo + 1); if (r != null && carregada != "de") r = char.ToLowerInvariant(r[0]) + r.Substring(1); }
            }
            var i = s.IndexOf(c, StringComparison.Ordinal);
            return r == null ? null : s.Substring(0, i) + r + s.Substring(i + c.Length);
        }

        static string AosBocados(string s, string sep, int fundo)
        {
            var p = s.Split(new[] { sep }, StringSplitOptions.None);
            if (p.Length < 2) return null;
            var t = p.Select(x => Traduzir(x, fundo + 1)).ToList();
            return t.All(x => x == null) ? null : string.Join(sep, p.Select((x, i) => t[i] ?? x));
        }

        static string Casar(string s, string[][] m, int fundo)
        {
            var p = m[0];
            var fim = p.Length - 1;
            if (s.Length < Fixo(p) || !s.StartsWith(p[0], StringComparison.Ordinal) || !s.EndsWith(p[fim], StringComparison.Ordinal)) return null;
            int at = p[0].Length, ate = s.Length - p[fim].Length;
            var b = new StringBuilder(m[1][0]);
            for (var i = 1; i <= fim; i++)
            {
                var n = i == fim ? ate : s.IndexOf(p[i], at, StringComparison.Ordinal);
                if (n < at || n > ate) return null;
                var x = s.Substring(at, n - at);
                b.Append(Traduzir(x, fundo + 1) ?? x).Append(m[1][i]);
                at = n + p[i].Length;
            }
            return b.ToString();
        }
    }
}
