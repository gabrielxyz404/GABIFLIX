// Atualização a partir da release «windows» do repositório (como o Mac faz com a dele): confere o build e o SHA-256 antes de correr o instalador.
using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace FramePlay
{
    static class Updater
    {
        const string Asset = "FramePlay-Setup.exe";
        static bool busy;
        // o aviso desenhado pela página (ui/js/aviso.js): quem mostra, o que a própria app leu da publicação e a transferência em curso
        static bool webOwns, webBusy;
        static int askedBuild;
        static Release webRelease;
        static long webDone;

        sealed class Release { public int Latest; public string Url, Sha, Version, Body; public long Size; }
        public static Version Current => typeof(Updater).Assembly.GetName().Version;
        public static string Shown => Current.Major + "." + Current.Minor;

        public static async void Check(Form owner, bool silent)
        {
            if (busy) return;
            busy = true;
            try { await Run(owner, silent); }
            catch (Exception e)
            {
                Data.Log("atualização: falhou (" + e.GetType().Name + ") " + e.Message);
                if (!silent) Tell(owner, "Não foi possível atualizar.\nVerifica a ligação à internet e tenta de novo.");
            }
            finally { busy = false; }
        }

        static void Tell(Form owner, string text) { if (!Args.Has("--test-update-yes")) MessageBox.Show(owner, Textos.T(text), "FramePlay"); }

        static HttpClient Client()
        {
            ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
            var http = new HttpClient { Timeout = TimeSpan.FromMinutes(10) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("FramePlay");
            return http;
        }

        /// a publicação «windows»; null sem publicação. Sem soma ou com endereço estranho vem com Url == null (recusada)
        static async Task<Release> Read(HttpClient http)
        {
            var test = Args.Get("--test-release");
            var urls = test != null ? new[] { test } : new[] { "FramePlay", "GABIFLIX" }.Select(r => "https://api.github.com/repos/gabrielxyz404/" + r + "/releases/tags/windows").ToArray();
            System.Collections.Generic.Dictionary<string, object> rel = null;
            foreach (var u in urls)
            {
                var r = await http.GetAsync(u);
                if (r.IsSuccessStatusCode) { rel = Json.Obj(await r.Content.ReadAsStringAsync()); break; }
            }
            var body = rel.Str("body");
            var m = Regex.Match(rel.Str("name") + " " + body, @"build\s+1\.0\.(\d+)");
            var asset = rel.List("assets").OfType<System.Collections.Generic.Dictionary<string, object>>().FirstOrDefault(a => a.Str("name") == Asset);
            if (!m.Success || asset == null) return null;
            var url = asset.Str("browser_download_url");
            var sha = Regex.Match(asset.Str("digest") + "\n" + body, @"sha256:\s*([0-9a-fA-F]{64})").Groups[1].Value;
            var trusted = url.StartsWith("https://github.com/gabrielxyz404/", StringComparison.OrdinalIgnoreCase) || test != null;
            return new Release
            {
                Latest = int.Parse(m.Groups[1].Value), Url = sha.Length == 64 && trusted ? url : null, Sha = sha, Size = asset.Num("size"), Body = body,
                Version = Regex.Match(body, @"Vers[ãa]o\s+(\d+(?:\.\d+)+)").Groups[1].Value
            };
        }

        /// transfere o instalador e confere o tamanho e o SHA-256; null (e apagado) se não conferem
        static async Task<string> Download(HttpClient http, Release release, Action<long> progress)
        {
            var dir = Path.Combine(Data.Dir, "updates");
            if (Directory.Exists(dir)) try { Directory.Delete(dir, true); } catch (IOException) { } catch (UnauthorizedAccessException) { }
            dir = Path.Combine(dir, Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(dir);
            var file = Path.Combine(dir, Asset);
            using (var res = await http.GetAsync(release.Url, HttpCompletionOption.ResponseHeadersRead))
            {
                res.EnsureSuccessStatusCode();
                using (var src = await res.Content.ReadAsStreamAsync())
                using (var dst = File.Create(file))
                {
                    var buffer = new byte[65536];
                    long done = 0;
                    var clock = Stopwatch.StartNew();
                    int n;
                    while ((n = await src.ReadAsync(buffer, 0, buffer.Length)) > 0)
                    {
                        await dst.WriteAsync(buffer, 0, n);
                        done += n;
                        if (progress != null && clock.ElapsedMilliseconds >= 200) { progress(done); clock.Restart(); }
                    }
                }
            }
            string got;
            using (var h = SHA256.Create())
            using (var f = File.OpenRead(file)) got = BitConverter.ToString(h.ComputeHash(f)).Replace("-", "");
            if (got.Equals(release.Sha, StringComparison.OrdinalIgnoreCase) && (release.Size <= 0 || new FileInfo(file).Length == release.Size)) return file;
            File.Delete(file);
            Data.Log("atualização: SHA-256 não confere (ficheiro alterado ou incompleto); apagado");
            return null;
        }

        static void Install(string file, int latest)
        {
            Data.Log("atualização: conferida, a instalar o build " + latest);
            Process.Start(new ProcessStartInfo(file, "/SILENT /SUPPRESSMSGBOXES /NORESTART /relaunch") { UseShellExecute = false });
            Application.Exit();
        }

        static async Task Run(Form owner, bool silent)
        {
            using (var http = Client())
            {
                var release = await Read(http);
                if (release == null) { Data.Log("atualização: sem release"); if (!silent) Tell(owner, "Não foi possível procurar atualizações agora."); return; }
                if (release.Latest <= Current.Build) { Data.Log("atualização: já é a mais recente"); if (!silent) Tell(owner, "Já tens a versão mais recente (" + Shown + ")."); return; }
                if (release.Url == null) { Data.Log("atualização: release sem soma ou com endereço estranho; recusada"); return; }
                if (!Args.Has("--test-update-yes"))
                {
                    // o diálogo nativo é o recurso: ao abrir, dá à página uns segundos para dizer que é ela que avisa
                    if (silent) { await Task.Delay(10000); if (webOwns) return; askedBuild = release.Latest; }
                    if (MessageBox.Show(owner, Textos.T("Está disponível uma nova atualização. O FramePlay descarrega, instala e abre sozinho.\n\nAtualizar agora?"), Textos.T("Nova versão do FramePlay"), MessageBoxButtons.YesNo) != DialogResult.Yes) return;
                }
                string file;
                using (var wait = Progress(owner))
                {
                    file = await Download(http, release, null);
                    if (file == null)
                    {
                        wait.Close();
                        Tell(owner, "A atualização descarregada não confere (ficheiro alterado ou incompleto).");
                        return;
                    }
                }
                Install(file, release.Latest);
            }
        }

        // ---------- o aviso desenhado pela página ----------
        static object WebProgress() => new { state = "progress", build = webRelease?.Latest ?? 0, done = webDone, total = webRelease?.Size ?? 0 };

        public static async void WebCheck(string lang, Action<object> say)
        {
            webOwns = true;
            if (webBusy) { say(WebProgress()); return; }
            Release release = null;
            try { using (var http = Client()) release = await Read(http); }
            catch (Exception e) { Data.Log("atualização: falhou (" + e.GetType().Name + ") " + e.Message); }
            if (webBusy) return;
            if (release == null) { say(new { state = "nocheck" }); return; }
            if (release.Latest <= Current.Build) { webRelease = null; say(new { state = "none" }); return; }
            if (release.Url == null) { Data.Log("atualização: release sem soma ou com endereço estranho; recusada"); say(new { state = "nocheck" }); return; }
            if (release.Latest == askedBuild) return;   // já respondeu ao diálogo nativo: não se pergunta duas vezes
            webRelease = release;
            say(new { state = "offer", build = release.Latest, version = release.Version, size = release.Size, notes = Notes(release.Body, lang) });
        }

        /// «Atualizar» na página. free: não há vídeo à frente (nunca fecha a app a meio de um)
        public static async void WebStart(Action<object> say, Func<Task<bool>> free)
        {
            if (webBusy) { say(WebProgress()); return; }
            var release = webRelease;
            if (release == null || busy) { say(new { state = "error" }); return; }
            busy = webBusy = true;
            webDone = 0;
            try
            {
                using (var http = Client())
                {
                    var file = await Download(http, release, done => { webDone = done; say(WebProgress()); });
                    if (file == null) { say(new { state = "error" }); return; }
                    while (!await free()) await Task.Delay(3000);
                    say(new { state = "installing" });
                    Install(file, release.Latest);
                }
            }
            catch (Exception e)
            {
                Data.Log("atualização: falhou (" + e.GetType().Name + ") " + e.Message);
                say(new { state = "error" });
            }
            finally { busy = webBusy = false; }
        }

        /// as novidades escondidas no corpo da publicação («<!-- novidades», uma linha «pt: …» por novidade, no máximo 3); sem a língua pedida, o inglês
        static string[] Notes(string body, string lang)
        {
            var block = Regex.Match(body, @"<!-- novidades(.*?)-->", RegexOptions.Singleline).Groups[1].Value;
            Func<string, string[]> lines = l => block.Split('\n').Select(x => x.Trim()).Where(x => x.StartsWith(l + ":", StringComparison.Ordinal))
                .Select(x => x.Substring(l.Length + 1).Trim()).Where(x => x.Length > 0).Take(3).ToArray();
            var own = lines(lang);
            return own.Length == 0 && lang != "pt" ? lines("en") : own;
        }

        static Form Progress(Form owner)
        {
            var f = new Form { Text = "FramePlay", ClientSize = new Size(360, 90), FormBorderStyle = FormBorderStyle.FixedDialog, MaximizeBox = false, MinimizeBox = false, StartPosition = FormStartPosition.CenterScreen };
            f.Controls.Add(new ProgressBar { Style = ProgressBarStyle.Marquee, Dock = DockStyle.Bottom });
            f.Controls.Add(new Label { Text = Textos.T("A descarregar a atualização…"), Dock = DockStyle.Fill, TextAlign = ContentAlignment.MiddleCenter });
            f.Show(owner);
            return f;
        }
    }
}
