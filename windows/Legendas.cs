using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using FramePlay.Regras;
using LibVLCSharp.Shared;

namespace FramePlay
{
    /// A ligação do leitor ao motor de legendas: o motor procura, escolhe e acerta (as regras são as do Android); aqui só se mostra o que ele manda e se lhe diz o que o leitor faz.
    sealed partial class PlayerForm
    {
        MotorLegendas motor;
        int doMotor;               // quantas das «external» são do motor (os índices são os mesmos)
        bool motorRespondeu, escolheuLegenda;
        long motorEstadoEm;
        Trecho? aberturaPeloSom;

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
                subs = play.Subs.Select(u => u.AbsoluteUri).ToArray(), subBases = Json.Text(play.SubBases.Select(b => new { n = b.Key, b = b.Value }).ToArray())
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
                    if (cueIndex >= 0) cueIndex += l.Count;
                    doMotor = l.Count;
                    subsFetched = true;
                    // chegaram depois da escolha automática: escolhe outra vez, se ninguém escolheu entretanto
                    if (!escolheuLegenda && CurrentSub() == "s:-1") tracksApplied = false;
                    Data.Log("leitor: legendas do motor: " + l.Count);
                    break;
                case "atraso": PorAtraso(o.Num("ms")); break;
                case "usar": if (i < doMotor) Pick("x:" + i, false); break;
                case "texto": if (cueIndex == i) { var _ = LoadSub(i); } break;
                case "acertadas": Notice("Legendas acertadas ✓", 2500); break;
                case "aviso": Notice(o.Str("t"), 2500); break;
                case "estado": Post(new { type = "motor", t = o.Str("t"), tom = o.Num("tom") }); break;
                case "botao":
                    Post(new { type = "motor", t = o.Str("t"), tom = o.Num("tom"), fim = true });
                    Notice(o.Str("t"), 5000);
                    Data.Log("sincronizar pela fala: " + o.Str("t"));
                    break;
                case "abertura": aberturaPeloSom = new Trecho { From = o.Num("de"), To = o.Num("ate") }; marksAt = 0; Data.Log("abertura achada pelo som"); break;
            }
        }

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
            motor.Enviar(new { c = "estado", tocar = mp.IsPlaying, carregar, pausa = userPaused, t, dur = length, audio = mp.AudioTrack, perdidos = media.Statistics.LostPictures });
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
}
