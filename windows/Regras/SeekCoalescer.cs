using System;

namespace FramePlay.Regras
{
    /// Cópia de mac/Sources/SeekCoalescer.swift (e de SeekCoalescer.java): junta os toques seguidos num só seek e diz o que mostrar enquanto o VLC
    /// ainda não chegou. Lógica pura; «now» vem de fora.
    public sealed class SeekCoalescer
    {
        public const long WindowMs = 300, FirstWindowMs = 150, SpinnerMs = 400, GiveUpMs = 10000, JumpedMs = 1500;
        long pending = -1, lastTapAt, flyFrom = -1, flyTarget = -1, flyAt;
        int burstTaps;
        bool flyPlaying = true;
        public bool Flying { get; private set; }

        public long Tap(long delta, long now, long playerTime, long length)
        {
            var from = pending >= 0 ? pending : (Flying && now - flyAt < GiveUpMs ? flyTarget : playerTime);
            var t = Math.Max(0, from + delta);
            if (length > 0) t = Math.Min(t, Math.Max(0, length - 1000));
            pending = t; lastTapAt = now; burstTaps++;
            return t;
        }
        public long CurrentWindowMs => burstTaps == 1 ? FirstWindowMs : WindowMs;
        public void SetAbsolute(long t, long now) { pending = Math.Max(0, t); lastTapAt = now; }
        public bool Due(long now) => pending >= 0 && now - lastTapAt >= CurrentWindowMs;
        public long Commit() { var t = pending; pending = -1; burstTaps = 0; return t; }
        public bool Started(long from, long target, long now, bool playing)
        {
            if (Flying && target == flyTarget && now - flyAt < GiveUpMs) return false;
            Flying = true; flyFrom = from; flyTarget = target; flyAt = now; flyPlaying = playing;
            return true;
        }
        public bool OnTime(long t, long now)
        {
            if (!Flying) return false;
            if (now - flyAt >= GiveUpMs) { Flying = false; return true; }
            var small = Math.Abs(flyTarget - flyFrom) <= JumpedMs;
            var closeToTarget = Math.Abs(t - flyTarget) < Math.Abs(t - flyFrom);
            var oldTrajectory = flyPlaying ? flyFrom + (now - flyAt) : flyFrom;
            if (small || closeToTarget || Math.Abs(t - oldTrajectory) > JumpedMs) { Flying = false; return true; }
            return false;
        }
        public bool SpinnerWanted(long now) => Flying && now - flyAt >= SpinnerMs && now - flyAt < GiveUpMs;
        /// a barra e o relógio ignoram o tempo do leitor: há toques por enviar ou um seek por chegar
        public bool HoldsUi(long now) => pending >= 0 || (Flying && now - flyAt < GiveUpMs);
        public long ShownTarget(long now) => pending >= 0 ? pending : (Flying && now - flyAt < GiveUpMs ? flyTarget : -1);
        public void Cancel() { pending = -1; burstTaps = 0; Flying = false; }
    }
}
