// Os mesmos casos que o Mac corre em mac/tests/{seekcoalesce,recovery,episodeflow,trackmemory,lenta,saltar,sanitizer}: não há uma terceira interpretação.
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using FramePlay;
using FramePlay.Regras;

static partial class Testes
{
    static int fails, total;
    static void Check(string what, object got, object want)
    {
        total++;
        if (!Equals(got, want)) { Console.WriteLine("FALHA " + what + ": obtido " + (got ?? "null") + ", esperado " + (want ?? "null")); fails++; }
    }

    static int Main(string[] args)
    {
        Saltos(); Cortes(); Retoma(); Episodios(); Faixas_(); Lenta(); Saltar();
        Limpeza(args.Length > 0 ? args[0] : "tools/relatorios/sanitizar-casos.tsv");
        Console.WriteLine(fails == 0 ? "TUDO OK: " + total + " casos" : fails + " FALHAS em " + total);
        return fails == 0 ? 0 : 1;
    }

    static void Limpeza(string path)
    {
        var n = 0;
        foreach (var line in File.ReadAllText(path).Split('\n'))
        {
            var l = line.TrimEnd('\r');
            if (l.Length == 0 || l.StartsWith("#")) continue;
            var p = l.Split('\t');
            var got = Sanitizer.Clean(p[0]);
            Check("limpeza: " + p[0], got, p[1]);
            Check("limpeza idempotente: " + p[0], Sanitizer.Clean(got), got);
            n++;
        }
        Check("limpeza: casos suficientes", n >= 15, true);
    }

    static void Saltos()
    {
        const long LEN = 7200000;
        var c = new SeekCoalescer();
        Check("1.º toque mostra já", c.Tap(10000, 0, 100000, LEN), 110000L);
        Check("2.º toque", c.Tap(10000, 100, 100000, LEN), 120000L);
        Check("3.º toque", c.Tap(10000, 200, 100000, LEN), 130000L);
        Check("janela conta do último toque", c.Due(400), false);
        Check("janela acabou", c.Due(500), true);
        Check("um só seek de +30 s", c.Commit(), 130000L);
        Check("nada mais por enviar", c.Commit(), -1L);
        c = new SeekCoalescer(); c.Tap(10000, 1000, 50000, LEN);
        Check("antes dos 150 ms", c.Due(1149), false);
        Check("aos 150 ms", c.Due(1150), true);
        Check("a barra fica retida", c.HoldsUi(1010), true);
        Check("destino mostrado", c.ShownTarget(1010), 60000L);
        c = new SeekCoalescer();
        Check("recuar não passa de 0", c.Tap(-10000, 0, 4000, LEN), 0L); c.Commit();
        Check("avançar não passa do fim", c.Tap(10000, 10, LEN - 3000, LEN), LEN - 1000);
        c = new SeekCoalescer(); c.Tap(10000, 0, 100000, LEN); var t = c.Commit();
        Check("o seek segue", c.Started(100000, t, 300, true), true);
        Check("2.º toque parte do destino", c.Tap(10000, 700, 100400, LEN), 120000L);
        c = new SeekCoalescer(); c.Started(100000, 110000, 0, true);
        Check("tempo velho não conta", c.OnTime(100300, 300), false);
        Check("barra retida", c.HoldsUi(300), true);
        Check("chegou", c.OnTime(110100, 900), true);
        Check("barra solta", c.HoldsUi(900), false);
        Check("já não voa", c.Flying, false);
        c = new SeekCoalescer(); c.Started(100000, 110000, 0, true);
        Check("aterra numa chave antes do destino", c.OnTime(106000, 800), true);
        c = new SeekCoalescer(); c.Started(100000, 110000, 0, true);
        Check("aterrou fora da trajetória velha", c.OnTime(103500, 500), true);
        c = new SeekCoalescer(); c.Started(100000, 110000, 0, true);
        Check("tempo velho 1", c.OnTime(100000, 100), false);
        Check("tempo velho 2", c.OnTime(100450, 450), false);
        Check("tempo velho 3", c.OnTime(101200, 1200), false);
        c = new SeekCoalescer(); c.Started(100000, 70000, 0, false);
        Check("pausado: o tempo velho não se mexe", c.OnTime(100000, 2000), false);
        Check("pausado: chegou", c.OnTime(70020, 2500), true);
        c = new SeekCoalescer(); c.Started(0, 60000, 1000, true);
        Check("indicador antes dos 400 ms", c.SpinnerWanted(1399), false);
        Check("indicador aos 400 ms", c.SpinnerWanted(1400), true);
        Check("chegou", c.OnTime(60100, 1500), true);
        Check("indicador some", c.SpinnerWanted(1600), false);
        c = new SeekCoalescer(); c.Started(0, 60000, 0, true);
        Check("retido até 10 s", c.HoldsUi(9999), true);
        Check("larga aos 10 s", c.HoldsUi(10000), false);
        Check("sem indicador aos 10 s", c.SpinnerWanted(10000), false);
        Check("a próxima leitura fecha o voo", c.OnTime(1000, 10001), true);
        c = new SeekCoalescer();
        Check("1.º", c.Started(0, 60000, 0, true), true);
        Check("mesmo destino não se repete", c.Started(100, 60000, 200, true), false);
        Check("destino novo segue", c.Started(100, 70000, 300, true), true);
        c = new SeekCoalescer(); c.Started(100000, 100800, 0, true);
        Check("salto pequeno não espera", c.OnTime(100200, 100), true);
        c = new SeekCoalescer(); c.Tap(10000, 0, 1000, LEN); c.Started(1000, 11000, 0, true); c.Cancel();
        Check("cancelar limpa", c.HoldsUi(10), false);
        Check("cancelar limpa o destino", c.ShownTarget(10), -1L);
    }

    const long FILM = 5400000;
    static List<Tuple<int, Recovery>> Stall(StallWatchdog w, double from, double seconds, long t, PlayState state = PlayState.Buffering, bool paused = false)
    {
        var r = new List<Tuple<int, Recovery>>();
        for (var now = from; now < from + seconds; now += 0.4)
        {
            var a = w.Observe(now, t, FILM, state, true, paused);
            if (a.Act != Act.None) r.Add(Tuple.Create((int)(now - from), a));
        }
        return r;
    }
    static long Play(StallWatchdog w, double from, double seconds, long t)
    {
        for (var now = from; now < from + seconds; now += 0.4, t += 400) w.Observe(now, t, FILM, PlayState.Playing, true, false);
        return t;
    }
    static Recovery One(long t, long len, PlayState s) => new StallWatchdog().Observe(1, t, len, s, true, false);

    static void Cortes()
    {
        var w = new StallWatchdog(); var t = Play(w, 0, 10, 100000); var r = Stall(w, 10, 40, t);
        Check("escada: 3 degraus", r.Count, 3);
        if (r.Count == 3)
        {
            Check("degrau 1 = retomar", r[0].Item2.Act, Act.Resume);
            Check("degrau 2 = seek na mesma posição", r[1].Item2.Act == Act.Reseek && r[1].Item2.At == t, true);
            Check("degrau 3 = refazer na mesma posição", r[2].Item2.Act == Act.Rebuild && r[2].Item2.At == t, true);
            Check("degrau 1 aos ~6 s", r[0].Item1 >= 5 && r[0].Item1 <= 7, true);
            Check("degrau 2 aos ~12 s", r[1].Item1 >= 11 && r[1].Item1 <= 13, true);
            Check("degrau 3 aos ~20 s", r[2].Item1 >= 19 && r[2].Item1 <= 21, true);
        }
        w = new StallWatchdog(); Play(w, 0, 5, 50000);
        Check("pausado pelo utilizador: nada", Stall(w, 5, 600, 52000, PlayState.Paused, true).Count, 0);
        Check("estado pausado sem a flag: nada", Stall(w, 700, 300, 52000, PlayState.Paused).Count, 0);
        Check("depois de retomar: ainda nada aos 5 s", Stall(w, 1100, 5, 52000, PlayState.Playing).Count, 0);
        w = new StallWatchdog(); t = Play(w, 0, 20, 0);
        Check("buffering de 4 s: nada", Stall(w, 20, 4, t).Count, 0);
        t = Play(w, 24, 20, t);
        Check("a tocar: nada", Stall(w, 44, 5, t).Count, 0);
        Check("terminou no fim", One(FILM - 1000, FILM, PlayState.Ended).Act, Act.Finish);
        var a = One(1234000, FILM, PlayState.Ended);
        Check("«terminou» a meio = refazer na mesma posição", a.Act == Act.Rebuild && a.At == 1234000, true);
        Check("parou a meio = refazer", One(600000, FILM, PlayState.Stopped).Act, Act.Rebuild);
        Check("duração desconhecida e terminou = fim", One(50000, 0, PlayState.Ended).Act, Act.Finish);
        w = new StallWatchdog(); int rebuilt = 0; bool closed = false, gave = false;
        for (double now = 0; now < 60 && !gave; now += 0.5)
        {
            var x = w.Observe(now, 0, 0, PlayState.Ended, true, false).Act;
            if (x == Act.Finish) closed = true; else if (x == Act.Rebuild) rebuilt++; else if (x == Act.GiveUp) gave = true;
        }
        Check("fonte morta ao abrir: nunca fim", closed, false);
        Check("fonte morta ao abrir: refaz e depois desiste", rebuilt > 0 && gave, true);
        w = new StallWatchdog(); Play(w, 0, 3, FILM - 6000);
        r = Stall(w, 3, 12, FILM - 3000, PlayState.Playing);
        Check("parado mesmo no fim = fim", r.Count > 0 && r[0].Item2.Act == Act.Finish, true);
        w = new StallWatchdog(); var n = 0; gave = false;
        for (double now = 0; now < 300; now += 0.4)
        {
            var x = w.Observe(now, 700000, FILM, PlayState.Error, true, false).Act;
            if (x == Act.Rebuild) n++; else if (x == Act.GiveUp) gave = true;
        }
        Check("erro contínuo: no máximo 6 refazeres", n, 6);
        Check("erro contínuo: acaba por desistir", gave, true);
        Check("depois de desistir: silêncio", w.Observe(400, 700000, FILM, PlayState.Error, true, false).Act, Act.None);
        w = new StallWatchdog(); w.Observe(0, 1000, FILM, PlayState.Error, true, false);
        Check("1 refazer contado", w.Rebuilds, 1);
        Play(w, 5, 50, 2000);
        Check("50 s a tocar: tentativas a zero", w.Rebuilds, 0);
        w = new StallWatchdog(); Stall(w, 0, 5, 10000); w.Observe(5.2, 900000, FILM, PlayState.Buffering, true, false);
        Check("seek recomeça a contagem", Stall(w, 5.6, 5, 900000).Count, 0);
        w = new StallWatchdog(); t = Play(w, 0, 5, 0);
        Check("depois de 1 h de sono: nada de imediato", w.Observe(3600, t, FILM, PlayState.Playing, true, false).Act, Act.None);
        Check("não começou: nada", new StallWatchdog().Observe(100, 0, 0, PlayState.Opening, false, false).Act, Act.None);
    }

    static void Retoma()
    {
        var r = new ResumeGuard(); r.Begin(600000, 0);
        Check("retoma ativa retém o progresso", r.Active, true);
        Check("não seekable: espera", r.Observe(0.4, 1000, false), ResumeGuard.Kind.None);
        Check("1.º seek", r.Observe(0.8, 1000, true), ResumeGuard.Kind.Seek);
        Check("seek perdido: espera o intervalo", r.Observe(1.6, 3000, true), ResumeGuard.Kind.None);
        Check("2.º seek", r.Observe(3.4, 5000, true), ResumeGuard.Kind.Seek);
        Check("chegou ao ponto", r.Observe(4.0, 601000, true), ResumeGuard.Kind.Landed);
        Check("retoma terminada", r.Active, false);
        Check("depois não manda nada", r.Observe(9, 700000, true), ResumeGuard.Kind.None);
        r = new ResumeGuard(); r.Begin(600000, 0); var seeks = 0; var gave = false;
        for (double now = 0; now < 60 && !gave; now += 0.4) { var s = r.Observe(now, 2000, true); if (s == ResumeGuard.Kind.Seek) seeks++; gave = s == ResumeGuard.Kind.GaveUp; }
        Check("no máximo 4 tentativas", seeks, 4);
        Check("e desiste", gave && !r.Active, true);
        r = new ResumeGuard(); r.Begin(600000, 0); r.Cancel();
        Check("mexer no tempo cancela", r.Observe(1, 5000, true), ResumeGuard.Kind.None);
        Check("cancelada não retém", r.Active, false);
        r = new ResumeGuard(); r.Begin(600000, 0);
        Check("dentro de 20 s conta", r.Observe(1, 585000, true), ResumeGuard.Kind.Landed);
        r = new ResumeGuard(); r.Begin(600000, 0); var o = ResumeGuard.Kind.None;
        for (double now = 0; now < 30 && o == ResumeGuard.Kind.None; now += 0.4) o = r.Observe(now, 0, false);
        Check("nunca seekable: desiste aos 25 s", o, ResumeGuard.Kind.GaveUp);
        Check("o ponto guardado continua a valer", r.Failed && r.Target == 600000, true);
        r.Cancel();
        Check("até a pessoa mexer no tempo", r.Failed, false);
    }

    static IEnumerable<IDictionary<string, object>> Vids(params string[] ids) => ids.Select(id => { var p = id.Split(':'); return (IDictionary<string, object>)new Dictionary<string, object> { { "id", id }, { "season", int.Parse(p[1]) }, { "episode", int.Parse(p[2]) } }; }).ToList();
    static Src S(string addon, string name, string title, string url) => new Src { Addon = addon, Name = name, Title = title, Url = url, Filename = title.Split('\n')[0], Size = EpisodeFlow.SizeFromText(title) };

    static void Episodios()
    {
        const long MIN = 60000;
        var v = Vids("tt1:1:2", "tt1:1:1", "tt1:2:1", "tt1:1:3", "tt1:0:1");
        Check("E1 -> E2", EpisodeFlow.NextEpisodeId(v, "tt1:1:1", "2026-11-29"), "tt1:1:2");
        Check("E3 -> T2E1", EpisodeFlow.NextEpisodeId(v, "tt1:1:3", "2026-11-29"), "tt1:2:1");
        Check("último não tem seguinte", EpisodeFlow.NextEpisodeId(v, "tt1:2:1", "2026-11-29"), null);
        var fut = Vids("tt1:1:1", "tt1:1:2").ToList(); fut[1]["released"] = "2026-12-25T00:00:00.000Z";
        Check("ainda não estreou", EpisodeFlow.NextEpisodeId(fut, "tt1:1:1", "2026-11-29"), null);
        Check("id desconhecido", EpisodeFlow.NextEpisodeId(v, "tt9:9:9", null), null);
        Check("parse", EpisodeFlow.ParseEpisodeId("kitsu:1376:1:2").Series, "kitsu:1376");
        var len = 45 * MIN;
        var c1 = EpisodeFlow.CreditsStart(len, new[] { "Intro", "Episode", "Credits", "Preview" }, new[] { 0L, 90000, 43 * MIN, 44 * MIN + 30000 }, 0);
        Check("créditos: capítulo", c1.Ms, 43 * MIN); Check("créditos: como", c1.How, "capítulo");
        Check("«Créditos finais»", EpisodeFlow.CreditsStart(len, new[] { "Início", "Créditos finais" }, new[] { 0L, 42 * MIN }, 0).Ms, 42 * MIN);
        Check("Outro cedo demais", EpisodeFlow.CreditsStart(len, new[] { "Outro" }, new[] { 2 * MIN }, 0).How, "fim");
        Check("Endgame/Friends não são créditos", EpisodeFlow.CreditsStart(len, new[] { "Endgame", "Friends" }, new[] { 30 * MIN, 40 * MIN }, 0).How, "fim");
        Func<string, long> fimDaFala = s => EpisodeFlow.SpeechEnd(Legenda.Parse("1\n00:41:58,000 --> 00:42:00,000\nAté amanhã.\n\n2\n00:46:10,000 --> 00:46:14,000\n" + s + "\n\n"));
        foreach (var s in new[] { "Legendas: equipa X", "Tradução e sincronia: Fulano", "Synced and corrected by someone", "www.exemplo.com", "♪ ♪" }) Check("não é fala: " + s, fimDaFala(s), 42 * MIN);
        Check("é fala", fimDaFala("A tradução está errada."), 46 * MIN + 14000);
        Check("as outras legendas corrigem", EpisodeFlow.AgreedEnd(46 * MIN, new[] { 42 * MIN, 42 * MIN + 2000, 46 * MIN }), 42 * MIN + 2000);
        Check("uma sozinha não chega", EpisodeFlow.AgreedEnd(46 * MIN, new[] { 42 * MIN }), 46 * MIN);
        var c2 = EpisodeFlow.CreditsStart(len, null, null, 42 * MIN);
        Check("créditos: legenda", c2.How, "legenda"); Check("créditos: legenda ms", c2.Ms, 42 * MIN + 4000);
        Check("cauda curta usa o fim", EpisodeFlow.CreditsStart(len, null, null, 44 * MIN + 30000).How, "fim");
        Check("cauda enorme não é de confiança", EpisodeFlow.CreditsStart(len, null, null, 30 * MIN).How, "fim");
        Check("24 min", EpisodeFlow.CreditsStart(24 * MIN, null, null, 0).Ms, 24 * MIN - 30000);
        Check("60 min", EpisodeFlow.CreditsStart(60 * MIN, null, null, 0).Ms, 60 * MIN - 72000);
        Check("3 h", EpisodeFlow.CreditsStart(180 * MIN, null, null, 0).Ms, 180 * MIN - 90000);
        var g = new Gate(); var cr = 43 * MIN;
        Check("antes dos créditos", g.Step(10 * MIN, len, cr, false, true), Gate.Change.None);
        Check("pausado: não aparece", g.Step(cr + 1000, len, cr, true, true), Gate.Change.None);
        Check("aparece", g.Step(cr + 2000, len, cr, false, true), Gate.Change.Show);
        Check("já à vista", g.Step(cr + 5000, len, cr, false, true), Gate.Change.None);
        Check("recuou: esconde", g.Step(30 * MIN, len, cr, false, true), Gate.Change.Hide);
        Check("volta", g.Step(cr + 500, len, cr, false, true), Gate.Change.Show);
        Check("cancelar", g.Cancel(), true);
        Check("depois de cancelar nunca volta", g.Step(cr + 9000, len, cr, false, true), Gate.Change.None);
        var f = new Gate();
        Check("filme (desligado)", f.Step(119 * MIN, 120 * MIN, 118 * MIN, false, false), Gate.Change.None);
        Check("vídeo curto", f.Step(2 * MIN + 40000, 3 * MIN, 2 * MIN + 30000, false, true), Gate.Change.None);

        var cur = S("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n👤 12 💾 1.4 GB", "http://rd/e3");
        Check("grupo", EpisodeFlow.Group(cur), "ntb");
        Check("grupo [SubsPlease]", EpisodeFlow.Group(S("A", "n", "[SubsPlease] Anime - 04 (1080p) [ABC123].mkv", "http://a")), "subsplease");
        Check("altura", EpisodeFlow.Height(cur), 1080);
        Check("classe de tamanho", EpisodeFlow.SizeClass(cur.Size), 1);
        Check("tamanho com vírgula", EpisodeFlow.SizeFromText("💾 1,5 GB"), (long)(1.5 * 1024 * 1024 * 1024));
        var cands = new[] {
            S("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-OTHER.mkv\n💾 1.2 GB", "http://rd/o"),
            S("Torrentio", "[RD+] Torrentio 720p", "Show.S01E04.720p.WEB-DL.x265-NTb.mkv\n💾 500 MB", "http://rd/720"),
            S("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "http://rd/ntb"),
            S("Outro", "[RD+] Outro 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "http://o/ntb") };
        Check("próximo: mesmo grupo/qualidade/addon", EpisodeFlow.MatchNext(cur, cands)?.Url, "http://rd/ntb");
        Check("próximo: nenhuma serve", EpisodeFlow.MatchNext(cur, new[] { cands[1], cands[3], S("Torrentio", "[RD+] Torrentio 1080p", "Show 4 1080p BluRay\n💾 9 GB", "http://rd/big") })?.Url, null);
        Check("torrent sem link nunca serve", EpisodeFlow.MatchNext(cur, new[] { S("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "") })?.Url, null);
        var same2 = S("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-GRP2.mkv\n💾 1.4 GB", "http://rd/e3-again");
        var other = S("Outro", "[RD+] Outro 1080p", "Show.S01E03.1080p.WEB.x264-FLUX.mkv\n💾 1.6 GB", "http://o/flux");
        var lower = S("Outro", "[RD+] Outro 720p", "Show.S01E03.720p.mkv\n💾 500 MB", "http://o/720");
        var all = new[] { cur, lower, same2, other };
        var ids = new HashSet<string> { EpisodeFlow.Identity(cur) }; var urls = new HashSet<string> { cur.Url };
        var p1 = EpisodeFlow.Fallback(cur, all, ids, urls);
        Check("reserva 1", p1?.Url, "http://rd/e3-again");
        ids.Add(EpisodeFlow.Identity(p1)); urls.Add(p1.Url);
        var p2 = EpisodeFlow.Fallback(cur, all, ids, urls);
        Check("reserva 2", p2?.Url, "http://o/flux");
        ids.Add(EpisodeFlow.Identity(p2)); urls.Add(p2.Url);
        Check("reservas esgotadas", EpisodeFlow.Fallback(cur, all, ids, urls)?.Url, null);
        var fresh = S("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n👤 12 💾 1.4 GB", "http://rd/e3?token=NEW");
        Check("link renovado", EpisodeFlow.Refresh(cur, new[] { other, fresh })?.Url, "http://rd/e3?token=NEW");
        Check("sem o mesmo arquivo", EpisodeFlow.Refresh(cur, new[] { other })?.Url, null);
        var names = new[] { "Track 1 - [English]", "Track 2 - [Japanese]", "Track 3 - [Portuguese]" };
        Check("áudio: mesmo nome", EpisodeFlow.PickAudioByPreference("Track 2 - [Japanese]", names), 1);
        Check("áudio: mesmo idioma", EpisodeFlow.PickAudioByPreference("Japanese - AAC 2.0", names), 1);
        Check("áudio: sigla", EpisodeFlow.PickAudioByPreference("por", names), 2);
        Check("áudio: nenhum", EpisodeFlow.PickAudioByPreference("Track 9 - [Klingon]", names), null);
        foreach (var s in new[] { 403, 404, 503 }) Check("sonda: " + s, DeadLink.Classify(s, DeadLink.NetError.Other), "HTTP " + s);
        Check("sonda: 429 não é morto", DeadLink.Classify(429, DeadLink.NetError.Other), null);
        Check("sonda: 206 vivo", DeadLink.Classify(206, DeadLink.NetError.Other), null);
        Check("sonda: recusada", DeadLink.Classify(null, DeadLink.NetError.Refused), "ligação recusada");
        Check("sonda: DNS", DeadLink.Classify(null, DeadLink.NetError.Dns), "nome não existe");
        Check("sonda: tempo esgotado", DeadLink.Classify(null, DeadLink.NetError.Timeout), null);
        Check("sonda: outro erro", DeadLink.Classify(null, DeadLink.NetError.Other), null);
    }

    static void Faixas_()
    {
        var jaEn = new[] { "Track 1 - [Japanese]", "Track 2 - [English]" };
        Check("chave: língua", TrackMemory.AudioKey("Track 2 - [Japanese]"), "l:ja");
        Check("chave: outro formato", TrackMemory.AudioKey("Japanese - AC3 5.1"), "l:ja");
        Check("chave: português", TrackMemory.AudioKey("Português (Brasil)"), "l:pt");
        Check("chave: nome", TrackMemory.AudioKey("Track 3 - [Comentário do diretor]"), "n:comentário do diretor");
        Check("chave: nil", TrackMemory.AudioKey(null), null);
        Check("chave: vazio", TrackMemory.AudioKey("   "), null);
        Check("episódio novo, outra ordem", TrackMemory.DecideAudio("l:ja", null, null, new[] { "Track 1 - [English]", "Track 2 - [Japanese]" }, 0), 1);
        Check("já está na faixa certa", TrackMemory.DecideAudio("l:en", null, null, new[] { "English commentary", "English" }, 1), 1);
        Check("língua inexistente fica automático", TrackMemory.DecideAudio("l:ja", null, "l:en", new[] { "Track 1 - [English]", "Track 2 - [Portuguese]" }, 0), null);
        Check("global sem memória da série", TrackMemory.DecideAudio(null, null, "l:en", jaEn, 0), 1);
        Check("série manda sobre a global", TrackMemory.DecideAudio("l:ja", null, "l:en", jaEn, 1), 0);
        Check("global inexistente", TrackMemory.DecideAudio(null, null, "l:fr", jaEn, 0), null);
        Check("nada lembrado", TrackMemory.DecideAudio(null, null, null, jaEn, 0), null);
        Check("tipo: desativado", TrackMemory.SubKind("Desativado"), "off");
        Check("tipo: inglês do vídeo", TrackMemory.SubKind("Inglês (do vídeo) (SDH)"), "en");
        Check("tipo: inglês", TrackMemory.SubKind("Inglês"), "en");
        Check("tipo: traduzida", TrackMemory.SubKind("Legenda traduzida"), "tr");
        Check("tipo: PT tradução", TrackMemory.SubKind("PT (tradução no aparelho)"), "tr");
        Check("tipo: PT-BR tradução", TrackMemory.SubKind("Português do Brasil (tradução no aparelho)"), "tr");
        Check("tipo: português", TrackMemory.SubKind("Português 2"), "pt");
        Check("tipo: português do vídeo", TrackMemory.SubKind("Português (do vídeo) 1 (PT-BR)"), "pt");
        Check("tipo: outra língua", TrackMemory.SubKind("Japanese"), null);
        var menu = new[] { "Desativado", "Português 1", "Português (do vídeo)", "Inglês", "Legenda traduzida" };
        Check("repor: off", TrackMemory.PickSub("off", menu), 0);
        Check("repor: en", TrackMemory.PickSub("en", menu), 3);
        Check("repor: tr", TrackMemory.PickSub("tr", menu), 4);
        Check("repor: pt é automático", TrackMemory.PickSub("pt", menu), null);
        Check("repor: en inexistente", TrackMemory.PickSub("en", new[] { "Desativado", "Português 1" }), null);
        Check("repor: nil", TrackMemory.PickSub(null, menu), null);

        var mem = new Dictionary<string, string>();
        Action<string, string> keep = (id, l) => mem[TrackMemory.SubLangKey(EpisodeFlow.SeriesId(id))] = l;
        Func<string, string> kept = id => mem.TryGetValue(TrackMemory.SubLangKey(EpisodeFlow.SeriesId(id)), out var x) ? x : null;
        Func<string, string, string> decide = (rem, key) => TrackMemory.DecideSubLang(rem, null, key);
        keep("tt0944947:1:1", "de");
        Check("o episódio seguinte herda", decide(kept("tt0944947:1:2"), null), "de");
        Check("outra temporada", decide(kept("tt0944947:2:7"), "l:pt"), "de");
        Check("outra série sem memória", decide(kept("tt9999999:1:1"), null), "pt");
        Check("filme novo sem memória", decide(kept("tt1375666"), null), "pt");
        Check("filme novo, áudio inglês", decide(kept("tt1375666"), "l:en"), "pt");
        keep("tt1375666", "de");
        Check("filme com memória", decide(kept("tt1375666"), null), "de");
        Check("áudio Deutsch", decide(null, TrackMemory.AudioKey("Track 2 - [Deutsch]")), "de");
        Check("áudio German", decide(null, TrackMemory.AudioKey("German - AC3 5.1")), "de");
        Check("áudio inglês", decide(null, TrackMemory.AudioKey("English")), "pt");
        Check("a memória ganha ao áudio", decide("pt", "l:de"), "pt");
        Check("lixo guardado", decide("xx", null), "pt");
        Check("rótulo alemão não vira tipo", TrackMemory.SubKind("Deutsch 1"), null);
        Check("perfil: escolha do título ganha", TrackMemory.DecideSubLang("pt", "de", "l:de"), "pt");
        Check("perfil: sem escolha vale o perfil", TrackMemory.DecideSubLang(null, "de", null), "de");
        Check("perfil: ganha ao áudio alemão", TrackMemory.DecideSubLang(null, "pt", "l:de"), "pt");
        Check("perfil vazio: áudio alemão", TrackMemory.DecideSubLang(null, "", "l:de"), "de");
        Check("perfil vazio: pt", TrackMemory.DecideSubLang(null, "", "l:en"), "pt");
        foreach (var l in new[] { "en", "es", "fr", "it" }) Check("perfil: " + l, TrackMemory.DecideSubLang(null, l, null), l);
        Check("chave sem perfil", TrackMemory.Scoped("", TrackMemory.SubLangKey("tt1")), "slang:tt1");
        Check("chave por perfil", TrackMemory.Scoped("a1", TrackMemory.SubLangKey("tt1")), "p:a1|slang:tt1");
        Check("id curto", TrackMemory.ShortProfile("abcdef012345"), "abcdef");
        Check("sem perfil", TrackMemory.ShortProfile(""), "-");
        var tres = new[] { "Track 1 - [Japanese]", "Track 2 - [English]", "Track 3 - [German]" };
        Check("áudio: perfil antes da global", TrackMemory.DecideAudio(null, "en", "l:de", tres, 0), 1);
        Check("áudio: série antes do perfil", TrackMemory.DecideAudio("l:de", "en", null, tres, 0), 2);
        Check("áudio: série inexistente cai no perfil", TrackMemory.DecideAudio("l:fr", "en", null, tres, 0), 1);
        Check("áudio: perfil inexistente cai na global", TrackMemory.DecideAudio(null, "fr", "l:de", tres, 0), 2);
        Check("áudio: sem perfil como antes", TrackMemory.DecideAudio("l:fr", "", "l:de", tres, 0), null);
        Check("menu: perfil pt", string.Join(",", TrackMemory.LangChoices("pt", "pt")), "pt,de");
        Check("menu: perfil en", string.Join(",", TrackMemory.LangChoices("en", "en")), "pt,en");
        Check("menu: en com de", string.Join(",", TrackMemory.LangChoices("en", "de")), "pt,en,de");
        // nomes dos menus (só do Windows)
        Check("menu áudio: sem língua", Faixas.Audio("Track 1", null, "a52 ", 6, 1), "Áudio 1 · AC3 5.1");
        Check("menu áudio: com língua", Faixas.Audio("Track 2 - [Japanese]", "jpn", "eac3", 6, 2), "Japonês · E-AC3 5.1");
        Check("menu áudio: título próprio", Faixas.Audio("Comentário - [English]", "eng", "mp4a", 2, 3), "Inglês · Comentário · AAC 2.0");
        Check("menu legenda: sem língua", Faixas.Sub("Track 1", null, 1), "Legenda 1 (do vídeo)");
        Check("menu legenda: com língua", Faixas.Sub("Track 3 - [Portuguese]", "por", 3), "Português (do vídeo)");
    }

    static void Saltar()
    {
        Action<string, string[], long[], string, Trecho?> run = (name, n, st, want, audio) =>
        {
            var m = SkipMarks.Of(n, st, 45 * 60000, audio);
            Func<Trecho?, string> s = r => r == null ? "-" : r.Value.From + "-" + r.Value.To;
            Check(name, s(m.Recap) + " " + s(m.Intro), want);
        };
        run("resumo e abertura", new[] { "Recap", "Intro", "Part 1" }, new[] { 0L, 60000, 130000 }, "0-60000 60000-130000", null);
        run("a cena do meio não se salta", new[] { "Previously on Lost", "Prologue", "Opening Credits", "A" }, new[] { 0L, 60000, 200000, 260000 }, "0-60000 200000-260000", null);
        run("o capítulo manda no som", new[] { "A", "OP", "B" }, new[] { 0L, 30000, 90000 }, "- 30000-90000", new Trecho { From = 31000, To = 88000 });
        run("sem capítulo vale o som", new[] { "Chapter 1", "Chapter 2" }, new[] { 0L, 300000 }, "- 31000-88000", new Trecho { From = 31000, To = 88000 });
        run("prólogo longo", new[] { "Intro", "B" }, new[] { 0L, 400000 }, "- -", null);
        run("nomes parecidos", new[] { "Introducing Joe", "Operation", "The Recapture", "Z" }, new[] { 0L, 60000, 120000, 180000 }, "- -", null);
        run("sem fim conhecido", new[] { "Intro" }, new[] { 0L }, "- -", null);
        run("sem capítulos", null, null, "- -", null);
    }
}
