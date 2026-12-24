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

        static async Task Run(Form owner, bool silent)
        {
            ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
            var test = Args.Get("--test-release");
            var urls = test != null ? new[] { test } : new[] { "FramePlay", "GABIFLIX" }.Select(r => "https://api.github.com/repos/gabrielxyz404/" + r + "/releases/tags/windows").ToArray();
            using (var http = new HttpClient { Timeout = TimeSpan.FromMinutes(10) })
            {
                http.DefaultRequestHeaders.UserAgent.ParseAdd("FramePlay");
                System.Collections.Generic.Dictionary<string, object> rel = null;
                foreach (var u in urls)
                {
                    var r = await http.GetAsync(u);
                    if (r.IsSuccessStatusCode) { rel = Json.Obj(await r.Content.ReadAsStringAsync()); break; }
                }
                var body = rel.Str("body");
                var m = Regex.Match(rel.Str("name") + " " + body, @"build\s+1\.0\.(\d+)");
                var asset = rel.List("assets").OfType<System.Collections.Generic.Dictionary<string, object>>().FirstOrDefault(a => a.Str("name") == Asset);
                if (!m.Success || asset == null) { Data.Log("atualização: sem release"); if (!silent) Tell(owner, "Não foi possível procurar atualizações agora."); return; }
                var latest = int.Parse(m.Groups[1].Value);
                if (latest <= Current.Build) { Data.Log("atualização: já é a mais recente"); if (!silent) Tell(owner, "Já tens a versão mais recente (" + Shown + ")."); return; }

                var url = asset.Str("browser_download_url");
                var sha = Regex.Match(asset.Str("digest") + "\n" + body, @"sha256:\s*([0-9a-fA-F]{64})").Groups[1].Value;
                var trusted = url.StartsWith("https://github.com/gabrielxyz404/", StringComparison.OrdinalIgnoreCase) || test != null;
                if (sha.Length != 64 || !trusted) { Data.Log("atualização: release sem soma ou com endereço estranho; recusada"); return; }
                if (!Args.Has("--test-update-yes") &&
                    MessageBox.Show(owner, Textos.T("Está disponível uma nova atualização. O FramePlay descarrega, instala e abre sozinho.\n\nAtualizar agora?"), Textos.T("Nova versão do FramePlay"), MessageBoxButtons.YesNo) != DialogResult.Yes) return;

                var dir = Path.Combine(Data.Dir, "updates");
                if (Directory.Exists(dir)) try { Directory.Delete(dir, true); } catch (IOException) { } catch (UnauthorizedAccessException) { }
                dir = Path.Combine(dir, Guid.NewGuid().ToString("N"));
                Directory.CreateDirectory(dir);
                var file = Path.Combine(dir, Asset);
                using (var wait = Progress(owner))
                {
                    using (var src = await http.GetStreamAsync(url))
                    using (var dst = File.Create(file)) await src.CopyToAsync(dst);
                    string got;
                    using (var h = SHA256.Create())
                    using (var f = File.OpenRead(file)) got = BitConverter.ToString(h.ComputeHash(f)).Replace("-", "");
                    if (!got.Equals(sha, StringComparison.OrdinalIgnoreCase))
                    {
                        File.Delete(file);
                        Data.Log("atualização: SHA-256 não confere; apagada");
                        wait.Close();
                        Tell(owner, "A atualização descarregada não confere (ficheiro alterado ou incompleto).");
                        return;
                    }
                }
                Data.Log("atualização: conferida, a instalar o build " + latest);
                Process.Start(new ProcessStartInfo(file, "/SILENT /SUPPRESSMSGBOXES /NORESTART /relaunch") { UseShellExecute = false });
                Application.Exit();
            }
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
