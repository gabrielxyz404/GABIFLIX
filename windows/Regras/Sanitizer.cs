using System.Text.RegularExpressions;

namespace FramePlay
{
    /// Os MESMOS padrões de mac/Sources/ReportSanitizer.swift: nada de endereços, chaves, e-mails ou nomes de ficheiro nos registos.
    public static class Sanitizer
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
            new[] { @"(?i)(?<![\w:])(?=[^\s]*\d)(?:[0-9a-f]{1,4}:){1,7}:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?(?![\w:])", "<ip>" },
            new[] { @"(?i)(?<![\w:])(?:[0-9a-f]{2}:){5}[0-9a-f]{2}(?![\w:])", "<mac>" },
            new[] { @"/Users/[^/\s""']+", "/Users/<utilizador>" },
            new[] { @"/home/[^/\s""']+", "/home/<utilizador>" },
            new[] { @"/Volumes/[^/\s""']+", "/Volumes/<volume>" },
            new[] { @"(?i)[A-Z]:\\Users\\[^\\\s""']+", @"C:\Users\<utilizador>" },
            new[] { @"(?<=/storage/)(?!emulated\b|self\b)[A-Za-z0-9-]{4,}", "<cartao>" },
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
}
