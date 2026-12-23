// Leitor mínimo (prova técnica) com libVLC: o leitor final, com as legendas automáticas, é trabalho à parte (ver windows/LEITOR.md).
using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Windows.Forms;
using LibVLCSharp.Shared;

namespace FramePlay
{
    /// o que a ponte manda (o mesmo contrato do Mac: ui/js/player.js e FlowExtras em mac/Sources/PlayerFlow.swift)
    sealed class Play
    {
        public readonly Uri Url;
        public readonly string Type, Id, Title, AudioLang, SubLang, SourceName, SourceTitle;
        public readonly long StartMs;
        public readonly List<Uri> Subs = new List<Uri>();
        public readonly List<KeyValuePair<string, string>> SubBases = new List<KeyValuePair<string, string>>();

        public Play(Uri url, Dictionary<string, object> body)
        {
            Url = url;
            Type = body.Str("type");
            Id = body.Str("id");
            StartMs = body.Num("start");
            var x = Json.Obj(body.Str("extra")) ?? new Dictionary<string, object>();
            Title = x.Str("title");
            AudioLang = x.Str("audioLang");
            SubLang = x.Str("subLang");
            SourceName = x.Str("srcName");
            SourceTitle = x.Str("srcTitle");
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

    sealed class PlayerForm : Form
    {
        readonly Play play;
        readonly LibVLC vlc;       // um por filme: fechar o leitor devolve a memória toda do motor
        readonly MediaPlayer mp;
        readonly Media media;
        readonly Panel video = new Panel { Dock = DockStyle.Fill, BackColor = Color.Black };
        readonly Panel bar = new Panel { Dock = DockStyle.Bottom, BackColor = Color.FromArgb(18, 18, 22) };
        readonly Seek seek = new Seek();
        readonly Button pause, audio, subs, full;
        readonly Label time = new Label { AutoSize = true, ForeColor = Color.White };
        readonly TrackBar volume = new TrackBar { Minimum = 0, Maximum = 100, Value = 100, TickStyle = TickStyle.None, AutoSize = false, TabStop = false };
        readonly Timer tick = new Timer { Interval = 400 };
        readonly List<KeyValuePair<string, string>> external = new List<KeyValuePair<string, string>>();   // etiqueta, endereço
        DateTime lastReport = DateTime.MinValue, lastMove = DateTime.Now;
        Point lastMouse;
        long lastTime, length;
        bool resuming, ended, finished, fullscreen, cursorHidden;
        volatile bool hardware;   // o libVLC disse que está a descodificar pela placa gráfica
        FormWindowState stateBefore;
        Rectangle boundsBefore;

        public event Action<long, long> Progress;          // a cada ~5 s
        public event Action<long, long, bool> Done;        // ao fechar: tempo, duração, acabou

        [DllImport("kernel32.dll")] static extern uint SetThreadExecutionState(uint flags);

        static LibVLC Library()
        {
            var arch = RuntimeInformation.ProcessArchitecture == Architecture.Arm64 ? "win-arm64" : "win-x64";
            Core.Initialize(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "libvlc", arch));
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

        public PlayerForm(Play p, Rectangle bounds, bool maximized)
        {
            play = p;
            vlc = Library();
            vlc.Log += (s, e) => { if (e.Message != null && e.Message.Contains("for hardware decoding")) hardware = true; };
            Text = p.Title.Length > 0 ? p.Title + " — FramePlay" : "FramePlay";
            BackColor = Color.Black;
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            KeyPreview = true;
            StartPosition = FormStartPosition.Manual;
            Bounds = bounds;
            if (maximized) WindowState = FormWindowState.Maximized;
            float s = DeviceDpi / 96f;
            bar.Height = (int)(80 * s);
            var row = new FlowLayoutPanel { Dock = DockStyle.Fill, WrapContents = false, Padding = new Padding((int)(12 * s), 0, 0, 0) };
            seek.Dock = DockStyle.Top;
            seek.Height = (int)(24 * s);
            seek.Picked += f => { if (length > 0) SeekTo((long)(f * length)); };
            pause = Button(row, "Pausa", Toggle);
            Button(row, "−10 s", () => SeekTo(mp.Time - 10000));
            Button(row, "+10 s", () => SeekTo(mp.Time + 10000));
            time.Margin = new Padding((int)(8 * s), (int)(14 * s), (int)(16 * s), 0);
            row.Controls.Add(time);
            volume.Size = new Size((int)(120 * s), (int)(32 * s));
            volume.Margin = new Padding(0, (int)(10 * s), 0, 0);
            volume.ValueChanged += (a, b) => mp.Volume = volume.Value;
            row.Controls.Add(volume);
            audio = Button(row, "Áudio", AudioMenu);
            subs = Button(row, "Legendas", SubsMenu);
            full = Button(row, "Ecrã inteiro", () => SetFullscreen(!fullscreen));
            bar.Controls.Add(row);
            bar.Controls.Add(seek);
            Controls.Add(video);
            Controls.Add(bar);

            mp = new MediaPlayer(vlc) { EnableHardwareDecoding = true, EnableMouseInput = false, EnableKeyInput = false, Hwnd = video.Handle };
            media = new Media(vlc, p.Url);
            // como no Mac (BufferPlan): 3 s à frente; a memória segue o débito do ficheiro (um 4K a 80 Mbps são ~30 MB)
            media.AddOption(":network-caching=3000");
            media.AddOption(":input-fast-seek");
            media.AddOption(":http-reconnect");
            media.AddOption(":avcodec-hw=d3d11va");
            media.AddOption(":sub-language=" + (p.SubLang == "en" ? "eng" : "pob,por,pt"));
            if (p.AudioLang.Length > 0) media.AddOption(":audio-language=" + p.AudioLang);
            if (p.StartMs > 0) media.AddOption(":start-time=" + (p.StartMs / 1000.0).ToString("0.000", System.Globalization.CultureInfo.InvariantCulture));
            resuming = p.StartMs > 5000;
            // os eventos do VLC chegam noutra thread: nunca chamar o VLC de dentro deles
            mp.EndReached += (a, b) => BeginInvoke(new Action(() => { ended = true; lastTime = length; Close(); }));
            mp.EncounteredError += (a, b) => BeginInvoke(new Action(() =>
            {
                Data.Log("leitor: não foi possível reproduzir");
                if (!Args.Has("--test-data")) MessageBox.Show(this, "Não foi possível reproduzir este vídeo.\nVolta e escolhe outra fonte.", "FramePlay");
                Close();
            }));
            tick.Tick += (a, b) => Tick();
            video.DoubleClick += (a, b) => SetFullscreen(!fullscreen);
            video.MouseClick += (a, b) => Toggle();
            Shown += (a, b) =>
            {
                SetThreadExecutionState(0x80000003);   // o ecrã não se desliga a meio do filme
                mp.Play(media);
                foreach (var u in p.Subs) mp.AddSlave(MediaSlaveType.Subtitle, u.AbsoluteUri, false);
                tick.Start();
                var _ = FetchSubs();
            };
            FormClosing += (a, b) => Finish();
        }

        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); MainForm.DarkTitle(Handle); }

        Button Button(Control row, string text, Action click)
        {
            float s = DeviceDpi / 96f;
            var b = new Button { Text = text, AutoSize = true, FlatStyle = FlatStyle.Flat, ForeColor = Color.White, TabStop = false, MinimumSize = new Size((int)(64 * s), (int)(36 * s)), Margin = new Padding((int)(4 * s), (int)(8 * s), 0, 0) };
            b.FlatAppearance.BorderColor = Color.FromArgb(70, 70, 80);
            b.Click += (a, c) => click();
            row.Controls.Add(b);
            return b;
        }

        // ---------- controlos ----------
        void Toggle() { mp.SetPause(mp.IsPlaying); Report(true); ShowBar(); }
        void SeekTo(long ms)
        {
            if (!mp.IsSeekable) return;
            resuming = false;
            mp.Time = Math.Max(0, length > 0 ? Math.Min(ms, length - 1000) : ms);
            Report(true);
            ShowBar();
        }

        void Menu(Control anchor, IEnumerable<ToolStripMenuItem> items)
        {
            var m = new ContextMenuStrip();
            m.Items.AddRange(items.Cast<ToolStripItem>().ToArray());
            m.Show(anchor, new Point(0, 0), ToolStripDropDownDirection.AboveRight);
        }
        static ToolStripMenuItem Item(string text, bool on, Action click)
        {
            var i = new ToolStripMenuItem(text) { Checked = on };
            i.Click += (a, b) => click();
            return i;
        }
        void AudioMenu() => Menu(audio, mp.AudioTrackDescription.Select(t => Item(t.Id < 0 ? "Sem som" : t.Name, t.Id == mp.AudioTrack, () => mp.SetAudioTrack(t.Id))));
        void SubsMenu()
        {
            var items = mp.SpuDescription.Select(t => Item(t.Id < 0 ? "Sem legendas" : t.Name, t.Id == mp.Spu, () => mp.SetSpu(t.Id))).ToList();
            foreach (var x in external) items.Add(Item(x.Key, false, () => mp.AddSlave(MediaSlaveType.Subtitle, x.Value, true)));
            items.Add(Item("Abrir ficheiro de legendas…", false, () =>
            {
                using (var d = new OpenFileDialog { Filter = "Legendas|*.srt;*.ass;*.ssa;*.vtt;*.sub" })
                    if (d.ShowDialog(this) == DialogResult.OK) mp.AddSlave(MediaSlaveType.Subtitle, new Uri(d.FileName).AbsoluteUri, true);
            }));
            Menu(subs, items);
        }

        /// legendas dos addons da conta (só português e inglês); os endereços nunca vão para os registos
        async Task FetchSubs()
        {
            if (play.Id.Length == 0 || play.SubBases.Count == 0) return;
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
            Data.Log("leitor: legendas dos addons: " + external.Count);
        }

        // ---------- tempo e progresso ----------
        void Tick()
        {
            if (finished) return;
            var len = mp.Length;
            if (len > 0) length = len;
            var t = mp.Time;
            // a voltar ao ponto guardado: o tempo atual (0:05...) não pode escrever por cima do progresso
            if (resuming && t >= play.StartMs - 5000) resuming = false;
            if (t > 0 && !resuming) lastTime = t;
            time.Text = Clock(t) + " / " + Clock(length);
            seek.Value = length > 0 ? (double)Math.Max(0, t) / length : 0;
            pause.Text = mp.IsPlaying ? "Pausa" : "Tocar";
            Report(false);
            var mouse = Cursor.Position;
            if (mouse != lastMouse) { lastMouse = mouse; ShowBar(); }
            else if (fullscreen && mp.IsPlaying && bar.Visible && DateTime.Now - lastMove > TimeSpan.FromSeconds(3.5))
            {
                bar.Visible = false;
                if (!cursorHidden) { Cursor.Hide(); cursorHidden = true; }
            }
        }

        void ShowBar()
        {
            lastMove = DateTime.Now;
            bar.Visible = true;
            if (cursorHidden) { Cursor.Show(); cursorHidden = false; }
        }

        static string Clock(long ms)
        {
            var t = TimeSpan.FromMilliseconds(Math.Max(0, ms));
            return t.TotalHours >= 1 ? t.ToString(@"h\:mm\:ss") : t.ToString(@"m\:ss");
        }

        // um vídeo de menos de 2 minutos num filme ou série é o aviso do debrid, não é progresso
        bool Notice => play.Id.StartsWith("tt") && length > 0 && length < 120000;

        void Report(bool force)
        {
            if (finished || ended || resuming || lastTime <= 0 || Notice) return;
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
            full.Text = on ? "Sair do ecrã inteiro" : "Ecrã inteiro";
            ShowBar();
        }

        protected override bool ProcessCmdKey(ref Message msg, Keys key)
        {
            switch (key)
            {
                case Keys.Space: Toggle(); return true;
                case Keys.Left: SeekTo(mp.Time - 10000); return true;
                case Keys.Right: SeekTo(mp.Time + 10000); return true;
                case Keys.Up: volume.Value = Math.Min(100, volume.Value + 5); ShowBar(); return true;
                case Keys.Down: volume.Value = Math.Max(0, volume.Value - 5); ShowBar(); return true;
                case Keys.M: mp.ToggleMute(); return true;
                case Keys.F: case Keys.F11: SetFullscreen(!fullscreen); return true;
                case Keys.A: ShowBar(); AudioMenu(); return true;
                case Keys.S: ShowBar(); SubsMenu(); return true;
                case Keys.Escape: if (fullscreen) SetFullscreen(false); else Close(); return true;
            }
            return base.ProcessCmdKey(ref msg, key);
        }

        void Finish()
        {
            if (finished) return;
            finished = true;
            tick.Stop();
            if (ended) lastTime = length;
            var t = Notice ? 0 : lastTime;
            // fechado antes de a retoma chegar ao ponto guardado: o progresso fica o que era
            if (resuming) t = play.StartMs;
            SetThreadExecutionState(0x80000000);
            // para «Copiar informações do PC»: codec e tamanho, nunca o título
            foreach (var v in (media.Tracks ?? new MediaTrack[0]).Where(x => x.TrackType == TrackType.Video).Take(1))
                Data.Write(Diagnostico.LastVideo, new { video = Fourcc(v.Codec) + " " + v.Data.Video.Width + "x" + v.Data.Video.Height, hw = hardware });
            if (cursorHidden) Cursor.Show();
            mp.Stop();
            mp.Hwnd = IntPtr.Zero;
            mp.Dispose();
            media.Dispose();
            vlc.Dispose();
            Done?.Invoke(t, length, ended && !Notice);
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
                    Data.Log("estado t=" + mp.Time + " len=" + mp.Length + " a-tocar=" + mp.IsPlaying +
                        " video=" + string.Join(",", tr.Where(x => x.TrackType == TrackType.Video).Select(x => Fourcc(x.Codec) + " " + x.Data.Video.Width + "x" + x.Data.Video.Height)) +
                        " audio=" + string.Join(",", tr.Where(x => x.TrackType == TrackType.Audio).Select(x => Fourcc(x.Codec) + " " + x.Data.Audio.Channels + "c")) +
                        " faixaAudio=" + mp.AudioTrack + " faixasAudio=" + mp.AudioTrackCount + " legenda=" + mp.Spu + " legendas=" + mp.SpuCount +
                        " descodificados=" + st.DecodedVideo + " mostrados=" + st.DisplayedPictures + " perdidos=" + st.LostPictures + " som=" + st.DecodedAudio + " buffersSom=" + st.PlayedAudioBuffers);
                    break;
                case "p-pause": Toggle(); break;
                case "p-seek": SeekTo(long.Parse(a[1])); break;
                case "p-audio": var at = mp.AudioTrackDescription.Where(x => x.Id >= 0).ToList(); if (at.Count > 0) mp.SetAudioTrack(at[int.Parse(a[1]) % at.Count].Id); break;
                case "p-sub": var sp = mp.SpuDescription.Where(x => x.Id >= 0).ToList(); if (sp.Count > 0) mp.SetSpu(sp[int.Parse(a[1]) % sp.Count].Id); break;
                case "p-slave": mp.AddSlave(MediaSlaveType.Subtitle, a[1], true); break;
                case "p-fs": SetFullscreen(!fullscreen); break;
                case "p-shot": mp.TakeSnapshot(0, a[1], 0, 0); break;
                case "p-close": Close(); break;
            }
        }
        static string Fourcc(uint c) => new string(new[] { (char)(c & 255), (char)(c >> 8 & 255), (char)(c >> 16 & 255), (char)(c >> 24 & 255) });
    }

    /// a linha do tempo: clicar ou arrastar escolhe o ponto
    sealed class Seek : Control
    {
        public event Action<double> Picked;
        double value;
        public double Value { get => value; set { var v = Math.Max(0, Math.Min(1, value)); if (Math.Abs(v - this.value) > 0.0005) { this.value = v; Invalidate(); } } }
        public Seek() { DoubleBuffered = true; ResizeRedraw = true; SetStyle(ControlStyles.Selectable, false); }
        protected override void OnPaint(PaintEventArgs e)
        {
            int h = Math.Max(4, Height / 5), y = (Height - h) / 2, pad = Height / 2, w = Width - 2 * pad;
            using (var back = new SolidBrush(Color.FromArgb(70, 70, 80)))
            using (var red = new SolidBrush(Color.FromArgb(242, 67, 77)))
            {
                e.Graphics.FillRectangle(back, pad, y, w, h);
                e.Graphics.FillRectangle(red, pad, y, (int)(w * value), h);
                e.Graphics.FillEllipse(red, pad + (int)(w * value) - h, y - h / 2, 2 * h, 2 * h);
            }
        }
        protected override void OnMouseUp(MouseEventArgs e)
        {
            int pad = Height / 2;
            Picked?.Invoke(Math.Max(0, Math.Min(1, (e.X - pad) / (double)Math.Max(1, Width - 2 * pad))));
        }
    }
}
