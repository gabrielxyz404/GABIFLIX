using System;
using System.Collections.Generic;
using FramePlay.Regras;

namespace FramePlay
{
    /// O lugar do motor de legendas (acerto pelo som e tradução): um processo auxiliar em Java, ainda por ligar. Nada o usa. Protocolo em LEITOR.md.
    interface IMotorLegendas : IDisposable
    {
        /// url do vídeo (para o motor tirar o áudio), as falas da legenda em uso e a língua dela
        void Analisar(string url, IList<Fala> falas, string lingua);
        /// atraso a aplicar (ms, positivo = a legenda mais tarde) e se o áudio a confirmou
        event Action<long, bool> Veredito;
    }
}
