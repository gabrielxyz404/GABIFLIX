// Lógica sem janelas: limpeza de texto para os registos, leitura da release, JSON e pasta de dados.
using System;
using System.Collections.Generic;
using System.IO;
using System.Text.RegularExpressions;
using System.Web.Script.Serialization;

namespace FramePlay
{
    static class Json
    {
        public static Dictionary<string, object> Obj(string s)
        {
            try { return new JavaScriptSerializer { MaxJsonLength = int.MaxValue }.DeserializeObject(s) as Dictionary<string, object>; }
            catch { return null; }
        }
        public static string Text(object o) => new JavaScriptSerializer().Serialize(o);
        public static string Str(this Dictionary<string, object> d, string k) => d != null && d.TryGetValue(k, out var v) && v != null ? Convert.ToString(v, System.Globalization.CultureInfo.InvariantCulture) : "";
        public static long Num(this Dictionary<string, object> d, string k) => long.TryParse(d.Str(k).Split('.')[0], out var n) ? n : 0;
        public static IEnumerable<object> List(this Dictionary<string, object> d, string k) => d != null && d.TryGetValue(k, out var v) && v is object[] a ? a : new object[0];
    }

    /// Os MESMOS padrões de mac/Sources/ReportSanitizer.swift: nada de endereços, chaves, e-mails ou nomes de ficheiro nos registos.
    static class Sanitizer
    {
        static readonly string[][] Rules =
        {
            new[] { @"(?i)\bmagnet:\?\S+", "<url>" },
            new[] { @"(?i)\b[a-z][a-z0-9+.-]{1,15}://[^\s""'<>]+", "<url>" },
            new[] { @"(?i)\b(?:[a-z0-9-]+\.)+(?:com|net|org|io|tv|me|cc|to|xyz|app|dev|co|info|stream|link|club|ru|de|fr|pt|br|eu|us|uk|biz|top|site|online|cloud)(?::\d+)?/[^\s""'<>]*", "<url>" },
            new[] { @"(?i)\b(authorization|proxy-authorization)\b(\s*[:=]\s*)(?:(?:bearer|basic|token)\s+)?[^\s""',;]+", "$1$2<segredo>" },
            new[] { @"(?i)\bbearer\s+[A-Za-z0-9._~+/=-]{8,}", "Bearer <segredo>" },
            new[] { @"(?i)(\b[\w.-]*(?:api[_-]?key|apikey|auth[_-]?key|authkey|access[_-]?token|refresh[_-]?token|token|secret|passw(?:or)?d|pwd|passkey|credential|cookie|session[_-]?id|signature|debrid|torbox|premiumize|offcloud|putio)[\w.-]*|\b(?:key|auth|sig|sid|username|login))(""?\s*[:=]\s*""?)[^\s""',;&|}\]]+", "$1$2<segredo>" },
            new[] { @"(?<![\w/])[\w.%+~-]+:[^\s@/]+@(?=[\w-]+\.)", "<credenciais>@" },
            new[] { @"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+", "<email>" },
            new[] { @"(?<![\w.])(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}(?![\w.]*\d)", "<ip>" },
            new[] { @"(?i)(?<![\w:])(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}(?![\w:])", "<ip>" },
            new[] { @"(?i)[A-Z]:\\Users\\[^\\\s""']+", @"C:\Users\<utilizador>" },
            new[] { @"(?i)[A-Za-z0-9_.()\[\]-]+\.(mkv|mp4|avi|srt|ass|ssa|vtt|sub|m4v|webm|ts|mov|wmv|flv|m2ts)\b", "<arquivo>" },
            new[] { @"(?i)\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b", "<token>" },
            new[] { @"\b(?=[A-Za-z0-9_-]*\d)(?=[A-Za-z0-9_-]*[A-Za-z])[A-Za-z0-9_-]{20,}\b", "<token>" },
            new[] { @"(?i)\b[0-9a-f]{32,}\b", "<token>" },
        };
        public static string Clean(string s)
        {
            foreach (var r in Rules) s = Regex.Replace(s ?? "", r[0], r[1]);
            return s;
        }
    }

    static class Data
    {
        public static string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "FramePlay");
        static readonly object Gate = new object();
        public static void Log(string line)
        {
            lock (Gate)
                try
                {
                    Directory.CreateDirectory(Dir);
                    var f = Path.Combine(Dir, "app.log");
                    if (File.Exists(f) && new FileInfo(f).Length > 1 << 20) File.Delete(f);
                    File.AppendAllText(f, DateTime.UtcNow.ToString("HH:mm:ss.fff ") + Sanitizer.Clean(line) + "\r\n");
                }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
        }
        public static Dictionary<string, object> Read(string name)
        {
            try { return Json.Obj(File.ReadAllText(Path.Combine(Dir, name))); }
            catch (IOException) { return null; }
            catch (UnauthorizedAccessException) { return null; }
        }
        public static void Write(string name, object o)
        {
            try { Directory.CreateDirectory(Dir); File.WriteAllText(Path.Combine(Dir, name), Json.Text(o)); }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
        public static void Delete(string name) { try { File.Delete(Path.Combine(Dir, name)); } catch (IOException) { } }
    }

    static class Args
    {
        public static string[] All = new string[0];
        public static string Get(string name) { var i = Array.IndexOf(All, name); return i >= 0 && i + 1 < All.Length ? All[i + 1] : null; }
        public static bool Has(string name) => Array.IndexOf(All, name) >= 0;
    }
}
