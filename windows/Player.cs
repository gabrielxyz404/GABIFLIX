// Leitor com libVLC. O vídeo é desenhado numa janela; os comandos (os do Mac, estilo «Limpo») são o leitor.html num WebView2 transparente por cima.
// As legendas (procura, escolha, acerto pelo som) são do motor: Legendas.cs, MotorLegendas.cs e windows/LEITOR.md.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Windows.Forms;
using FramePlay.Regras;
using LibVLCSharp.Shared;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace FramePlay
{
    /// o que a ponte manda (o mesmo contrato do Mac: ui/js/player.js e FlowExtras em mac/Sources/PlayerFlow.swift)
    sealed class Play
    {
        public Uri Url;
        public string Type, Id, Title, AudioLang, SubLang, SourceName, SourceTitle, UiLang, Conta;
        public long StartMs;
        public string SourceAddon = "", SourceFile = "", MetaBase = "", SourceKey = "", Profile = "", Notice = "";
        public long SourceSize;
        public bool SourceClaim4k, Translate = true;
        public int Switches;
        public MotorLegendas Motor;   // o processo das legendas, herdado do leitor anterior
        public List<KeyValuePair<string, string>> Bases = new List<KeyValuePair<string, string>>();
        public HashSet<string> TriedIds = new HashSet<string>(), TriedUrls = new HashSet<string>();
        public List<Uri> Subs = new List<Uri>();
        public readonly List<KeyValuePair<string, string>> SubBases = new List<KeyValuePair<string, string>>();

        /// outra fonte (ou o episódio seguinte) do mesmo pedido: os addons, o perfil e as línguas vão atrás
        public Play With(Regras.Src s, string id, long start, string title)
        {
            var p = (Play)MemberwiseClone();
            p.Url = new Uri(s.Url); p.Id = id; p.StartMs = start; p.Title = title; p.Notice = "";
            p.SourceAddon = s.Addon; p.SourceName = s.Name; p.SourceTitle = s.Title; p.SourceFile = s.Filename; p.SourceSize = s.Size;
            p.SourceKey = ""; p.SourceClaim4k = false;
            var same = id == Id;
            if (!same) p.Switches = 0;
            p.TriedIds = same ? new HashSet<string>(TriedIds) : new HashSet<string>();
            p.TriedUrls = same ? new HashSet<string>(TriedUrls) : new HashSet<string>();
            if (!same) p.Subs = new List<Uri>();
            return p;
        }

        public Play(Uri url, Dictionary<string, object> body)
        {
            Url = url;
            Type = body.Str("type");
            Id = body.Str("id");
            StartMs = body.Num("start");
            var x = Json.Obj(body.Str("extra")) ?? new Dictionary<string, object>();
            Title = x.Str("title");
            AudioLang = x.Str("audioLang");
            UiLang = x.Str("uiLang");
            Conta = x.Str("conta");   // a sessão da conta (nunca em registos)
            SubLang = x.Str("subLang");
            SourceName = x.Str("srcName");
            SourceTitle = x.Str("srcTitle");
            SourceAddon = x.Str("srcAddon");
            SourceFile = x.Str("srcFile");
            SourceSize = x.Num("srcSize");
            SourceKey = x.Str("srcKey");
            Translate = !x.TryGetValue("traducao", out var tr) || !Equals(tr, false);   // ausente = ligada
            SourceClaim4k = x.Num("srcClaim4k") == 1;
            MetaBase = x.Str("metaBase");
            Profile = new string(x.Str("perfil").Where(c => c < 128 && (char.IsLetterOrDigit(c) || c == '-' || c == '_')).ToArray());
            foreach (var b in x.List("bases").OfType<Dictionary<string, object>>())
                if (b.Str("b").StartsWith("http")) Bases.Add(new KeyValuePair<string, string>(b.Str("n"), b.Str("b").TrimEnd('/')));
            foreach (var b in x.List("subBases").OfType<Dictionary<string, object>>())
                if (b.Str("b").StartsWith("http")) SubBases.Add(new KeyValuePair<string, string>(b.Str("n"), b.Str("b").TrimEnd('/')));
            try
            {
                var a = new System.Web.Script.Serialization.JavaScriptSerializer().Deserialize<string[]>(body.Str("subs"));
                foreach (var s in a ?? new string[0]) if (s.StartsWith("http") && Uri.TryCreate(s, UriKind.Absolute, out var u)) Subs.Add(u);
            }
            catch (ArgumentException) { }
        }
    }

    sealed partial class PlayerForm : Framed
    {
        static readonly float[] Rates = { 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f };
        static readonly KeyValuePair<string, double>[] Sizes = { Kv("Pequeno", .8), Kv("Normal", 1), Kv("Grande", 1.25), Kv("Muito grande", 1.5) };
        static KeyValuePair<string, double> Kv(string k, double v) => new KeyValuePair<string, double>(k, v);
        const string Prefs = "player.json";
        const int MaxDelayMs = 600000;

        readonly Play play;
        readonly LibVLC vlc;       // um por filme: fechar o leitor devolve a memória toda do motor
        readonly MediaPlayer mp;
        Media media;
        readonly Panel video = new Panel { Dock = DockStyle.Fill, BackColor = Color.Black };
        readonly WebView2 ui = new WebView2 { Dock = DockStyle.Fill, DefaultBackgroundColor = Color.Transparent };
        readonly CoreWebView2Environment environment;
        readonly Timer tick = new Timer { Interval = 100 };
        readonly SeekCoalescer seeker = new SeekCoalescer();
        readonly Stopwatch clock = Stopwatch.StartNew();
        readonly List<KeyValuePair<string, string>> external = new List<KeyValuePair<string, string>>();   // etiqueta, endereço
        List<Fala> cues;           // a legenda descarregada em uso (desenhada pela app); null = nenhuma ou a do vídeo (desenhada pelo libVLC)
        int cueIndex = -1;         // qual das «external»
        DateTime lastReport = DateTime.MinValue;
        long lastTime, length, delayMs, countedAt;
        int volume = 100, mutedFrom = -1, size = 1;
        bool ended, finished, fill, buffering, ready, chrome = true, volumeSet;
        volatile bool hardware;    // o libVLC disse que está a descodificar pela placa gráfica
        string lastState = "";
        FormWindowState stateBefore;
        Rectangle boundsBefore;

        public event Action<long, long> Progress;          // a cada ~5 s
        public event Action<long, long, bool> Done;        // ao fechar: tempo, duração, acabou

        [DllImport("kernel32.dll")] static extern uint SetThreadExecutionState(uint flags);

        static void IniciarVlc() => Core.Initialize(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "libvlc", RuntimeInformation.ProcessArchitecture == Architecture.Arm64 ? "win-arm64" : "win-x64"));

        static LibVLC Library()
        {
            IniciarVlc();
            var lib = new LibVLC("--no-video-title-show", "--no-snapshot-preview", "--no-osd");
            // registo do motor só nos testes (e limpo): nunca endereços
            if (Args.Has("--test-data"))
                lib.Log += (s, e) =>
                {
                    var m = e.Message ?? "";
                    // sem as linhas com caminhos ou pedidos de rede
                    if (m.IndexOf('/') < 0 && m.IndexOf('\\') < 0 && Regex.IsMatch(m, "using .* module|d3d11|\\bhdr|BT\\.?2020|SMPTE", RegexOptions.IgnoreCase))
                        Data.Log("vlc " + e.Module + ": " + (m.Length > 200 ? m.Substring(0, 200) : m));
                };
            return lib;
        }

        public PlayerForm(Play p, Rectangle bounds, bool maximized, CoreWebView2Environment env)
        {
            play = p;
            environment = env;
            vlc = Library();
            vlc.Log += (s, e) => { if (e.Message != null && e.Message.Contains("for hardware decoding")) hardware = true; };
            var prefs = Data.Read(Prefs);
            if (prefs != null) { volume = (int)prefs.Num("volume"); size = (int)Math.Max(0, Math.Min(3, prefs.Num("size"))); fill = prefs.Str("fill") == "True"; }
            Text = p.Title.Length > 0 ? p.Title + " — FramePlay" : "FramePlay";
            BackColor = Color.Black;
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            StartPosition = FormStartPosition.Manual;
            Bounds = bounds;
            if (maximized) WindowState = FormWindowState.Maximized;
            Controls.Add(video);
            Controls.Add(ui);
            ui.BringToFront();
            PlaceOverlays();

            mp = new MediaPlayer(vlc) { EnableHardwareDecoding = true, EnableMouseInput = false, EnableKeyInput = false, Hwnd = video.Handle };
            media = NewMedia(p.Url, p.StartMs);
            BeginFlow();
            // os eventos do VLC chegam noutra thread: nunca chamar o VLC de dentro deles
            mp.EndReached += (a, b) => BeginInvoke(new Action(() => endReached = true));
            mp.Buffering += (a, b) => buffering = b.Cache < 100;
            mp.EncounteredError += (a, b) => BeginInvoke(new Action(() => failed = true));
            tick.Tick += (a, b) => Tick();
            Shown += async (a, b) =>
            {
                SetThreadExecutionState(0x80000003);   // o ecrã não se desliga a meio do filme
                mp.Play(media);
                tick.Start();
                var subsTask = AbrirMotor();
                await StartUi();
            };
            Activated += (a, b) => { if (ready) ui.Focus(); };
            Resize += (a, b) => ApplyScale();
            FormClosing += (a, b) => Finish();
        }

        /// como no Mac (BufferPlan): 1,5 s antes de começar e o resto em fundo; hardware pelo d3d11va, e o libVLC passa sozinho para software se não der
        Media NewMedia(Uri url, long startMs)
        {
            var m = new Media(vlc, url);
            m.AddOption(":network-caching=1500");
            m.AddOption(":prefetch-buffer-size=65536");   // KB lidos à frente em fundo: tapa as falhas do servidor sem atrasar o arranque (BufferPlan do Mac)
            m.AddOption(":input-fast-seek");
            m.AddOption(":http-reconnect");
            m.AddOption(":avcodec-hw=d3d11va");
            var lang = TrackMemory.NormSubLang(play.SubLang) ?? "pt";
            m.AddOption(":sub-language=" + (lang == "pt" ? "pob,por,pt" : lang == "en" ? "eng" : lang == "de" ? "ger,deu,de" : lang == "es" ? "spa,es" : lang == "fr" ? "fre,fra,fr" : "ita,it"));
            if (play.AudioLang.Length > 0) m.AddOption(":audio-language=" + play.AudioLang);
            if (startMs > 0) m.AddOption(":start-time=" + (startMs / 1000.0).ToString("0.000", System.Globalization.CultureInfo.InvariantCulture));
            return m;
        }

        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); MainForm.DarkTitle(Handle); }
        protected override bool ShowCaption => !fullscreen && chrome;   // como os botões da janela no Mac: somem com os comandos

        // ---------- a camada dos comandos ----------
        async Task StartUi()
        {
            try
            {
                await ui.EnsureCoreWebView2Async(environment);
                if (finished) return;
                var st = ui.CoreWebView2.Settings;
                st.AreDefaultContextMenusEnabled = false;
                st.AreBrowserAcceleratorKeysEnabled = false;
                st.AreDevToolsEnabled = Args.Has("--test-cdp");
                st.IsStatusBarEnabled = false;
                st.IsZoomControlEnabled = false;
                st.IsPinchZoomEnabled = false;
                st.IsSwipeNavigationEnabled = false;
                st.IsNonClientRegionSupportEnabled = true;   // app-region: arrastar a janela pelo topo
                ui.CoreWebView2.NewWindowRequested += (s, e) => e.Handled = true;
                ui.CoreWebView2.WebMessageReceived += (s, e) => { var m = Json.Obj(e.WebMessageAsJson); if (m != null && !finished) OnUi(m.Str("c"), m.Str("v")); };
                using (var r = new StreamReader(typeof(PlayerForm).Assembly.GetManifestResourceStream("leitor.html"))) ui.NavigateToString(r.ReadToEnd().Replace("/*TEXTOS*/{}", Json.Text(Textos.ParaPagina()).Replace("<", "\\u003c")).Replace("/*LINGUA*/pt", Textos.Lingua));
                ui.Focus();
            }
            catch (Exception e) when (e is InvalidOperationException || e is COMException || e is ObjectDisposedException)
            {
                Data.Log("leitor: comandos: " + e.GetType().Name + " " + e.Message);
                if (!finished) Close();
            }
        }

        protected override bool ProcessCmdKey(ref Message msg, Keys key)
        {
            if (key == Keys.Escape && !ready) { Close(); return true; }   // os comandos ainda não abriram
            return base.ProcessCmdKey(ref msg, key);
        }

        void Post(object o) { if (ready && !finished) ui.CoreWebView2.PostWebMessageAsJson(Json.Text(o)); }
        void Notice(string text, int ms = 1500) => Post(new { type = "notice", text = Textos.T(text), ms });

        void OnUi(string c, string v)
        {
            long.TryParse(v, out var n);
            switch (c)
            {
                case "ready": ready = true; lastState = ""; ui.Focus(); Data.Log("leitor: comandos à vista"); if (play.Notice.Length > 0) Notice(play.Notice, 2000); break;
                case "chrome": if (chrome != (v == "1"))
                    {
                        chrome = v == "1"; PlaceOverlays();
                        // com os comandos escondidos a camada devolve a memória que puder
                        ui.CoreWebView2.MemoryUsageTargetLevel = chrome ? CoreWebView2MemoryUsageTargetLevel.Normal : CoreWebView2MemoryUsageTargetLevel.Low;
                    } break;
                case "back": Close(); break;
                case "esc": if (fullscreen) SetFullscreen(false); else Close(); break;
                case "toggle": Toggle(); break;
                case "skip": Skip(n); break;
                case "seek": Seek(n); break;
                case "seekend": CommitSeek(); break;
                case "vol": SetVolume((mutedFrom >= 0 ? 0 : volume) + (int)n, true); break;
                case "mute": Mute(); break;
                case "rate": ChangeRate((int)n); break;
                case "size": SetSize(size + (int)n); break;
                case "delay": SetDelay(delayMs + n); break;
                case "delayreset": SetDelay(0); break;
                case "fala": Sincronizar(); break;
                case "card": var card = v.Split(':'); if (card.Length == 2) Card(card[0], card[1]); break;
                case "skipintro": SkipNow(); break;
                case "scale": fill = !fill; ApplyScale(); SavePrefs(); break;
                case "fs": SetFullscreen(!fullscreen); break;
                case "menu": Post(new { type = "menu", m = v, items = v == "audio" ? AudioItems() : SubItems() }); break;
                case "pick": Pick(v); break;
                case "cycleaudio": Cycle(mp.AudioTrackDescription.Where(x => x.Id >= 0).Select(x => "a:" + x.Id).ToList(), "a:" + mp.AudioTrack); break;
                case "cyclesub":
                    var all = SubChoices().Select(x => x.Key).ToList();
                    Cycle(all, CurrentSub());
                    break;
            }
        }

        // ---------- comandos ----------
        void Toggle()
        {
            userPaused = mp.IsPlaying;
            mp.SetPause(userPaused);
            SetThreadExecutionState(userPaused ? 0x80000000 : 0x80000003);   // em pausa o PC pode voltar a apagar o ecrã
            Report(true);
        }

        long Now => clock.ElapsedMilliseconds;
        void Skip(long ms) { if (!mp.IsSeekable) return; resume.Cancel(); seeker.Tap(ms, Now, Math.Max(0, mp.Time), length); }
        void Seek(long ms) { if (!mp.IsSeekable) return; resume.Cancel(); seeker.SetAbsolute(length > 0 ? Math.Min(ms, Math.Max(0, length - 1000)) : ms, Now); }
        void CommitSeek()
        {
            var t = seeker.Commit();
            if (t < 0 || !seeker.Started(Math.Max(0, mp.Time), t, Now, mp.IsPlaying)) return;
            mp.Time = t;
            lastTime = t;
            Report(true);
        }

        void SetVolume(int v, bool tell)
        {
            mutedFrom = -1;
            volume = Math.Max(0, Math.Min(125, v));
            mp.Volume = volume;
            SavePrefs();
            if (tell) Notice(volume == 0 ? "Sem som" : "Volume " + volume + "%");
        }
        void Mute()
        {
            if (mutedFrom >= 0) { SetVolume(mutedFrom, true); return; }
            if (volume == 0) { SetVolume(100, true); return; }
            mutedFrom = volume; mp.Volume = 0; Notice("Sem som");
        }
        void ChangeRate(int dir)
        {
            var cur = mp.Rate;
            var i = Enumerable.Range(0, Rates.Length).OrderBy(x => Math.Abs(Rates[x] - cur)).First();
            i = dir == 0 ? 2 : Math.Max(0, Math.Min(Rates.Length - 1, i + dir));
            mp.SetRate(Rates[i]);
            Notice(Rates[i] == 1 ? "Velocidade normal" : "Velocidade " + Rates[i].ToString("0.##", System.Globalization.CultureInfo.InvariantCulture).Replace('.', ',') + "×");
        }
        void SetSize(int i)
        {
            size = Math.Max(0, Math.Min(Sizes.Length - 1, i));
            SavePrefs();
            Notice("Tamanho da legenda: " + Sizes[size].Key);
        }
        void SetDelay(long ms)
        {
            PorAtraso(ms);
            motor?.Enviar(new { c = "atraso", ms = delayMs });
        }
        static string Signed(long ms) => ms == 0 ? "0,0 s" : (ms > 0 ? "+" : "−") + (Math.Abs(ms) / 1000.0).ToString("0.0", System.Globalization.CultureInfo.InvariantCulture).Replace('.', ',') + " s";
        void SavePrefs() => Data.Write(Prefs, new { volume, size, fill });

        /// «Preencher»: corta a imagem na proporção da janela (sem barras); «Normal»: a imagem toda
        void ApplyScale()
        {
            if (mp == null || finished || video.Width <= 0 || video.Height <= 0) return;
            mp.CropGeometry = fill ? video.Width + ":" + video.Height : null;
        }

        // ---------- faixas ----------
        static object Row(string id, string label, bool on = false, bool off = false) => new { id, label = Textos.T(label), on, off };
        static readonly object Line = Row("-", "");

        List<KeyValuePair<int, string>> AudioNames()
        {
            var info = media.Tracks ?? new MediaTrack[0];
            var n = 0;
            return mp.AudioTrackDescription.Select(t =>
            {
                if (t.Id < 0) return new KeyValuePair<int, string>(t.Id, "Desativado");
                var m = info.FirstOrDefault(x => x.TrackType == TrackType.Audio && x.Id == t.Id);
                var has = m.TrackType == TrackType.Audio && m.Id == t.Id;
                return new KeyValuePair<int, string>(t.Id, Faixas.Audio(t.Name, has ? m.Language : null, has ? Fourcc(m.Codec) : null, has ? (int)m.Data.Audio.Channels : 0, ++n));
            }).ToList();
        }
        List<object> AudioItems() => AudioNames().Select(t => Row("a:" + t.Key, t.Value, t.Key == mp.AudioTrack)).ToList();

        /// chave, nome: desativada, as do vídeo e as descarregadas
        List<KeyValuePair<string, string>> SubChoices()
        {
            var list = new List<KeyValuePair<string, string>> { new KeyValuePair<string, string>("s:-1", "Desativado") };
            var info = media.Tracks ?? new MediaTrack[0];
            var n = 0;
            foreach (var t in mp.SpuDescription.Where(t => t.Id >= 0))
                list.Add(new KeyValuePair<string, string>("s:" + t.Id, Faixas.Sub(t.Name, info.FirstOrDefault(x => x.TrackType == TrackType.Text && x.Id == t.Id).Language, ++n)));
            list.AddRange(external.Select((x, i) => new KeyValuePair<string, string>("x:" + i, x.Key)));
            return list;
        }
        string CurrentSub() => cueIndex >= 0 ? "x:" + cueIndex : "s:" + mp.Spu;

        List<object> SubItems()
        {
            var cur = CurrentSub();
            var none = cur == "s:-1";
            var items = SubChoices().Select(x => Row(x.Key, x.Value, x.Key == cur)).ToList();
            if (traduzir > 0) items.Add(Row("t:0", traduzir == 1 ? "Traduzir do inglês" : "A traduzir do inglês…", off: traduzir == 2));
            items.Add(Line);
            items.Add(Row("-t", "Ajuste manual", off: true));
            foreach (var d in new[] { -10000, -5000, -1000, 1000, 5000, 10000 }) items.Add(Row("d:" + d, (d < 0 ? "−" : "+") + Math.Abs(d / 1000) + " s", off: none));
            items.Add(Row("d:0", "Repor", off: none));
            items.Add(Row("-d", "Atraso: " + Signed(delayMs) + " · − mais cedo, + mais tarde", off: true));
            items.Add(Line);
            items.Add(Row("-z", "Tamanho da letra (teclas − e +)", off: true));
            for (var i = 0; i < Sizes.Length; i++) items.Add(Row("z:" + i, Sizes[i].Key, i == size));
            items.Add(Line);
            items.Add(Row("r:", "Reportar um problema…"));
            items.Add(Row("-v", "FramePlay " + Updater.Shown, off: true));
            return items;
        }

        void Pick(string id, bool byUser = true)
        {
            if (byUser) RememberPick(id);
            if (id == "r:") { var _ = Report(); return; }
            var at = id.IndexOf(':');
            if (at < 0 || !long.TryParse(id.Substring(at + 1), out var n)) return;
            switch (id.Substring(0, at))
            {
                case "a": mp.SetAudioTrack((int)n); break;
                case "s": cues = null; cueIndex = -1; mp.SetSpu((int)n); mp.SetSpuDelay(delayMs * 1000); DizerLegenda(); break;
                case "x": if (n >= 0 && n < external.Count) { var _ = LoadSub((int)n); } break;
                case "d": SetDelay(n == 0 ? 0 : delayMs + n); Notice("Atraso da legenda: " + Signed(delayMs)); break;
                case "z": SetSize((int)n); break;
                case "t": Traduzir(); break;
            }
        }
        void Cycle(List<string> ids, string current)
        {
            if (ids.Count == 0) return;
            var next = ids[(ids.IndexOf(current) + 1) % ids.Count];
            var name = next.StartsWith("a:") ? AudioNames().First(t => "a:" + t.Key == next).Value : SubChoices().First(x => x.Key == next).Value;
            Pick(next);
            Notice((next.StartsWith("a:") ? "Áudio: " : "Legendas: ") + name);
        }

        /// descarrega e passa a desenhar a legenda na app (o endereço nunca vai para os registos)
        async Task LoadSub(int i)
        {
            try
            {
                byte[] bytes;
                if (i < doMotor) bytes = File.ReadAllBytes(external[i].Value);
                else using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(20), MaxResponseContentBufferSize = 8 << 20 }) bytes = await http.GetByteArrayAsync(external[i].Value);
                var list = Legenda.Parse(Legenda.Decode(bytes));
                if (finished) return;
                if (list.Count == 0) { cues = null; cueIndex = -1; DizerLegenda(); mp.AddSlave(MediaSlaveType.Subtitle, external[i].Value, true); return; }   // ASS e outros: desenha o libVLC
                var mudou = cueIndex != i;
                cues = list; cueIndex = i; mp.SetSpu(-1);
                if (mudou) DizerLegenda();
                Data.Log("leitor: legenda descarregada, falas=" + list.Count);
            }
            catch (Exception e) when (e is HttpRequestException || e is TaskCanceledException || e is UriFormatException || e is InvalidOperationException || e is IOException) { Notice("Não consegui descarregar a legenda"); }
        }

        /// legendas dos addons da conta (só português e inglês); os endereços nunca vão para os registos
        async Task FetchSubs()
        {
            if (play.Id.Length == 0 || play.SubBases.Count == 0) { subsFetched = true; return; }
            using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) })
                foreach (var b in play.SubBases.Take(6))
                    try
                    {
                        var o = Json.Obj(await http.GetStringAsync(b.Value + "/subtitles/" + play.Type + "/" + Uri.EscapeDataString(play.Id) + ".json"));
                        var n = new Dictionary<string, int>();
                        foreach (var t in o.List("subtitles").OfType<Dictionary<string, object>>())
                        {
                            var lang = t.Str("lang").ToLowerInvariant();
                            var label = lang.StartsWith("po") || lang.StartsWith("pt") ? "Português" : lang.StartsWith("en") ? "Inglês" : null;
                            if (label == null || !t.Str("url").StartsWith("http")) continue;
                            n.TryGetValue(label, out var k);
                            if (k >= 4) continue;
                            n[label] = k + 1;
                            external.Add(new KeyValuePair<string, string>(label + " " + (k + 1) + " (" + b.Key + ")", t.Str("url")));
                        }
                    }
                    catch (Exception e) when (e is HttpRequestException || e is TaskCanceledException || e is UriFormatException || e is InvalidOperationException) { }
            subsFetched = true;
            Data.Log("leitor: legendas dos addons: " + external.Count);
        }

        // ---------- tempo e progresso ----------
        void Tick()
        {
            if (finished) return;
            var len = mp.Length;
            if (len > 0) length = len;
            var t = mp.Time;
            // a voltar ao ponto guardado: repete o seek até chegar; até lá o tempo atual (0:05...) não escreve por cima do progresso
            if (resume.Observe(Seconds, t, mp.IsSeekable) == ResumeGuard.Kind.Seek && t > 0) mp.Time = resume.Target;
            var elapsed = Math.Min(500, Now - countedAt);
            countedAt = Now;
            RestoreTracks();
            Recover(t);
            if (finished) return;
            FlowTick(t);
            Countdown(elapsed);
            if (finished) return;
            seeker.OnTime(t, Now);
            if (seeker.Due(Now)) CommitSeek();
            var held = seeker.HoldsUi(Now);
            if (t > 0 && !resume.Active && !resume.Failed && !held) lastTime = t;
            if (!volumeSet && t > 0) { volumeSet = true; mp.Volume = volume; ApplyScale(); }
            var shown = held ? Math.Max(0, seeker.ShownTarget(Now)) : Math.Max(0, t);
            var busy = !fatal && (t <= 0 || seeker.SpinnerWanted(Now) || (buffering && mp.IsPlaying));
            DizerEstado(Math.Max(0, t), busy);
            var cue = cues == null ? "" : Legenda.At(cues, shown, delayMs);
            // com os comandos escondidos só interessa o que se vê: a legenda e o indicador
            var state = chrome ? Json.Text(new { type = "s", t = shown / 500 * 500, len = length, playing = mp.IsPlaying, busy, title = play.Title, fill, fs = fullscreen, delay = delayMs, size = Sizes[size].Value, cue })
                               : Json.Text(new { type = "s", t = 0, len = length, playing = mp.IsPlaying, busy, title = play.Title, fill, fs = fullscreen, delay = delayMs, size = Sizes[size].Value, cue });
            if (ready && state != lastState) { lastState = state; ui.CoreWebView2.PostWebMessageAsJson(state); }
            Report(false);
        }

        // um vídeo de menos de 2 minutos num filme ou série é o aviso do debrid, não é progresso
        bool DebridNotice => play.Id.StartsWith("tt") && length > 0 && length < 120000;

        void Report(bool force)
        {
            if (finished || ended || resume.Active || resume.Failed || lastTime <= 0 || DebridNotice) return;
            if (!force && DateTime.Now - lastReport < TimeSpan.FromSeconds(5)) return;
            lastReport = DateTime.Now;
            Progress?.Invoke(lastTime, length);
        }

        void SetFullscreen(bool on)
        {
            if (on == fullscreen) return;
            fullscreen = on;
            if (on)
            {
                stateBefore = WindowState;
                boundsBefore = WindowState == FormWindowState.Normal ? Bounds : RestoreBounds;
                WindowState = FormWindowState.Normal;
                FormBorderStyle = FormBorderStyle.None;
                Bounds = Screen.FromHandle(Handle).Bounds;
            }
            else
            {
                FormBorderStyle = FormBorderStyle.Sizable;
                Bounds = boundsBefore;
                WindowState = stateBefore;
                MainForm.DarkTitle(Handle);
            }
            PlaceOverlays();
            lastState = "";
        }

        void Finish()
        {
            if (finished) return;
            finished = true;
            tick.Stop();
            if (ended) lastTime = length;
            var t = DebridNotice ? 0 : lastTime;
            // fechado antes de a retoma chegar ao ponto guardado: o progresso fica o que era
            if (resume.Active || resume.Failed) t = play.StartMs;   // nunca chegou ao ponto guardado: fica o antigo
            SetThreadExecutionState(0x80000000);
            LargarMotor();
            // para «Copiar informações do PC»: codec e tamanho, nunca o título
            foreach (var v in (media.Tracks ?? new MediaTrack[0]).Where(x => x.TrackType == TrackType.Video).Take(1))
                Data.Write(Diagnostico.LastVideo, new { video = Fourcc(v.Codec) + " " + v.Data.Video.Width + "x" + v.Data.Video.Height, hw = hardware });
            mp.Stop();
            mp.Hwnd = IntPtr.Zero;
            mp.Dispose();
            media.Dispose();
            vlc.Dispose();
            ui.Dispose();
            Done?.Invoke(t, length, ended && !DebridNotice);
        }

        // ---------- só nos testes ----------
        public void Command(string[] a)
        {
            if (finished) return;
            switch (a[0])
            {
                case "p-state":
                    var tr = media.Tracks ?? new MediaTrack[0];
                    var st = media.Statistics;
                    Data.Log("estado t=" + mp.Time + " len=" + mp.Length + " tocar=" + mp.IsPlaying +
                        " video=" + string.Join(",", tr.Where(x => x.TrackType == TrackType.Video).Select(x => Fourcc(x.Codec) + " " + x.Data.Video.Width + "x" + x.Data.Video.Height)) +
                        " audio=" + string.Join(",", tr.Where(x => x.TrackType == TrackType.Audio).Select(x => Fourcc(x.Codec) + " " + x.Data.Audio.Channels + "c")) +
                        " faixaAudio=" + mp.AudioTrack + " faixasAudio=" + mp.AudioTrackCount + " legenda=" + mp.Spu + " legendas=" + mp.SpuCount + " falas=" + (cues?.Count ?? 0) + " comandos=" + (ready ? (chrome ? "visiveis" : "escondidos") : "nao") + " volume=" + (mutedFrom >= 0 ? 0 : volume) + " rate=" + mp.Rate.ToString(System.Globalization.CultureInfo.InvariantCulture) +
                        " descodificados=" + st.DecodedVideo + " mostrados=" + st.DisplayedPictures + " perdidos=" + st.LostPictures + " som=" + st.DecodedAudio + " buffersSom=" + st.PlayedAudioBuffers);
                    break;
                case "p-pause": Toggle(); break;
                case "p-fala": Sincronizar(); break;
                case "p-delay": SetDelay(long.Parse(a[1])); break;
                case "p-motor": Data.Log("estado atraso=" + delayMs + " emUso=" + CurrentSub() + " doMotor=" + doMotor + " motor=" + (motor != null && motor.Vivo ? "vivo" : "nao") + " abertura=" + (aberturaPeloSom == null ? "-" : aberturaPeloSom.Value.From + ":" + aberturaPeloSom.Value.To) + " fala=«" + (cues == null ? "" : Legenda.At(cues, mp.Time, delayMs)) + "»"); break;
                case "p-card": Card(a[1], a[2]); break;
                case "p-skip": SkipNow(); break;
                case "p-report": var rep = Report(); break;
                case "p-seek": Seek(long.Parse(a[1])); CommitSeek(); break;
                case "p-audio": var at = mp.AudioTrackDescription.Where(x => x.Id >= 0).ToList(); if (at.Count > 0) mp.SetAudioTrack(at[int.Parse(a[1]) % at.Count].Id); break;
                case "p-sub": var sp = mp.SpuDescription.Where(x => x.Id >= 0).ToList(); if (sp.Count > 0) mp.SetSpu(sp[int.Parse(a[1]) % sp.Count].Id); break;
                case "p-slave": external.Add(new KeyValuePair<string, string>("Legenda de prova", a[1])); Pick("x:" + (external.Count - 1)); break;
                case "p-ui": Post(a[1] == "sync" ? (object)new { type = "sync" } : a[1] == "show" ? (object)new { type = "show", ms = 60000 } : new { type = "click", sel = "[data-v=" + a[1] + "]" }); break;
                case "p-fs": SetFullscreen(!fullscreen); break;
                case "p-resize": SetFullscreen(false); WindowState = FormWindowState.Normal; Location = Point.Empty; Size = new Size(int.Parse(a[1]), int.Parse(a[2])); break;
                case "p-shot": mp.TakeSnapshot(0, a[1], 0, 0); break;
                case "p-close": Close(); break;
            }
        }
        static string Fourcc(uint c) => new string(new[] { (char)(c & 255), (char)(c >> 8 & 255), (char)(c >> 16 & 255), (char)(c >> 24 & 255) });
    }
}
