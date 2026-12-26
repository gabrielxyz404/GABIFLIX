using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using FramePlay.Regras;
using LibVLCSharp.Shared;

namespace FramePlay
{
    /// A ligação do leitor ao motor de legendas: o motor procura, escolhe e acerta (as regras são as do Android); aqui só se mostra o que ele manda e se lhe diz o que o leitor faz.
    sealed partial class PlayerForm
    {
        MotorLegendas motor;
        List<long> fins = new List<long>();   // onde acaba a conversa em cada legenda do motor
        int doMotor;               // quantas das «external» são do motor (os índices são os mesmos)
        bool motorRespondeu, escolheuLegenda;
        long motorEstadoEm;
        Trecho? aberturaPeloSom;
        int traduzir;              // 0 = não dá, 1 = há uma inglesa para traduzir, 2 = a traduzir
        string traduzirEm;         // a legenda ligada quando a pessoa pediu a tradução

        /// a segunda instância do libVLC, só para ouvir: sem vídeo, legendas nem interface
        static LibVLC SoParaOuvir() { IniciarVlc(); return new LibVLC("--no-video", "--no-spu", "--no-osd", "--no-sub-autodetect-file", "--no-snapshot-preview", "--avcodec-hw=none"); }

        async Task AbrirMotor()
        {
            motor = play.Motor != null && play.Motor.Vivo ? play.Motor : MotorLegendas.Abrir(SoParaOuvir);
            play.Motor = null;
            if (motor == null) { await SemMotor(); return; }
            motor.Mensagem = o => { try { if (!finished) BeginInvoke(new Action(() => DoMotor(o))); } catch (InvalidOperationException) { } };   // a janela já fechou
            motor.Enviar(new
            {
                c = "abrir", url = cur.Url, tipo = VideoType, id = play.Id, lingua = TrackMemory.DecideSubLang(Remembered(Key("slang")), play.SubLang, null),
                subs = play.Subs.Select(u => u.AbsoluteUri).ToArray(), subBases = Json.Text(play.SubBases.Select(b => new { n = b.Key, b = b.Value }).ToArray()),
                traduzir = play.Translate, limite = Rede.ComLimite()
            });
            // o processo morreu ou ficou calado: as legendas não podem depender dele (hash 25 s + procura + descarga)
            for (var i = 0; i < 140 && !motorRespondeu; i++) { await Task.Delay(500); if (finished) return; if (!motor.Vivo) break; }
            if (motorRespondeu) return;
            Data.Log("motor: sem resposta, legendas pelo caminho simples");
            motor.Dispose(); motor = null;
            await SemMotor();
        }

        /// sem o motor (não instalado, ou caiu): as dos addons tal como vêm
        Task SemMotor()
        {
            foreach (var u in play.Subs) external.Add(new KeyValuePair<string, string>("Legenda " + (external.Count + 1), u.AbsoluteUri));
            return FetchSubs();
        }

        void DoMotor(Dictionary<string, object> o)
        {
            if (finished || motor == null) return;
            var i = (int)o.Num("i");
            switch (o.Str("m"))
            {
                case "legendas":
                    motorRespondeu = true;
                    var l = o.List("lista").OfType<Dictionary<string, object>>().Select(x => new KeyValuePair<string, string>(x.Str("nome"), x.Str("ficheiro"))).ToList();
                    external.InsertRange(0, l);
                    fins = o.List("lista").OfType<Dictionary<string, object>>().Select(x => x.Num("fim")).ToList();
                    if (cueIndex >= 0) cueIndex += l.Count;
                    doMotor = l.Count;
                    subsFetched = true;
                    // chegaram depois da escolha automática: escolhe outra vez, se ninguém escolheu entretanto
                    if (!escolheuLegenda && CurrentSub() == "s:-1") tracksApplied = false;
                    Data.Log("leitor: legendas do motor: " + l.Count);
                    break;
                case "traduzir": traduzir = (int)o.Num("n"); break;
                case "juntar": Juntar(o.Str("nome"), o.Str("ficheiro"), o.TryGetValue("pedida", out var ped) && Equals(ped, true)); break;
                case "traduzida": { var _ = GuardarNaConta(o.Str("ficheiro"), o.Str("lingua"), o.Str("id")); } break;
                case "atraso": PorAtraso(o.Num("ms")); break;
                case "usar": if (i < doMotor) Pick("x:" + i, false); break;
                case "texto": if (cueIndex == i) { var _ = LoadSub(i); } break;
                case "acertadas": Notice("Legendas acertadas ✓", 2500); break;
                case "outro": { var _ = OutroVideo(); } break;
                case "certa": VideoCerto(o.Str("url")); break;
                case "aviso": Notice(o.Str("t"), 2500); break;
                case "estado": Post(new { type = "motor", t = Textos.T(o.Str("t")), tom = o.Num("tom") }); break;
                case "botao":
                    Post(new { type = "motor", t = Textos.T(o.Str("t")), tom = o.Num("tom"), fim = true });
                    Notice(o.Str("t"), 5000);
                    Data.Log("sincronizar pela fala: " + o.Str("t"));
                    break;
                case "abertura": aberturaPeloSom = new Trecho { From = o.Num("de"), To = o.Num("ate") }; marksAt = 0; Data.Log("abertura achada pelo som"); break;
            }
        }

        /// a tradução completa fica guardada na conta FramePlay, para a TV (que não traduz) a ter; a chave da sessão nunca vai para os registos
        async Task GuardarNaConta(string ficheiro, string lingua, string id)
        {
            var api = Args.Get("--test-conta") ?? (Args.Has("--test-data") ? null : "https://frameplay-contas.frameplay-casa.workers.dev/api/");
            if (api == null || play.Id.Length == 0 || !System.Text.RegularExpressions.Regex.IsMatch(play.Conta, "^[0-9a-f]{64}$")) return;
            var ok = false;
            try
            {
                var body = Json.Text(new { authKey = play.Conta, title = play.Id, lang = lingua, file = id, srt = File.ReadAllText(ficheiro) });
                using (var h = new HttpClientHandler { AllowAutoRedirect = false })
                using (var http = new HttpClient(h) { Timeout = TimeSpan.FromSeconds(20) })
                {
                    var r = await http.PostAsync(api + "subtitlePut", new StringContent(body, System.Text.Encoding.UTF8, "application/json"));
                    ok = r.IsSuccessStatusCode && Json.Obj(await r.Content.ReadAsStringAsync())?.ContainsKey("result") == true;
                }
            }
            catch (Exception e) when (e is HttpRequestException || e is TaskCanceledException || e is IOException) { }
            Data.Log("tradução na conta: " + (ok ? "guardada" : "não guardada"));
        }

        /// a legenda traduzida neste PC: mais uma no menu; liga-se se ninguém escolheu outra
        void Juntar(string nome, string ficheiro, bool pedida)
        {
            var i = doMotor++;
            external.Insert(i, new KeyValuePair<string, string>(nome, ficheiro));
            if (cueIndex >= i) cueIndex++;
            if (pedida ? CurrentSub() == traduzirEm : !escolheuLegenda && Remembered(Key("sub")) != TrackMemory.SubOff) { Pick("x:" + i, pedida); Notice("Legenda em " + NomeDaLingua(SubLanguage).ToLowerInvariant() + " (tradução no aparelho) pronta", 4000); }
            else Notice("Legenda traduzida no aparelho disponível no menu de legendas", 4000);
        }

        static string NomeDaLingua(string l) => l == "en" ? "Inglês" : l == "de" ? "Alemão" : l == "es" ? "Espanhol" : l == "fr" ? "Francês" : l == "it" ? "Italiano" : "Português";

        void Traduzir()
        {
            if (motor == null || traduzir != 1) return;
            traduzirEm = CurrentSub();
            motor.Enviar(new { c = "traduzir" });
            Notice("A traduzir do inglês. O filme pode continuar", 4000);
        }

        bool Embutida(string lingua) => SubChoices().Any(x => x.Key.StartsWith("s:") && x.Value.StartsWith(lingua) && x.Value.IndexOf("forç", StringComparison.OrdinalIgnoreCase) < 0 && x.Value.IndexOf("forced", StringComparison.OrdinalIgnoreCase) < 0);

        void Sincronizar()
        {
            if (motor == null || !motor.Vivo) { Notice("Neste PC só há o ajuste à mão", 3000); return; }
            motor.Enviar(new { c = "sincronizar" });
        }

        /// a legenda em uso mudou: o motor responde com o atraso guardado dela
        void DizerLegenda()
        {
            if (motor == null) return;
            var i = cueIndex >= 0 && cueIndex < doMotor ? cueIndex : -1;
            if (i < 0) PorAtraso(0);
            motor.Enviar(new { c = "usar", i });
        }

        void PorAtraso(long ms) { delayMs = Math.Max(-MaxDelayMs, Math.Min(MaxDelayMs, ms)); mp.SetSpuDelay(delayMs * 1000); }

        /// de meio em meio segundo, o que o motor precisa de saber do filme
        void DizerEstado(long t, bool carregar)
        {
            if (motor == null || Now - motorEstadoEm < 500) return;
            motorEstadoEm = Now;
            motor.Enviar(new { c = "estado", tocar = mp.IsPlaying, carregar, pausa = userPaused, t, dur = length, audio = mp.AudioTrack, perdidos = media.Statistics.LostPictures,
                faixas = tracksApplied, ptVideo = Embutida(NomeDaLingua(SubLanguage)), enVideo = Embutida("Inglês"), livre = Rede.MemoriaLivre() });
        }

        /// o episódio seguinte (ou outra fonte) herda o processo, com o que já preparou; senão acaba aqui
        void LargarMotor()
        {
            if (motor == null) return;
            motor.Mensagem = null;
            if (NextPlay != null) NextPlay.Motor = motor; else motor.Dispose();
            motor = null;
        }
    }

    /// o que o tradutor pergunta ao Windows antes de gastar rede ou memória
    static class Rede
    {
        [ComImport, Guid("DCB00008-570F-4A9B-8D69-199FDBA5723B"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface INetworkCostManager { void GetCost(out uint custo, IntPtr destino); }

        /// a ligação está marcada no Windows como tendo limite de dados (fixo ou pago ao consumo)
        public static bool ComLimite()
        {
            try
            {
                var m = (INetworkCostManager)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("DCB00C01-570F-4A9B-8D69-199FDBA5723B")));
                m.GetCost(out var c, IntPtr.Zero);
                return (c & 6) != 0;
            }
            catch (Exception e) when (e is COMException || e is InvalidCastException) { return false; }
        }

        [StructLayout(LayoutKind.Sequential)] struct Memoria { public uint Tamanho, Uso; public ulong Total, Livre, A, B, C, D, E; }
        [DllImport("kernel32.dll")] static extern bool GlobalMemoryStatusEx(ref Memoria m);
        public static long MemoriaLivre() { var m = new Memoria { Tamanho = (uint)Marshal.SizeOf(typeof(Memoria)) }; return GlobalMemoryStatusEx(ref m) ? (long)m.Livre : 0; }
    }
}
