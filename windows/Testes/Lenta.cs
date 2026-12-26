using System.Collections.Generic;
using System.Linq;
using FramePlay.Regras;

static partial class Testes
{
    /// (desde, até, parado, ignorar); devolve o segundo em que avisou (-1 = nunca)
    static double Run(double total, params double[][] segs)
    {
        var d = new SlowDetector();
        for (var t = 1.0; t <= total; t += 0.4)
        {
            bool st = false, ig = false;
            foreach (var s in segs) if (t >= s[0] && t < s[1]) { st = s[2] == 1; ig = s[3] == 1; }
            if (d.Tick(t, st, ig)) return t;
        }
        return -1;
    }
    static double[] P(double a, double b, int stalled = 1, int ignore = 0) => new[] { a, b, stalled, (double)ignore };
    static Src F(string addon, string file, double gb, string name = "") => new Src { Addon = addon, Filename = file, Name = name, Size = (long)(gb * 1073741824.0), Url = "https://x.invalid/" + addon + "/" + file };
    static string[] No = new string[0];

    static void Lenta()
    {
        Check("sem paragens", Run(600), -1.0);
        Check("2 paragens curtas", Run(300, P(10, 12), P(60, 62)), -1.0);
        Check("3 paragens em 3 min", Run(300, P(10, 12), P(60, 62), P(120, 122)) > 0, true);
        Check("3 paragens espalhadas", Run(400, P(10, 12), P(100, 102), P(250, 252)), -1.0);
        var longo = Run(100, P(20, 31));
        Check("11 s seguidos", longo > 29 && longo < 32, true);
        Check("8 s parado", Run(100, P(20, 28)), -1.0);
        Check("arranque não conta", Run(100, P(1, 40, 1, 1)), -1.0);
        Check("após um salto não conta", Run(100, P(30, 45, 1, 1)), -1.0);
        Check("ignorar fecha a paragem", Run(100, P(10, 14), P(14, 100, 1, 1)), -1.0);
        var d = new SlowDetector(); var n = 0;
        for (var t = 1.0; t < 200; t += 0.4) if (d.Tick(t, t > 20 && t < 60, false)) n++;
        Check("só avisa uma vez", n, 1);
        Check("conta as paragens", d.StopsTotal, 1);

        var cur = F("torbox", "Hulk.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv", 58.3);
        var pool = new[] { cur, F("torbox", "Hulk.2008.1080p.BluRay.x264-GRP.mkv", 12.0), F("torbox", "Hulk.2008.1080p.WEB-DL.x265.mkv", 3.5), F("rd", "Hulk.2008.1080p.BluRay.x265.mkv", 3.0),
            F("torbox", "Hulk.2008.720p.BluRay.x264.mkv", 1.4), F("torbox", "Hulk.2008.2160p.HEVC.WEB.mkv", 40.0), F("torbox", "Hulk.2008.1080p.CAM.mkv", 0.3) };
        Check("prefere 1080p do mesmo addon", SlowSource.Lighter(cur, pool, No, No)?.Filename, "Hulk.2008.1080p.BluRay.x264-GRP.mkv");
        Check("não repete a já tentada", SlowSource.Lighter(cur, pool, new[] { EpisodeFlow.Identity(pool[1]) }, new[] { pool[1].Url })?.Filename, "Hulk.2008.1080p.WEB-DL.x265.mkv");
        var no1080 = pool.Where(p => p.Filename.Contains("720p") || p.Filename.Contains("2160p")).ToList();
        Check("sem 1080p: 4K mais leve", SlowSource.Lighter(cur, no1080, No, No)?.Filename, "Hulk.2008.2160p.HEVC.WEB.mkv");
        Check("sem mais leves", SlowSource.Lighter(pool[4], new[] { pool[4], pool[0] }, No, No), null);
        Check("evita a mesma fonte", SlowSource.Lighter(cur, new[] { cur }, No, No), null);
        Src a = F("rd", "Filme.2160p.mkv", 0), b = F("rd", "Filme.1080p.mkv", 0), c = F("rd", "Filme.720p.mkv", 0);
        Check("sem tamanho: 1080p antes de 720p", SlowSource.Lighter(a, new[] { a, c, b }, No, No)?.Filename, "Filme.1080p.mkv");
        Check("sem tamanho e mesma resolução", SlowSource.Lighter(b, new[] { b, F("rd", "Outro.1080p.mkv", 0) }, No, No), null);
        var nolink = F("rd", "Filme.1080p.sem.link.mkv", 2); nolink.Url = "";
        Check("sem link direto", SlowSource.Lighter(cur, new[] { cur, nolink }, No, No), null);

        Src cur4 = F("torbox", "Hulk.2008.2160p.UHD.REMUX.mkv", 58.3, "[TB] 4K"), outra = F("rd", "Hulk.2008.2160p.WEB-DL.HEVC.mkv", 22.0, "[RD+] 4K"), leve = F("torbox", "Hulk.2008.1080p.BluRay.mkv", 8.0, "1080p");
        var c1 = SlowSource.Choose(cur4, new[] { cur4, leve, outra }, No, No);
        Check("4K em cache noutro serviço", c1.Src?.Filename, outra.Filename);
        Check("tipo: mesma resolução", c1.Kind, SlowSource.Kind.Same);
        Check("botão: outra 4K", SlowSource.ButtonText(c1, 2160), "Trocar para outra fonte 4K");
        Check("relatório: mesma resolução", SlowSource.ReportText(c1, 2160), "mesma resolucao 2160p");
        var semCache = F("rd", "Hulk.2008.2160p.HEVC.WEB.mkv", 30.0, "[RD] 4K");
        Check("em cache primeiro", SlowSource.Choose(cur4, new[] { cur4, semCache, outra }, No, No).Src?.Filename, outra.Filename);
        var c2 = SlowSource.Choose(cur4, new[] { cur4, leve }, No, No);
        Check("só 1080p: desce", c2.Src?.Filename, leve.Filename);
        Check("tipo: mais leve", c2.Kind, SlowSource.Kind.Lighter);
        Check("botão: mais leve", SlowSource.ButtonText(c2, 2160), "Trocar para uma mais leve");
        Check("relatório: mais leve", SlowSource.ReportText(c2, 2160), "mais leve");
        Check("nada", SlowSource.ButtonText(SlowSource.Choose(cur4, new[] { cur4 }, No, No), 2160), "Escolher outra fonte");
        Check("1080p com outra 1080p", SlowSource.ButtonText(new SlowSource.Choice { Src = leve, Kind = SlowSource.Kind.Same }, 1080), "Trocar para outra fonte 1080p");
        Src mesmo = F("rd", "Hulk.2008.2160p.UHD.REMUX.mkv", 58.0, "[RD] 4K"), outro = F("torbox", "Hulk.2008.2160p.HEVC.WEB.mkv", 30.0, "[TB] 4K");
        Check("ficheiro diferente primeiro", SlowSource.Choose(cur4, new[] { cur4, mesmo, outro }, No, No).Src?.Filename, outro.Filename);
        Check("o mesmo noutro serviço", SlowSource.Choose(cur4, new[] { cur4, mesmo }, No, No).Src?.Filename, mesmo.Filename);
        Src x = F("rd", "Hulk.2160p.A.mkv", 50.0, "[RD] 4K"), y = F("rd", "Hulk.2160p.B.mkv", 28.0, "[RD] 4K"), z = F("rd", "Hulk.2160p.D.mkv", 70.0, "[RD] 4K");
        Check("tamanho bom de 4K", SlowSource.Choose(cur4, new[] { cur4, z, x, y }, No, No).Src?.Filename, y.Filename);
        Check("qualquer menor", SlowSource.Choose(cur4, new[] { cur4, z, x }, No, No).Src?.Filename, x.Filename);
        Src b2 = F("rd", "Hulk.2160p.B.mkv", 28.0, "[RD+] 4K"), d2 = F("rd", "Hulk.2160p.D.mkv", 20.0, "[RD] 4K");
        var ids = new List<string> { EpisodeFlow.Identity(cur4), EpisodeFlow.Identity(b2) };
        var urls = new List<string> { cur4.Url, b2.Url };
        Check("não volta às tentadas", SlowSource.Choose(b2, new[] { cur4, b2, d2 }, ids, urls).Src?.Filename, d2.Filename);
        ids.Add(EpisodeFlow.Identity(d2)); urls.Add(d2.Url);
        Check("tudo tentado", SlowSource.Choose(d2, new[] { cur4, b2, d2 }, ids, urls).Kind, SlowSource.Kind.None);

        SlowSource.Choice igual = new SlowSource.Choice { Src = leve, Kind = SlowSource.Kind.Same }, desce = new SlowSource.Choice { Src = leve, Kind = SlowSource.Kind.Lighter };
        Check("arranque: 9,5 s espera", SlowSource.Start(9500, false, null, false), SlowSource.StartStep.Wait);
        Check("arranque: 10 s procura", SlowSource.Start(10000, false, null, false), SlowSource.StartStep.Search);
        Check("arranque: sem resposta espera", SlowSource.Start(30000, true, null, false), SlowSource.StartStep.Wait);
        Check("arranque: 15 s avisa", SlowSource.Start(15000, true, igual, false), SlowSource.StartStep.Show);
        Check("arranque: 25 s troca", SlowSource.Start(25000, true, igual, true), SlowSource.StartStep.Swap);
        Check("arranque: nunca desce sozinho", SlowSource.Start(60000, true, desce, true), SlowSource.StartStep.Wait);
        Check("arranque: sem outra só avisa", SlowSource.Start(25000, true, new SlowSource.Choice(), false), SlowSource.StartStep.Show);

        Check("GB", SlowSource.SizeText((long)(58.3 * 1073741824.0)), "58,3 GB");
        Check("MB", SlowSource.SizeText(700 * 1048576), "700 MB");
        Check("?", SlowSource.SizeText(0), "?");
        Check("débito ~76 Mbps", (int)System.Math.Round(SlowSource.VideoMbps((long)(58.3 * 1073741824.0), 2 * 3600 * 1000 - 600000)), 76);
        Check("linha: pesada", SlowSource.RedeLine((long)(58.3 * 1073741824.0), 6600000, 3840, 2160, 35, 10, 31),
            "rede: ficheiro=58,3 GB video=3840x2160 debito_video=76 Mbps download=35 Mbps paragens=10 parado_s=31 → a fonte é mais pesada do que a ligação");
        Check("linha: chega", SlowSource.RedeLine(3L * 1073741824, 6000000, 1920, 1080, 80, 0, 0).EndsWith("a ligação chega para o vídeo"), true);
        Check("linha: sem download", SlowSource.RedeLine(0, 0, 0, 0, 0, 2, 5), "rede: ficheiro=? video=0x0 debito_video=? download=? paragens=2 parado_s=5 → sem dados para comparar a ligação com o vídeo");
    }
}
