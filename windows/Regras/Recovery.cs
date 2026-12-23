using System;

namespace FramePlay.Regras
{
    /// Porte de mac/Sources/PlayerRecovery.swift (e PlayerRecovery.java): a escada quando o vídeo pára de andar.
    public enum PlayState { Playing, Buffering, Opening, Paused, Stopped, Ended, Error, Other }
    public enum Act { None, Resume, Reseek, Rebuild, Finish, GiveUp }
    public struct Recovery { public Act Act; public long At; public string Why; }

    public sealed class StallWatchdog
    {
        public double L1 = 6, L2 = 12, L3 = 20, MinGap = 3;
        public int MaxRebuilds = 6;
        public long EndTolMs = 8000, MinPlayedMs = 5000;
        long lastTimeMs = -1;
        double progressAt, lastRebuildAt = -1000, healthySince = -1, lastObsAt = -1000;
        int level;
        public int Rebuilds { get; private set; }
        public bool GaveUp { get; private set; }

        public void Reset(double now, long? timeMs = null) { progressAt = now; level = 0; if (timeMs != null) lastTimeMs = timeMs.Value; }
        public double StalledSeconds(double now) => lastTimeMs < 0 ? 0 : Math.Max(0, now - progressAt);

        static Recovery R(Act a, long at = 0, string why = null) => new Recovery { Act = a, At = at, Why = why };

        /// chamado a cada ~0,4 s; userPaused = pausa de propósito
        public Recovery Observe(double now, long timeMs, long lengthMs, PlayState state, bool started, bool userPaused)
        {
            if (GaveUp) return R(Act.None);
            if (now - lastObsAt > 5) Reset(now, timeMs);   // o PC dormiu ou a app esteve suspensa
            lastObsAt = now;
            if (!started) { Reset(now, timeMs); return R(Act.None); }
            if (userPaused || state == PlayState.Paused) { Reset(now, timeMs); healthySince = -1; return R(Act.None); }
            var nearEnd = lengthMs > 0 && timeMs >= lengthMs - EndTolMs;
            if ((state == PlayState.Ended || state == PlayState.Stopped) && lengthMs <= 0 && timeMs < MinPlayedMs) return Rebuild(now, Math.Max(0, timeMs), "a fonte fechou sem tocar");
            if (state == PlayState.Ended || state == PlayState.Stopped)
                return lengthMs <= 0 || nearEnd ? R(Act.Finish) : Rebuild(now, timeMs, (state == PlayState.Ended ? "ligação fechada a meio" : "o VLC parou sozinho a meio") + " (" + timeMs / 1000 + " s de " + lengthMs / 1000 + " s)");
            if (state == PlayState.Error) return Rebuild(now, timeMs, "erro do VLC a meio");
            if (timeMs != lastTimeMs)
            {
                lastTimeMs = timeMs; progressAt = now; level = 0;
                if (healthySince < 0) healthySince = now;
                if (now - healthySince >= 45) Rebuilds = 0;
                return R(Act.None);
            }
            var stalled = now - progressAt;
            if (stalled < L1) return R(Act.None);
            healthySince = -1;
            if (nearEnd) return R(Act.Finish);
            if (stalled >= L3 && level < 3) return Rebuild(now, timeMs, "parado há " + (int)stalled + " s");
            if (stalled >= L2 && level < 2) { level = 2; return R(Act.Reseek, timeMs); }
            if (stalled >= L1 && level < 1) { level = 1; return R(Act.Resume); }
            return R(Act.None);
        }

        Recovery Rebuild(double now, long timeMs, string why)
        {
            if (now - lastRebuildAt < MinGap) return R(Act.None);
            if (Rebuilds >= MaxRebuilds) { GaveUp = true; return R(Act.GiveUp, timeMs, why + "; " + Rebuilds + " tentativas sem sucesso"); }
            Rebuilds++; lastRebuildAt = now; level = 3; progressAt = now; healthySince = -1;
            return R(Act.Rebuild, timeMs, why);
        }
    }

    /// Continuar do ponto, com confirmação: repete o seek até chegar; até lá não se grava progresso.
    public sealed class ResumeGuard
    {
        public enum Kind { None, Seek, Landed, GaveUp }
        public long TolMs = 20000;
        public double RetryEvery = 2.5, GiveUpAfter = 25;
        public int MaxTries = 4;
        public bool Active { get; private set; }
        public bool Failed { get; private set; }
        public long Target { get; private set; }
        int tries;
        double startedAt, lastTryAt = -1000;

        public void Begin(long target, double now) { Target = target; Active = true; Failed = false; tries = 0; startedAt = now; lastTryAt = -1000; }
        /// a pessoa mexeu no tempo: a retoma deixa de mandar
        public void Cancel() { Active = false; Failed = false; }

        public Kind Observe(double now, long timeMs, bool seekable)
        {
            if (Failed && timeMs >= Target - TolMs) Failed = false;
            if (!Active) return Kind.None;
            if (timeMs >= Target - TolMs) { Active = false; return Kind.Landed; }
            if (now - startedAt > GiveUpAfter || tries >= MaxTries && now - lastTryAt >= RetryEvery) { Active = false; Failed = true; return Kind.GaveUp; }
            if (seekable && now - lastTryAt >= RetryEvery) { tries++; lastTryAt = now; return Kind.Seek; }
            return Kind.None;
        }
    }

    /// o link morreu de vez? status HTTP, ou sem resposta o motivo (igual ao DeadLinkProbe do Mac); null = não se sabe ou está vivo
    public static class DeadLink
    {
        public enum NetError { Refused, Dns, Timeout, Other }
        public static string Classify(int? status, NetError error)
        {
            if (status != null) return status >= 400 && status != 429 ? "HTTP " + status : null;
            return error == NetError.Refused ? "ligação recusada" : error == NetError.Dns ? "nome não existe" : null;
        }
    }
}
