using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Threading.Tasks;
using FramePlay.Regras;
using LibVLCSharp.Shared;
using LibVLCSharp.Shared.Structures;

namespace FramePlay
{
    /// O que o leitor faz para além de tocar (o PlayerFlow e a recuperação do Mac): as decisões estão em Regras/, aqui só se ligam ao libVLC, à rede e à camada.
    sealed partial class PlayerForm
    {
        const int MaxSwitches = 3, MaxRefresh = 3;
        const string Memory = "faixas.json";

        readonly StallWatchdog watchdog = new StallWatchdog();
        readonly ResumeGuard resume = new ResumeGuard();
        readonly SlowDetector slow = new SlowDetector();
        readonly Gate gate = new Gate();
        SkipMarks marks = new SkipMarks();
        Src cur;
        CreditsAt credits;
        Episode nextEpisode;
        Src nextSource;
        string nextId, nextName, nextPic;
        SlowSource.Choice slowChoice;
        int skipFill = -1;
        Trecho? skip;
        bool nextResolving, started, userPaused, recapDone, introDone, probing, rebuilding, switching, tracksApplied, subsFetched, not4kChecked, fatal, endReached, failed;
        int openRetries, refreshes, pendingAudio = int.MinValue, pendingSub = int.MinValue;
        long recoverAt, marksAt, creditsAtMs, slowUntil, countdownMs = -1, countdownSecond = -1, lastSeen = -1, graceUntil, openedAt, renewedAtGood = -1000000;

        /// o que o MainForm faz depois de fechar: abrir outro vídeo (próximo episódio, outra fonte) ou a janela de fontes do episódio
        public Play NextPlay { get; private set; }
        public string PickerId { get; private set; }
        /// onde começa o genérico (ms), só quando se sabe pelo vídeo ou pela legenda
        public long Credits => credits != null && credits.How != "fim" ? credits.Ms : 0;
        public event Action<string, int> Not4k;

        bool IsSeries => play.Type == "series" && EpisodeFlow.ParseEpisodeId(play.Id) != null;
        double Seconds => clock.ElapsedMilliseconds / 1000.0;

        void BeginFlow()
        {
            cur = new Src { Addon = play.SourceAddon, Name = play.SourceName, Title = play.SourceTitle, Filename = play.SourceFile, Size = play.SourceSize, Url = play.Url.OriginalString };
            if (cur.Size <= 0) cur.Size = EpisodeFlow.SizeFromText(cur.Title);
            play.TriedIds.Add(EpisodeFlow.Identity(cur));
            play.TriedUrls.Add(cur.Url);
            if (play.StartMs > 5000) resume.Begin(play.StartMs, Seconds);
            openedAt = Now;
        }

        // ---------- a cada ~0,4 s ----------
        void Recover(long t)
        {
            if (Now - recoverAt < 400) return;
            recoverAt = Now;
            if (fatal || switching || rebuilding || Now < graceUntil) { watchdog.Reset(Seconds, t); return; }
            var state = mp.State;
            if (t > 0 && mp.IsPlaying) started = true;
            if (!started)
            {
                // nunca chegou a tocar: erro ou abertura pendurada, volta a tentar (2 vezes) e depois passa à fonte seguinte
                var hung = Now - openedAt > 75000;
                if ((failed || state == VLCState.Error || state == VLCState.Ended || hung) && openRetries <= 2)
                {
                    if (++openRetries <= 2) Rebuild(hung ? "abertura parada há 75 s" : "erro ao abrir", play.StartMs);
                    else { var _ = GiveUp(play.StartMs); }
                }
                StartStep();
                return;
            }
            if (slowUntil == long.MaxValue) { slowUntil = 0; Post(new { type = "card", id = "slow" }); Data.Log("FONTE_LENTA abriu ao fim de " + startWaited / 1000 + " s"); }
            if (mp.Length > 0 || t > 0) slowTick(t);
            CheckNotice();
            var seen = state == VLCState.Opening ? PlayState.Opening : state == VLCState.Buffering ? PlayState.Buffering : state == VLCState.Playing ? PlayState.Playing :
                       state == VLCState.Paused ? (userPaused ? PlayState.Paused : PlayState.Buffering) : state == VLCState.Stopped ? PlayState.Stopped :
                       endReached || state == VLCState.Ended ? PlayState.Ended : state == VLCState.Error || failed ? PlayState.Error : PlayState.Other;
            var act = watchdog.Observe(Seconds, endReached ? lastTime : Math.Max(0, t), length, seen, true, userPaused);
            switch (act.Act)
            {
                case Act.Finish: Finished(); break;
                case Act.Resume: Data.Log("recuperação 1/3 em " + t + " ms"); mp.Play(); var _ = Probe(t); break;
                case Act.Reseek: Data.Log("recuperação 2/3 em " + act.At + " ms"); mp.Time = act.At; break;
                case Act.Rebuild: var __ = Probe(act.At); Rebuild(act.Why, act.At); break;
                case Act.GiveUp: Data.Log("recuperação: desisto (" + act.Why + ")"); var ___ = GiveUp(t); break;
            }
        }

        // o filme que não chega a abrir (a regra está em SlowSource.Start)
        long startWaited, startSeen;
        bool startAsked, startShown, startKept;
        SlowSource.Choice startFound;

        async void StartStep()
        {
            if (startSeen > 0) startWaited += Math.Min(1000, Now - startSeen);
            startSeen = Now;
            if (startKept || switching || finished || userPaused || play.Bases.Count == 0 || play.Id.Length == 0) return;
            switch (SlowSource.Start(startWaited, startAsked, startFound, startShown))
            {
                case SlowSource.StartStep.Search:
                    startAsked = true;
                    Data.Log("FONTE_LENTA ainda não abriu ao fim de " + startWaited / 1000 + " s: procura outra");
                    startFound = play.Switches < MaxSwitches ? SlowSource.Choose(cur, await Streams(play.Bases, VideoType, play.Id), play.TriedIds, play.TriedUrls) : new SlowSource.Choice();
                    break;
                case SlowSource.StartStep.Show:
                    startShown = true;
                    slowUntil = long.MaxValue;   // fica até o filme abrir ou a pessoa escolher
                    ShowSlow(startFound);
                    Data.Log("FONTE_LENTA não abriu ao fim de " + startWaited / 1000 + " s trocou=nao (aviso)");
                    break;
                case SlowSource.StartStep.Swap:
                    startKept = true;
                    Data.Log("FONTE_LENTA não abriu ao fim de " + startWaited / 1000 + " s trocou=sim (sozinha, " + SlowSource.ReportText(startFound, EpisodeFlow.Height(cur)) + ")");
                    NextPlay = Swap(startFound.Src, play.StartMs);
                    Close();
                    break;
            }
        }

        void ShowSlow(SlowSource.Choice c)
        {
            slowChoice = c;
            Post(new { type = "card", id = "slow", head = Textos.T(SlowSource.TitleWarn), text = "", a = Textos.T(SlowSource.BtnKeep), b = Textos.T(SlowSource.ButtonText(c, EpisodeFlow.Height(cur))) });
        }

        void slowTick(long t)
        {
            var stalled = t == lastSeen && !userPaused;
            lastSeen = t;
            if (slow.Tick(Seconds, stalled, userPaused || resume.Active || seeker.HoldsUi(Now))) { var _ = OfferSwap(); }
            if (slowUntil > 0 && Now > slowUntil) { slowUntil = 0; Post(new { type = "card", id = "slow" }); }
        }

        bool noticeChecked, noticePending;
        long noticeLen, noticeAt;

        /// um ficheiro curto de um título de dezenas de minutos é o vídeo de aviso do serviço: passa à fonte seguinte (a regra do SourceNotice.byDuration). Só um ficheiro curto pede a ficha
        async void CheckNotice()
        {
            if (noticeChecked || length <= 0) return;
            if (!DebridNotice) { noticeChecked = true; return; }
            if (noticeLen != length) { noticeLen = length; noticeAt = Now; return; }   // a primeira duração pode estar errada
            if (Now - noticeAt < 1000) return;
            noticeChecked = noticePending = true;
            long minutes = 0;
            var id = IsSeries ? EpisodeFlow.SeriesId(play.Id) : play.Id;
            using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(8), MaxResponseContentBufferSize = 8 << 20 })
                foreach (var b in new[] { play.MetaBase, "https://v3-cinemeta.strem.io" }.Where(b => b.StartsWith("http")))
                {
                    var o = await GetJson(http, b.TrimEnd('/') + "/meta/" + VideoType + "/" + Uri.EscapeDataString(id) + ".json");
                    var text = (o != null && o.TryGetValue("meta", out var m) ? m as Dictionary<string, object> : null).Str("runtime");
                    var h = System.Text.RegularExpressions.Regex.Match(text, @"(\d{1,2})\s*h(?:\D+(\d{1,2}))?");
                    var n = System.Text.RegularExpressions.Regex.Match(text, @"\d{1,4}");
                    minutes = h.Success ? long.Parse(h.Groups[1].Value) * 60 + (h.Groups[2].Success ? long.Parse(h.Groups[2].Value) : 0) : n.Success ? long.Parse(n.Value) : 0;
                    if (minutes > 0) break;
                }
            noticePending = false;
            if (finished || switching) return;
            if (minutes >= 15 && noticeLen * 10 <= minutes * 60000) { Data.Log("fonte de aviso: o ficheiro dura " + noticeLen / 1000 + " s e o título " + minutes + " min"); await GiveUp(play.StartMs); }
            else if (endReached) Finished();
        }

        /// o filme chegou ao fim: passa ao episódio seguinte ou fecha
        void Finished()
        {
            if (noticePending) return;   // o aviso acabou antes do veredito
            ended = true; lastTime = length;
            if (IsSeries && nextId != null && !gate.Cancelled) Advance();
            else Close();
        }

        /// ligação HTTP nova na mesma posição, com as mesmas faixas e o mesmo atraso
        async void Rebuild(string why, long at)
        {
            if (rebuilding || finished) return;
            rebuilding = true;
            Data.Log("recuperação 3/3 em " + at + " ms: " + why);
            if (started) Notice("A ligação falhou — a recuperar…", 6000);
            if (pendingAudio == int.MinValue && mp.AudioTrackCount > 0) { pendingAudio = mp.AudioTrack; pendingSub = cues == null ? mp.Spu : int.MinValue; }
            // o link do debrid pode ter expirado: pede o do mesmo ficheiro outra vez
            if (play.Bases.Count > 0 && refreshes < MaxRefresh && (watchdog.Rebuilds >= 2 || why.Contains("erro") || why.Contains("fechada") || why.Contains("parou"))) await Refresh();
            if (finished) return;
            mp.Stop();
            var old = media;
            media = NewMedia(new Uri(cur.Url), at);
            old.Dispose();
            endReached = failed = false;
            mp.Play(media);
            mp.SetSpuDelay(delayMs * 1000);
            openedAt = Now; graceUntil = Now + 3000; rebuilding = false;
        }

        /// depois de refazer a ligação: repõe o áudio e a legenda que estavam
        void RestoreTracks()
        {
            if (pendingAudio == int.MinValue || mp.AudioTrackCount <= 0) return;
            mp.SetAudioTrack(pendingAudio);
            if (pendingSub != int.MinValue) mp.SetSpu(pendingSub);
            pendingAudio = pendingSub = int.MinValue;
        }

        // ---------- fontes ----------
        static async Task<List<Src>> Streams(List<KeyValuePair<string, string>> bases, string type, string id)
        {
            var all = new List<Src>();
            using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(8), MaxResponseContentBufferSize = 8 << 20 })
                await Task.WhenAll(bases.Select(async b =>
                {
                    var o = await GetJson(http, b.Value + "/stream/" + Uri.EscapeDataString(type) + "/" + Uri.EscapeDataString(id) + ".json");
                    var found = o.List("streams").OfType<Dictionary<string, object>>().Select(s => EpisodeFlow.From(s, b.Key)).Where(s => s.Url.Length > 0).ToList();
                    all.AddRange(found);   // todas as continuações voltam à thread da janela
                }));
            return all;
        }

        static async Task<Dictionary<string, object>> GetJson(HttpClient http, string url)
        {
            try { return Json.Obj(await http.GetStringAsync(url)); }
            catch (Exception e) when (e is HttpRequestException || e is TaskCanceledException || e is UriFormatException || e is InvalidOperationException || e is ArgumentException) { return null; }
        }

        string VideoType => IsSeries ? "series" : "movie";

        async Task<bool> Refresh()
        {
            refreshes++;
            var r = EpisodeFlow.Refresh(cur, await Streams(play.Bases, VideoType, play.Id));
            if (r == null || r.Url == cur.Url) return false;
            cur.Url = r.Url; play.TriedUrls.Add(r.Url);
            motor?.Enviar(new { c = "url", url = r.Url });
            Notice("Ligação renovada ✓", 2000);
            return true;
        }

        /// o link morreu de vez? renova-o uma vez; se não der, passa logo à fonte de reserva
        async Task Probe(long at)
        {
            if (probing || play.Bases.Count == 0 || play.Switches >= MaxSwitches) return;
            probing = true;
            try
            {
                var url = cur.Url;
                var why = await Task.Run(() => Dead(url));
                if (finished || why == null || url != cur.Url || switching) return;
                Data.Log("recuperação: a fonte está morta (" + why + ")");
                if (lastTime > renewedAtGood + 60000 && refreshes < MaxRefresh && await Refresh()) { renewedAtGood = lastTime; rebuilding = false; Rebuild("link renovado", at); }
                else await GiveUp(at);
            }
            finally { probing = false; }
        }

        static string Dead(string url)
        {
            try
            {
                var q = (HttpWebRequest)WebRequest.Create(url);
                q.Timeout = 3000; q.UserAgent = "FramePlay"; q.AddRange(0, 0);
                using (var r = (HttpWebResponse)q.GetResponse()) return DeadLink.Classify((int)r.StatusCode, DeadLink.NetError.Other);
            }
            catch (WebException e)
            {
                var status = (e.Response as HttpWebResponse)?.StatusCode;
                var error = e.Status == WebExceptionStatus.ConnectFailure ? DeadLink.NetError.Refused : e.Status == WebExceptionStatus.NameResolutionFailure ? DeadLink.NetError.Dns : DeadLink.NetError.Other;
                return DeadLink.Classify(status == null ? (int?)null : (int)status, error);
            }
            catch (Exception e) when (e is UriFormatException || e is NotSupportedException || e is InvalidOperationException) { return null; }
        }

        /// outro vídeo do mesmo título: o pedido que o MainForm abre quando este fechar
        Play Swap(Src s, long at)
        {
            var p = play.With(s, play.Id, at, play.Title);
            p.Switches = play.Switches + 1;
            p.Notice = "Fonte trocada ✓";
            p.TriedIds.Add(EpisodeFlow.Identity(s));
            return p;
        }

        List<Src> outras = new List<Src>();

        /// o motor viu que nenhuma legenda do título bate com a do próprio vídeo: é outro episódio ou outra série. Dá-lhe as outras fontes para ele achar a certa
        async Task OutroVideo()
        {
            if (play.Bases.Count > 0 && play.Id.Length > 0 && play.Switches < MaxSwitches) outras = await Streams(play.Bases, VideoType, play.Id);
            if (finished) return;
            if (outras.Count == 0) { VideoCerto(""); return; }
            Func<Src, object> f = s => new { addon = s.Addon, nome = s.Name, texto = s.Title, ficheiro = s.Filename, tamanho = s.Size, url = s.Url };
            motor?.Enviar(new { c = "fontes", actual = f(cur), lista = outras.Select(f).ToList(), ids = play.TriedIds.ToList(), urls = play.TriedUrls.ToList(), titulo = play.Title });
        }

        void VideoCerto(string url)
        {
            if (finished || switching) return;
            var s = outras.FirstOrDefault(x => x.Url == url);
            if (s == null) { Notice("As legendas não batem com este vídeo: pode ser outro episódio ou outra série. Escolhe outra fonte", 10000); return; }
            Data.Log("vídeo errado: fonte trocada");
            NextPlay = Swap(s, Math.Max(mp.Time, lastTime));
            NextPlay.Notice = "O ficheiro era de outro vídeo: fonte trocada";
            Close();
        }

        async Task GiveUp(long at)
        {
            if (switching || finished) return;
            at = Math.Max(at, lastTime);
            if (play.Bases.Count > 0 && play.Switches < MaxSwitches)
            {
                switching = true;
                Notice("A procurar outra fonte…", 4000);
                var pick = EpisodeFlow.Fallback(cur, await Streams(play.Bases, VideoType, play.Id), play.TriedIds, play.TriedUrls);
                switching = false;
                if (finished) return;
                if (pick != null) { Data.Log("fonte de reserva: troca em " + at + " ms"); NextPlay = Swap(pick, at); Close(); return; }
            }
            fatal = true;
            Data.Log("leitor: não foi possível reproduzir");
            Post(new { type = "fatal", text = Textos.T(started ? "A ligação ao vídeo perdeu-se.\nVolta e escolhe outra fonte." : "Não foi possível reproduzir este vídeo.\nVolta e escolhe outra fonte.") });
        }

        async Task OfferSwap()
        {
            if (play.Bases.Count == 0 || play.Id.Length == 0) return;
            Data.Log("FONTE_LENTA paragens=" + slow.StopsTotal + " parado_s=" + (int)slow.StalledTotalS);
            var c = play.Switches < MaxSwitches ? SlowSource.Choose(cur, await Streams(play.Bases, VideoType, play.Id), play.TriedIds, play.TriedUrls) : new SlowSource.Choice();
            if (finished) return;
            slowUntil = Now + (long)(SlowSource.ShowSeconds * 1000);
            ShowSlow(c);
        }

        /// onde acaba a conversa: a legenda em uso, corrigida pelas outras (EpisodeFlow.AgreedEnd)
        long UltimaFala()
        {
            var mine = EpisodeFlow.SpeechEnd(cues); var others = fins.ToList();
            others.Remove(mine);   // a própria não é testemunha
            return EpisodeFlow.AgreedEnd(mine > 0 ? mine + delayMs : 0, others);
        }

        // ---------- próximo episódio, saltar resumo/abertura, genérico, 4K ----------
        void FlowTick(long t)
        {
            if (!started || switching || t <= 0 || length <= 0) return;
            if (!tracksApplied && mp.AudioTrackCount > 0 && (subsFetched || Now - openedAt > 8000)) { tracksApplied = true; ApplyRemembered(); }
            if (!not4kChecked) Check4k();
            if (Now - marksAt > 4000)
            {
                marksAt = Now;
                var chapters = mp.FullChapterDescriptions(-1) ?? new ChapterDescription[0];
                var names = chapters.Select(c => c.Name ?? "").ToList();
                var starts = chapters.Select(c => c.TimeOffset).ToList();
                if (length >= 4 * 60000) credits = EpisodeFlow.CreditsStart(length, names, starts, UltimaFala());
                if (IsSeries) marks = SkipMarks.Of(names, starts, length, aberturaPeloSom);
            }
            Func<Trecho?, bool> inside = r => r != null && t >= r.Value.From && t < r.Value.To - 1500;
            var recap = !recapDone && inside(marks.Recap);
            var now = recap ? marks.Recap : !introDone && inside(marks.Intro) ? marks.Intro : null;
            if (gate.Shown) now = null;
            var fill = now == null ? -1 : (int)(50 * (t - now.Value.From) / Math.Max(1, now.Value.To - 1500 - now.Value.From)) * 2;   // de 2 em 2 %
            if (now.HasValue != skip.HasValue || fill != skipFill) Post(new { type = "skip", label = Textos.T(now == null ? "" : recap ? "Saltar resumo" : "Saltar abertura"), f = fill });
            skipFill = fill;
            skip = now;
            if (!IsSeries) return;
            if (nextId == null && !nextResolving && t >= length / 2 && length >= gate.MinLenMs) { var _ = ResolveNext(); }
            if (nextId == null || credits == null) return;
            switch (gate.Step(t, length, credits.Ms, userPaused, true))
            {
                case Gate.Change.Show: countdownMs = EpisodeFlow.CountdownSeconds * 1000; countdownSecond = -1; break;
                case Gate.Change.Hide: countdownMs = -1; Post(new { type = "card", id = "next" }); break;
            }
        }

        /// a contagem do cartão (parada em pausa), a cada tick
        void Countdown(long elapsed)
        {
            if (countdownMs < 0) return;
            if (!userPaused) countdownMs -= elapsed;
            if (countdownMs <= 0) { Advance(); return; }
            var s = (countdownMs + 999) / 1000;
            if (s == countdownSecond) return;
            countdownSecond = s;
            Post(new { type = "card", id = "next", head = Textos.T(nextSource != null ? "A seguir" : "Escolher a fonte"), ep = "T" + nextEpisode.Season + " E" + nextEpisode.Number, text = nextName, pic = nextPic, f = 100 - 100 * (s - 1) / EpisodeFlow.CountdownSeconds, b = Textos.T("Próximo episódio"), a = Textos.T("Cancelar") });
        }

        async Task ResolveNext()
        {
            nextResolving = true;
            var series = EpisodeFlow.SeriesId(play.Id);
            List<IDictionary<string, object>> videos = null;
            using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(8), MaxResponseContentBufferSize = 8 << 20 })
                foreach (var b in new[] { play.MetaBase, "https://v3-cinemeta.strem.io" }.Where(b => b.StartsWith("http")))
                {
                    var o = await GetJson(http, b.TrimEnd('/') + "/meta/series/" + Uri.EscapeDataString(series) + ".json");
                    var meta = o != null && o.TryGetValue("meta", out var m) ? m as Dictionary<string, object> : null;
                    videos = meta.List("videos").OfType<IDictionary<string, object>>().ToList();
                    if (videos.Count > 0) break;
                }
            var id = EpisodeFlow.NextEpisodeId(videos, play.Id, DateTime.UtcNow.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture));
            if (id == null || finished) { Data.Log("próximo episódio: não há"); return; }
            var ep = EpisodeFlow.ParseEpisodeId(id);
            var v = videos.OfType<Dictionary<string, object>>().First(x => x.Str("id") == id);
            var name = v.Str("name").Length > 0 ? v.Str("name") : v.Str("title");
            var found = play.Bases.Count > 0 ? await Streams(play.Bases, "series", id) : new List<Src>();
            nextSource = EpisodeFlow.MatchNext(cur, found);
            nextEpisode = ep; nextName = name; nextPic = v.Str("thumbnail").StartsWith("http") ? v.Str("thumbnail") : "";
            nextId = id;
            if (nextSource != null) motor?.Enviar(new { c = "seguinte", id, url = nextSource.Url });   // legendas, hash e abertura dele prontos antes de abrir
            Data.Log("próximo episódio: T" + ep.Season + "E" + ep.Number + " fontes=" + found.Count + " igual=" + (nextSource != null ? "sim" : "nao"));
        }

        /// «Ver agora», fim da contagem ou fim do vídeo
        void Advance()
        {
            if (nextId == null || finished) return;
            countdownMs = -1;
            ended = true; lastTime = length;
            if (nextSource != null)
            {
                var title = System.Text.RegularExpressions.Regex.Replace(play.Title, @"T\d+\s*E\d+\s*$", "T" + nextEpisode.Season + " E" + nextEpisode.Number);
                NextPlay = play.With(nextSource, nextId, 0, title);
            }
            else PickerId = nextId;
            Close();
        }

        void Card(string id, string button)
        {
            Post(new { type = "card", id });
            if (id == "next")
            {
                if (button == "b") Advance();
                else { gate.Cancel(); countdownMs = -1; }
                return;
            }
            slowUntil = 0; startKept = true;
            if (button != "b") return;
            Data.Log("FONTE_LENTA trocou=sim (" + SlowSource.ReportText(slowChoice, EpisodeFlow.Height(cur)) + ")");
            if (slowChoice?.Src != null) NextPlay = Swap(slowChoice.Src, started ? Math.Max(mp.Time, lastTime) : play.StartMs);
            else if (play.Id.Length > 0) PickerId = play.Id;
            Close();
        }

        void SkipNow()
        {
            if (skip == null) return;
            if (!recapDone && marks.Recap != null && marks.Recap.Value.To == skip.Value.To) recapDone = true; else introDone = true;
            var to = skip.Value.To;
            skip = null;
            Post(new { type = "skip", label = "" });
            Seek(to); CommitSeek();
        }

        /// a fonte dizia 4K e a imagem mede menos: o site guarda (window.gfNot4k)
        void Check4k()
        {
            uint w = 0, h = 0;
            if (!mp.Size(0, ref w, ref h) || w == 0 || h == 0) return;
            not4kChecked = true;
            if (play.SourceClaim4k && play.SourceKey.Length > 0 && h < 2000 && w < 3000) { Data.Log("4K real: não é 4K (" + h + " px)"); Not4k?.Invoke(play.SourceKey, (int)h); }
        }

        // ---------- áudio e legenda por série e por perfil ----------
        string Key(string what) => TrackMemory.Scoped(play.Profile, what + ":" + EpisodeFlow.SeriesId(play.Id.Length > 0 ? play.Id : play.Url.AbsolutePath));
        static string Remembered(string key) { var v = Data.Read(Memory).Str(key); return v.Length > 0 ? v : null; }
        void Remember(string key, string value)
        {
            if (value == null) return;
            var d = Data.Read(Memory) ?? new Dictionary<string, object>();
            d[key] = value;
            Data.Write(Memory, d);
        }
        string SubLanguage => TrackMemory.DecideSubLang(Remembered(Key("slang")), play.SubLang, TrackMemory.AudioKey(mp.AudioTrackDescription.FirstOrDefault(a => a.Id == mp.AudioTrack).Name));

        void ApplyRemembered()
        {
            var audio = mp.AudioTrackDescription.Where(a => a.Id >= 0).ToList();
            var names = audio.Select(a => a.Name).ToList();
            var pick = TrackMemory.DecideAudio(Remembered(Key("aud")), play.AudioLang, Remembered(TrackMemory.Scoped(play.Profile, "aud-global")), names, audio.FindIndex(a => a.Id == mp.AudioTrack));
            if (pick != null) mp.SetAudioTrack(audio[pick.Value].Id);
            var kind = Remembered(Key("sub"));
            var all = SubChoices();
            if (kind == TrackMemory.SubOff) { Pick("s:-1", false); return; }
            var want = kind == TrackMemory.SubEn ? "en" : SubLanguage;
            var label = NomeDaLingua(want);
            // a do vídeo primeiro (está certa); senão a primeira descarregada
            var choice = all.Where(c => c.Key.StartsWith("s:") && c.Value.StartsWith(label)).Concat(all.Where(c => c.Key.StartsWith("x:") && c.Value.StartsWith(label))).Select(c => c.Key).FirstOrDefault();
            if (choice != null && choice != CurrentSub()) Pick(choice, false);
        }

        void RememberPick(string id)
        {
            if (id.StartsWith("a:"))
            {
                var name = mp.AudioTrackDescription.FirstOrDefault(a => "a:" + a.Id == id).Name;
                var k = TrackMemory.AudioKey(name);
                Remember(Key("aud"), k);
                Remember(TrackMemory.Scoped(play.Profile, "aud-global"), k);
            }
            else if (id.StartsWith("s:") || id.StartsWith("x:"))
            {
                escolheuLegenda = true;
                Remember(Key("sub"), TrackMemory.SubKind(SubChoices().FirstOrDefault(c => c.Key == id).Value));
            }
        }

        // ---------- «Reportar um problema» ----------
        const string Reports = "https://frameplay-relatorios.frameplay-casa.workers.dev";   // o mesmo servidor do Mac (só escreve)

        async Task Report()
        {
            var t = Math.Max(0, mp.Time);
            var lines = File.Exists(Path.Combine(Data.Dir, "app.log")) ? File.ReadAllLines(Path.Combine(Data.Dir, "app.log")) : new string[0];
            var body = "FramePlay " + Updater.Shown + " | REPORTE | Windows\nPEDIDO PELO UTILIZADOR (menu de legendas)\ntítulo " + play.Id + " «" + play.Title + "»\n" +
                "posição " + t / 1000 + " s de " + length / 1000 + " s | a tocar=" + mp.IsPlaying + "\nlegenda: faixa " + mp.Spu + " | atraso " + delayMs + " ms | áudio faixa " + mp.AudioTrack +
                "\nperfil=" + TrackMemory.ShortProfile(play.Profile) + " lingua=" + play.SubLang + " audio=" + play.AudioLang + "\n" +
                SlowSource.RedeLine(cur.Size, length, 0, 0, 0, slow.StopsTotal, (int)slow.StalledTotalS) + "\n\nregisto recente:\n" + string.Join("\n", lines.Skip(Math.Max(0, lines.Length - 160)));
            body = Sanitizer.Clean(body);   // ponto único de saída
            // nos testes nada vai para o servidor verdadeiro
            var to = Args.Get("--test-report") ?? (Args.Has("--test-data") ? null : Reports);
            var ok = to != null;
            if (ok)
                try
                {
                    using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(15) })
                        for (var i = 0; i < Math.Min(4, (body.Length + 3599) / 3600) && ok; i++)
                        {
                            var q = new HttpRequestMessage(HttpMethod.Post, to) { Content = new StringContent(body.Substring(i * 3600, Math.Min(3600, body.Length - i * 3600))) };
                            q.Headers.TryAddWithoutValidation("User-Agent", "FramePlay-crash");
                            q.Headers.TryAddWithoutValidation("Title", "FramePlay " + Updater.Shown + " REPORTE");
                            q.Headers.TryAddWithoutValidation("Tags", "rotating_light");
                            ok = (await http.SendAsync(q)).IsSuccessStatusCode;
                        }
                }
                catch (Exception e) when (e is HttpRequestException || e is TaskCanceledException || e is InvalidOperationException) { ok = false; }
            Data.Log("REPORTE: " + (ok ? "enviado" : "não enviado"));
            Notice(ok ? "Relatório enviado ✓" : "Não consegui enviar o relatório", 3000);
        }
    }
}
