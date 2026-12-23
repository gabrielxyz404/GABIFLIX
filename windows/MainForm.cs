// A janela do FramePlay: a UI web (a mesma do Mac e do telemóvel) num WebView2 e a ponte nativa. Espelha mac/Sources/main.swift.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace FramePlay
{
    sealed class MainForm : Form
    {
        static readonly Color Dark = Color.FromArgb(11, 11, 15);
        const string SiteNew = "https://gabrielxyz404.github.io/FramePlay/", SiteOld = "https://gabrielxyz404.github.io/GABIFLIX/";
        // teto da cache em disco (capas e ficheiros da UI), igual em todos os PCs; o WebView2 apaga as mais antigas ao chegar aqui
        const int DiskCacheBytes = 200 * 1024 * 1024;

        readonly WebView2 web = new WebView2 { Dock = DockStyle.Fill, DefaultBackgroundColor = Dark };
        Splash splash;
        readonly Caption caption = new Caption();
        readonly TopEdge topEdge = new TopEdge();
        PlayerForm player;
        Uri app;                    // endereço da UI: só esta origem (e esta pasta) fala com a ponte
        string bridgeId;
        DateTime lastOpen = DateTime.MinValue;
        readonly Timer playing = new Timer { Interval = 10000 };
        string playingName = "", playingTitle = "";
        bool leftoverTried, fullscreen;
        FormWindowState stateBefore;
        Rectangle boundsBefore;
        Size normalSize, normalClient;   // o último tamanho em janela (nem maximizada nem minimizada)
        int crashes;
        DateTime crashSince;

        [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int attr, ref int value, int size);
        [DllImport("user32.dll")] static extern IntPtr GetSystemMenu(IntPtr h, bool revert);
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern bool AppendMenu(IntPtr menu, int flags, int id, string text);
        [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr h);
        const int WM_SYSCOMMAND = 0x112, WM_DPICHANGED = 0x02E0, CmdUpdate = 0x1000, CmdShortcuts = 0x1010, CmdAbout = 0x1020, CmdDiag = 0x1030;

        public MainForm()
        {
            Text = "FramePlay";
            BackColor = Dark;
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            AutoScaleMode = AutoScaleMode.Dpi;
            RestoreWindow();
            Controls.Add(web);
            Controls.Add(caption);
            Controls.Add(topEdge);
            ShowSplash();
            Activated += (s, e) => caption.Active = true;
            Deactivate += (s, e) => caption.Active = false;
            playing.Tick += (s, e) => TellPlaying(true);
            Shown += async (s, e) => await Start();
            Resize += (s, e) => Rest();
            FormClosing += (s, e) => { player?.Close(); SaveWindow(); };
        }

        // ---------- janela ----------
        protected override void OnHandleCreated(EventArgs e)
        {
            base.OnHandleCreated(e);
            DarkTitle(Handle);
            var menu = GetSystemMenu(Handle, false);   // menu do ícone (Alt+Espaço): o que no Mac está na barra de menus
            AppendMenu(menu, 0x800, 0, null);
            AppendMenu(menu, 0, CmdUpdate, "Procurar atualizações…");
            AppendMenu(menu, 0, CmdShortcuts, "Atalhos do teclado");
            AppendMenu(menu, 0, CmdDiag, "Copiar informações do PC");
            AppendMenu(menu, 0, CmdAbout, "Sobre o FramePlay");
            SetMinimum();
        }

        public static void DarkTitle(IntPtr h)
        {
            int dark = 1, caption = Dark.R | Dark.G << 8 | Dark.B << 16, border = caption;
            DwmSetWindowAttribute(h, 20, ref dark, 4);      // barra escura
            DwmSetWindowAttribute(h, 35, ref caption, 4);   // barra com a cor do fundo da app
            DwmSetWindowAttribute(h, 34, ref border, 4);
        }

        protected override void WndProc(ref Message m)
        {
            if (m.Msg == WM_SYSCOMMAND)
            {
                var cmd = (int)(m.WParam.ToInt64() & 0xFFF0);
                if (cmd == CmdUpdate) { Updater.Check(this, false); return; }
                if (cmd == CmdShortcuts) { ShowShortcuts(); return; }
                if (cmd == CmdDiag) { CopyDiagnostics(); return; }
                if (cmd == CmdAbout) { MessageBox.Show(this, "FramePlay " + Updater.Shown, "Sobre o FramePlay"); return; }
            }
            if (m.Msg == Win32.WM_NCCALCSIZE && m.WParam != IntPtr.Zero && !fullscreen) { NoCaption(ref m); return; }
            base.WndProc(ref m);
            if (m.Msg == WM_DPICHANGED && !fullscreen) { SetMinimum(); PlaceOverlays(); }   // outro monitor, outra escala
        }

        /// tira só a barra de título: as bordas de redimensionar, a sombra, os cantos e as animações do Windows ficam
        void NoCaption(ref Message m)
        {
            var top = ((Win32.RECT)Marshal.PtrToStructure(m.LParam, typeof(Win32.RECT))).Top;
            base.WndProc(ref m);
            var r = (Win32.RECT)Marshal.PtrToStructure(m.LParam, typeof(Win32.RECT));
            // maximizada, o Windows põe a moldura fora do ecrã: a página começa por baixo dela
            var dpi = (uint)DeviceDpi;
            r.Top = Win32.IsZoomed(Handle) ? top + Win32.GetSystemMetricsForDpi(33, dpi) + Win32.GetSystemMetricsForDpi(92, dpi) : top;
            Marshal.StructureToPtr(r, m.LParam, false);
        }

        // O WinForms guarda o tamanho em janela pela área de cliente e, ao restaurar, volta a somar-lhe uma barra de título que aqui não existe:
        // a janela crescia 31 px a cada maximizar ou minimizar. Repõe-se o tamanho que ela tinha mesmo.
        protected override void SetBoundsCore(int x, int y, int width, int height, BoundsSpecified specified)
        {
            if (!fullscreen && !normalSize.IsEmpty && new Size(width, height) == SizeFromClientSize(normalClient)) { width = normalSize.Width; height = normalSize.Height; }
            base.SetBoundsCore(x, y, width, height, specified);
        }

        protected override void OnResize(EventArgs e)
        {
            if (IsHandleCreated && !fullscreen && !Win32.IsZoomed(Handle) && !Win32.IsIconic(Handle)) { normalSize = Size; normalClient = ClientSize; }
            base.OnResize(e);
        }

        protected override void OnLayout(LayoutEventArgs e) { base.OnLayout(e); PlaceOverlays(); }

        void PlaceOverlays()
        {
            if (caption == null || !IsHandleCreated) return;
            var size = caption.Wanted;
            caption.Visible = !fullscreen;
            topEdge.Visible = !fullscreen && !Win32.IsZoomed(Handle);
            caption.SetBounds(ClientSize.Width - size.Width, 0, size.Width, size.Height);
            topEdge.SetBounds(0, 0, Math.Max(0, ClientSize.Width - size.Width), (int)Math.Round(5 * DeviceDpi / 96f));
            topEdge.BringToFront();
            caption.BringToFront();
            caption.Redraw();
        }

        void SetMinimum()
        {
            // 860x560 como no Mac, sem passar da área de trabalho (1366x768 a 150 %)
            var area = Screen.FromHandle(Handle).WorkingArea;
            float s = DeviceDpi / 96f;
            MinimumSize = new Size(Math.Min((int)(860 * s), area.Width), Math.Min((int)(560 * s), area.Height));
        }

        void RestoreWindow()
        {
            var w = Data.Read("window.json");
            if (w != null)
            {
                var r = new Rectangle((int)w.Num("x"), (int)w.Num("y"), (int)w.Num("w"), (int)w.Num("h"));
                var title = new Rectangle(r.X, r.Y, r.Width, 32);
                // só se a barra de título ainda estiver num monitor que existe (um monitor desligado não pode esconder a janela)
                if (r.Width > 200 && r.Height > 200 && Screen.AllScreens.Any(s => Rectangle.Intersect(s.WorkingArea, title).Width > 100))
                {
                    StartPosition = FormStartPosition.Manual;
                    Bounds = r;
                    if (w.Str("max") == "True") WindowState = FormWindowState.Maximized;
                    return;
                }
            }
            var area = Screen.PrimaryScreen.WorkingArea;
            float scale;
            using (var g = Graphics.FromHwnd(IntPtr.Zero)) scale = g.DpiX / 96f;
            // primeira vez: 80 % do ecrã, centrada (nunca abaixo do mínimo nem maior que o ecrã)
            Size = new Size(Math.Min(area.Width, Math.Max((int)(860 * scale), area.Width * 4 / 5)), Math.Min(area.Height, Math.Max((int)(560 * scale), area.Height * 4 / 5)));
            StartPosition = FormStartPosition.CenterScreen;
        }

        void SaveWindow()
        {
            var normal = fullscreen ? boundsBefore : NormalBounds();
            var max = (fullscreen ? stateBefore : WindowState) == FormWindowState.Maximized;
            Data.Write("window.json", new { x = normal.X, y = normal.Y, w = normal.Width, h = normal.Height, max });
        }

        Rectangle NormalBounds() => WindowState == FormWindowState.Normal ? Bounds : new Rectangle(RestoreBounds.Location, normalSize.IsEmpty ? RestoreBounds.Size : normalSize);

        public void ComeToFront()
        {
            var f = (Form)player ?? this;
            if (f.WindowState == FormWindowState.Minimized) f.WindowState = FormWindowState.Normal;
            f.Activate();
            SetForegroundWindow(f.Handle);
        }

        void SetFullscreen(bool on)
        {
            if (on == fullscreen) return;
            fullscreen = on;
            if (on)
            {
                stateBefore = WindowState;
                boundsBefore = NormalBounds();
                WindowState = FormWindowState.Normal;
                MinimumSize = Size.Empty;
                FormBorderStyle = FormBorderStyle.None;
                Bounds = Screen.FromHandle(Handle).Bounds;
                PlaceOverlays();
            }
            else
            {
                FormBorderStyle = FormBorderStyle.Sizable;
                Bounds = boundsBefore;
                WindowState = stateBefore;
                SetMinimum();
                DarkTitle(Handle);
                PlaceOverlays();
            }
            Data.Log("ecrã inteiro " + on);
            Script("window.gfWinFullscreen && window.gfWinFullscreen(" + (on ? "true" : "false") + ")");
        }

        // ---------- parada gasta quase nada ----------
        /// minimizada: a página é suspensa. Escondida atrás do leitor: continua a correr (grava o progresso e o «em uso») com a memória no mínimo.
        async void Rest()
        {
            var core = web.CoreWebView2;
            if (core == null) return;
            var minimized = WindowState == FormWindowState.Minimized;
            var hidden = minimized || player != null;
            try
            {
                core.MemoryUsageTargetLevel = hidden ? CoreWebView2MemoryUsageTargetLevel.Low : CoreWebView2MemoryUsageTargetLevel.Normal;
                web.Visible = !hidden;
                if (minimized && player == null) Data.Log("minimizada: página suspensa=" + await core.TrySuspendAsync());
                else if (core.IsSuspended) core.Resume();
            }
            catch (Exception e) when (e is InvalidOperationException || e is COMException) { Data.Log("descanso: " + e.Message); }
        }

        // ---------- WebView2 ----------
        async Task Start()
        {
            try
            {
                var options = new CoreWebView2EnvironmentOptions("--autoplay-policy=no-user-gesture-required --disk-cache-size=" + DiskCacheBytes +
                    (Args.Get("--test-cdp") != null ? " --remote-debugging-port=" + int.Parse(Args.Get("--test-cdp")) : "") +
                    (Args.Get("--test-scale") != null ? " --force-device-scale-factor=" + float.Parse(Args.Get("--test-scale"), System.Globalization.CultureInfo.InvariantCulture).ToString(System.Globalization.CultureInfo.InvariantCulture) : ""));
                options.Language = "pt-PT";
                options.ScrollBarStyle = CoreWebView2ScrollbarStyle.FluentOverlay;   // barra fina do Windows 11, por cima do conteúdo
                var env = await CoreWebView2Environment.CreateAsync(null, Path.Combine(Data.Dir, "WebView2"), options);
                await web.EnsureCoreWebView2Async(env);
            }
            catch (Exception e)
            {
                Data.Log("WebView2: " + e.GetType().Name + " " + e.Message);
                splash.Error("Falta o componente Microsoft Edge WebView2.\nInstala o FramePlay de novo.");
                return;
            }
            var core = web.CoreWebView2;
            var st = core.Settings;
            st.AreDefaultContextMenusEnabled = false;
            st.AreBrowserAcceleratorKeysEnabled = false;   // F5, Ctrl+F, Ctrl+P… do navegador; copiar e colar continuam
            st.AreDevToolsEnabled = Args.Has("--test-cdp");
            st.IsStatusBarEnabled = false;
            st.IsZoomControlEnabled = false;
            st.IsPinchZoomEnabled = false;
            st.IsSwipeNavigationEnabled = false;
            st.IsGeneralAutofillEnabled = false;
            st.IsBuiltInErrorPageEnabled = false;
            st.IsNonClientRegionSupportEnabled = true;   // app-region: drag no cabeçalho da página (bridge.js)
            // a UI reconhece a app de desktop como o Mac (mesmo desenho largo e mesma ponte); «GabiFlixWin» só muda as teclas mostradas
            st.UserAgent = st.UserAgent + " GabiFlixApp/mac/" + Updater.Shown + " GabiFlixWin" + (Args.Has("--test-data") && !Args.Has("--test-splash") ? " GfSemAbertura" : "");
            core.PermissionRequested += (s, e) => e.State = CoreWebView2PermissionState.Deny;
            core.NewWindowRequested += (s, e) => { e.Handled = true; OpenExternal(e.Uri); };
            core.NavigationStarting += (s, e) =>
            {
                if (IsInert(e.Uri) || SameOrigin(e.Uri)) return;
                e.Cancel = true;
                OpenExternal(e.Uri);
            };
            core.FrameNavigationStarting += (s, e) =>
            {
                // iframes: só o leitor do YouTube (trailers); qualquer outro (anúncio, rastreio) é bloqueado
                if (IsInert(e.Uri) || SameOrigin(e.Uri) || IsYouTube(e.Uri)) return;
                e.Cancel = true;
            };
            core.ContainsFullScreenElementChanged += (s, e) => SetFullscreen(core.ContainsFullScreenElement);
            core.WebMessageReceived += OnMessage;
            core.NavigationCompleted += (s, e) =>
            {
                if (e.IsSuccess) { var _ = Reveal(); return; }
                if (e.WebErrorStatus == CoreWebView2WebErrorStatus.OperationCanceled) return;
                Data.Log("a página não abriu: " + e.WebErrorStatus);
                ShowSplash().Error("Não consegui abrir o FramePlay.\nVerifica a ligação à internet.");
            };
            core.ProcessFailed += (s, e) =>
            {
                Data.Log("WebView2 parou: " + e.ProcessFailedKind);
                if (e.ProcessFailedKind != CoreWebView2ProcessFailedKind.RenderProcessExited) return;
                if (DateTime.Now - crashSince > TimeSpan.FromMinutes(1)) { crashSince = DateTime.Now; crashes = 0; }
                if (++crashes > 3) ShowSplash().Error("A página parou várias vezes.\nFecha e abre o FramePlay de novo.");
                else core.Reload();
            };
            if (Args.Get("--test-cmd") != null) WatchCommands(Args.Get("--test-cmd"));
            await LoadSite();
            // versão nova: procura alguns segundos depois de abrir; numa ligação medida só quando se pede no menu
            if (!Args.Has("--test-data")) { await Task.Delay(6000); if (!Conditions.Metered) Updater.Check(this, true); }
            else if (Args.Get("--test-release") != null) { await Task.Delay(4000); Updater.Check(this, true); }
        }

        /// o GitHub Pages não redireciona quando o repositório muda de nome: experimenta os dois (o novo tem preferência), como no Mac
        static async Task<string> ResolveSite()
        {
            using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(4) })
            {
                foreach (var site in new[] { SiteNew, SiteOld })
                    try
                    {
                        var r = await http.SendAsync(new HttpRequestMessage(HttpMethod.Head, site + "manifest.json"));
                        if (r.IsSuccessStatusCode) { Data.Write("site.json", new { site }); return site; }
                    }
                    catch (Exception e) when (e is HttpRequestException || e is TaskCanceledException) { }
            }
            return Data.Read("site.json").Str("site") == SiteNew ? SiteNew : SiteOld;
        }

        async Task LoadSite()
        {
            var test = Args.Get("--test-url");
            // já houve um endereço bom: abre-o logo, sem esperar pela rede, e confirma em paralelo
            var known = Data.Read("site.json").Str("site");
            if (test != null) await Open(test);
            else if (known == SiteNew || known == SiteOld)
            {
                await Open(known + "ui/");
                var now = await ResolveSite();
                if (now != known && player == null) await Open(now + "ui/");
            }
            else await Open(await ResolveSite() + "ui/");
        }

        async Task Open(string address)
        {
            var url = new Uri(address);
            if (bridgeId == null || app.AbsoluteUri != url.AbsoluteUri)
            {
                app = url;
                if (bridgeId != null) web.CoreWebView2.RemoveScriptToExecuteOnDocumentCreated(bridgeId);
                string js;
                using (var r = new StreamReader(typeof(MainForm).Assembly.GetManifestResourceStream("bridge.js"))) js = r.ReadToEnd();
                bridgeId = await web.CoreWebView2.AddScriptToExecuteOnDocumentCreatedAsync(
                    js.Replace("__ORIGIN__", app.GetLeftPart(UriPartial.Authority)).Replace("__SAVE__", Conditions.Saving ? "true" : "false"));
            }
            web.CoreWebView2.Navigate(app.AbsoluteUri);
        }

        Splash ShowSplash()
        {
            if (splash != null) return splash;
            splash = new Splash { Dock = DockStyle.Fill };
            splash.Retry += () => { splash.Loading(); var _ = LoadSite(); };
            Controls.Add(splash);
            splash.BringToFront();
            PlaceOverlays();
            return splash;
        }

        /// a tela de abertura sai quando o site já desenhou algo (ou ao fim de uns 8 s, para nunca ficar presa)
        async Task Reveal()
        {
            for (var i = 0; splash != null && i < 80; i++)
            {
                if (await web.CoreWebView2.ExecuteScriptAsync("window.gfMacReady ? window.gfMacReady() : false") == "true") break;
                await Task.Delay(100);
            }
            if (splash != null)
            {
                Controls.Remove(splash);
                splash.Dispose();
                splash = null;
                web.Focus();
                Data.Log("interface à vista ao fim de " + (int)(DateTime.Now - Process.GetCurrentProcess().StartTime).TotalMilliseconds + " ms");
            }
            if (!leftoverTried) { leftoverTried = true; DeliverLeftover(); }
        }

        bool SameOrigin(string u) => Uri.TryCreate(u, UriKind.Absolute, out var x) && app != null && x.Scheme == app.Scheme && x.Host == app.Host && x.Port == app.Port;
        static bool IsInert(string u) => u.StartsWith("about:") || u.StartsWith("data:") || u.StartsWith("blob:");
        static bool IsYouTube(string u) => Uri.TryCreate(u, UriKind.Absolute, out var x) && x.Scheme == "https" &&
            new[] { "youtube.com", "youtube-nocookie.com" }.Any(h => x.Host == h || x.Host.EndsWith("." + h));

        void OpenExternal(string u)
        {
            if (!Uri.TryCreate(u, UriKind.Absolute, out var x) || (x.Scheme != "http" && x.Scheme != "https")) return;
            Data.Log("ligação externa para o navegador");
            if (Args.Has("--test-no-open")) return;
            try { Process.Start(new ProcessStartInfo(x.AbsoluteUri) { UseShellExecute = true }); }
            catch (System.ComponentModel.Win32Exception e) { Data.Log("sem navegador: " + e.Message); }
        }

        void CopyDiagnostics()
        {
            var ok = false;
            try
            {
                Clipboard.SetText(Diagnostico.Text(web.CoreWebView2?.Environment.BrowserVersionString ?? "?"));
                ok = true;
            }
            catch (ExternalException e) { Data.Log("área de transferência: " + e.Message); }   // outra app a segurá-la
            Data.Log("informações do PC copiadas=" + ok);
            Script("window.gfDiagDone&&window.gfDiagDone(" + (ok ? "true" : "false") + ")");
        }

        void Script(string js) { if (web.CoreWebView2 != null) { var _ = web.CoreWebView2.ExecuteScriptAsync(js); } }

        // ---------- ponte ----------
        void OnMessage(object sender, CoreWebView2WebMessageReceivedEventArgs e)
        {
            // só a página da própria app (os iframes mandam as mensagens por outro evento, que não se escuta)
            if (!SameOrigin(e.Source) || !new Uri(e.Source).AbsolutePath.StartsWith(new Uri(app, ".").AbsolutePath)) return;
            var m = Json.Obj(e.WebMessageAsJson);
            var b = m != null && m.TryGetValue("b", out var o) ? o as Dictionary<string, object> : null;
            if (b == null) return;
            if (m.Str("h") == "gfmac")
            {
                switch (b.Str("cmd"))
                {
                    case "fullscreen": SetFullscreen(!fullscreen); break;
                    case "exitFullscreen": SetFullscreen(false); break;
                    case "checkUpdate": Updater.Check(this, false); break;
                    case "diag": CopyDiagnostics(); break;
                }
                return;   // «drag» e «zoom» do Mac: aqui a janela tem a barra de título do Windows
            }
            var link = b.Str("url");
            if (m.Str("h") != "frameplay" || !(link.StartsWith("http://") || link.StartsWith("https://")) || !Uri.TryCreate(link, UriKind.Absolute, out var url)) return;
            if (DateTime.Now - lastOpen < TimeSpan.FromSeconds(3)) return;   // cliques repetidos
            lastOpen = DateTime.Now;
            OpenPlayer(new Play(url, b));
        }

        void OpenPlayer(Play play)
        {
            player?.Close();
            PlayerForm p;
            try { p = new PlayerForm(play, fullscreen ? Screen.FromControl(this).Bounds : Bounds, WindowState == FormWindowState.Maximized, web.CoreWebView2.Environment); }
            catch (Exception e)
            {
                Data.Log("leitor: " + e.GetType().Name + " " + e.Message);
                MessageBox.Show(this, "Não foi possível abrir o leitor de vídeo.\nInstala o FramePlay de novo.", "FramePlay");
                return;
            }
            player = p;
            p.Progress += (t, len) => SaveLast(play, t, len, false);
            p.Done += (t, len, ended) =>
            {
                player = null;
                playing.Stop();
                Show();
                Rest();
                Activate();
                TellPlaying(false);
                if (t <= 0) return;
                SaveLast(play, t, len, ended);   // antes de entregar: se a app fechar entretanto, entrega na próxima abertura
                SendToSite(t, len, ended, play.Url.OriginalString, play.Id, 0);
            };
            p.Show();
            Hide();
            Rest();
            playingName = play.SourceName;
            playingTitle = play.SourceTitle;
            TellPlaying(true);
            playing.Start();
        }

        // «em uso»: o site diz à conta o que este PC está a ver (ui/js/emuso.js); aqui só se avisa que o leitor abriu, continua aberto ou fechou
        void TellPlaying(bool open)
        {
            var a = Json.Text(new[] { playingName, playingTitle });
            Script("(function(){var a=" + a + ";if(window.gfPlayerState){window.gfPlayerState(" + (open ? "true" : "false") + ",a[0],a[1]);}})()");
        }

        // ---------- progresso ----------
        const string Last = "last-session.json";
        static void SaveLast(Play play, long time, long length, bool ended)
        {
            if (time > 0) Data.Write(Last, new { time, length, ended, url = play.Url.OriginalString, videoId = play.Id, at = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() });
        }

        async void SendToSite(long time, long length, bool ended, string url, string videoId, long at)
        {
            if (at <= 0) at = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
            var q = Json.Text(new[] { url, videoId });
            var js = "(function(){var u=" + q + "[0],v=" + q + "[1];function go(n){if(window.gfNativeProgress){window.gfNativeProgress(" + time + "," + length + "," + (ended ? "true" : "false") +
                     ",u,v," + at + ",0);}else if(n<40){setTimeout(function(){go(n+1)},500);}}var now=!!window.gfNativeProgress;go(0);return now;})()";
            if (web.CoreWebView2 == null || IsDisposed) return;
            try
            {
                if (await web.CoreWebView2.ExecuteScriptAsync(js) == "true") { Data.Delete(Last); Data.Log("progresso entregue: " + time / 1000 + " s de " + length / 1000); }
            }
            catch (InvalidOperationException) { }   // a fechar: fica guardado para a próxima abertura
        }

        void DeliverLeftover()
        {
            var d = Data.Read(Last);
            if (d == null || player != null) return;
            var at = d.Num("at");
            if (d.Num("time") <= 0 || DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() - at > 30L * 24 * 3600 * 1000) { Data.Delete(Last); return; }
            SendToSite(d.Num("time"), d.Num("length"), d.Str("ended") == "True", d.Str("url"), d.Str("videoId"), at);
        }

        void ShowShortcuts() => MessageBox.Show(this,
            "No site\nCtrl+1  Início     Ctrl+2  Mais Tarde     Ctrl+4  Addons\nCtrl+F  Pesquisar     Ctrl+,  Definições\nEsc, Alt+← ou Ctrl+[  Voltar     Ctrl+]  Avançar     Ctrl+R ou F5  Atualizar\nF11  Ecrã inteiro\n\n" +
            "No leitor\nEspaço  Pausar/continuar     ←  →  10 s para trás/frente\n↑  ↓  Volume     M  Silenciar     F ou F11  Ecrã inteiro\nS  Legendas     A  Áudio     Esc  Sair do ecrã inteiro ou do leitor", "Atalhos do FramePlay");

        // ---------- só nos testes (--test-cmd): o que o Playwright não alcança (janela e leitor nativos) ----------
        void WatchCommands(string file)
        {
            var t = new Timer { Interval = 300 };
            t.Tick += (s, e) =>
            {
                string text;
                try { if (!File.Exists(file)) return; text = File.ReadAllText(file); File.Delete(file); }
                catch (IOException) { return; }
                foreach (var line in text.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                {
                    var a = line.Split(' ');
                    if (a[0] == "resize") { SetFullscreen(false); WindowState = FormWindowState.Normal; Location = Point.Empty; Size = new Size(int.Parse(a[1]), int.Parse(a[2])); }
                    else if (a[0] == "state") Data.Log("janela " + Bounds.Width + "x" + Bounds.Height + " dpi " + DeviceDpi + " cheio=" + fullscreen + " leitor=" + (player != null));
                    else if (a[0] == "minimize") WindowState = FormWindowState.Minimized;
                    else if (a[0] == "restore") WindowState = FormWindowState.Normal;
                    else if (a[0] == "close") Close();
                    else if (a[0] == "diag") CopyDiagnostics();
                    else player?.Command(a);
                }
            };
            t.Start();
        }
    }

    /// tela de abertura: o nome «Frame»+«Play»; se o site não abrir mostra o erro e um botão para tentar de novo
    sealed class Splash : Panel
    {
        public event Action Retry;
        readonly Label message = new Label { AutoSize = false, TextAlign = ContentAlignment.TopCenter, ForeColor = Color.FromArgb(184, 184, 190), Font = new Font("Segoe UI", 11) };
        readonly Button retry = new Button { Text = "Tentar de novo", AutoSize = true, FlatStyle = FlatStyle.Flat, ForeColor = Color.White, Visible = false };

        protected override void OnMouseDown(MouseEventArgs e)
        {
            if (e.Button != MouseButtons.Left) return;
            var f = FindForm();
            if (e.Clicks > 1) f.WindowState = f.WindowState == FormWindowState.Maximized ? FormWindowState.Normal : FormWindowState.Maximized;
            else Win32.Grab(f, Win32.HTCAPTION);
        }

        public Splash()
        {
            BackColor = Color.Black;
            DoubleBuffered = true;
            ResizeRedraw = true;
            message.Text = "A carregar…";
            Controls.Add(message);
            Controls.Add(retry);
            retry.Click += (s, e) => Retry?.Invoke();
        }

        public void Error(string text) { message.Text = text; retry.Visible = true; PerformLayout(); }
        public void Loading() { message.Text = "A carregar…"; retry.Visible = false; }

        protected override void OnLayout(LayoutEventArgs e)
        {
            base.OnLayout(e);
            if (retry == null || message == null) return;
            int h = (int)(80 * DeviceDpi / 96f);
            message.SetBounds(0, Height / 2 + 20, Width, h);
            retry.Location = new Point((Width - retry.Width) / 2, message.Bottom);
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            using (var f = new Font("Segoe UI Semibold", 34))
            using (var red = new SolidBrush(Color.FromArgb(242, 67, 77)))
            {
                var g = e.Graphics;
                g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.AntiAlias;
                var fmt = StringFormat.GenericTypographic;
                float a = g.MeasureString("Frame", f, 9999, fmt).Width, b = g.MeasureString("Play", f, 9999, fmt).Width, x = (Width - a - b) / 2, y = Height / 2f - f.GetHeight(g) - 6;
                g.DrawString("Frame", f, Brushes.White, x, y, fmt);
                g.DrawString("Play", f, red, x + a, y, fmt);
            }
        }
    }
}
