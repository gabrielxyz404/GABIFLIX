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
