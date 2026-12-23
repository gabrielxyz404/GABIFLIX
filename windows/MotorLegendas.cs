using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using LibVLCSharp.Shared;

namespace FramePlay
{
    /// O motor de legendas do Android num processo Java à parte (windows/motor), em linhas JSON pelo stdin/stdout. Protocolo em LEITOR.md.
    /// Vive com o leitor (passa de um episódio para o seguinte) e morre com ele: pelo Dispose, ou pelo Windows se a app cair (job object).
    sealed class MotorLegendas : IDisposable
    {
        static readonly string Pasta = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "motor");
        static string Java => Path.Combine(Pasta, "jre", "bin", "java.exe");

        readonly Process processo;
        readonly SafeJob job;
        readonly Captura captura;
        readonly object cano = new object();
        volatile bool fechado;

        /// cada linha do motor (noutra thread), menos as da captura e do registo
        public Action<Dictionary<string, object>> Mensagem;
        public bool Vivo { get { try { return !fechado && !processo.HasExited; } catch (InvalidOperationException) { return false; } } }

        /// null se o motor não está instalado ou não arranca: o leitor segue sem ele
        public static MotorLegendas Abrir(Func<LibVLC> vlc)
        {
            if (!File.Exists(Java)) return null;
            try { return new MotorLegendas(vlc); }
            catch (Exception e) when (e is Win32Exception || e is InvalidOperationException || e is IOException) { Data.Log("motor: não arrancou (" + e.GetType().Name + ")"); return null; }
        }

        MotorLegendas(Func<LibVLC> vlc)
        {
            captura = new Captura(vlc);
            var dados = Path.Combine(Data.Dir, "motor");
            Directory.CreateDirectory(dados);
            var a = // pouca memória primeiro (medido: 78 MB em vez de 129 depois de uma análise, ao mesmo tempo)
                "-Xms8m -Xmx192m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:MinHeapFreeRatio=5 -XX:MaxHeapFreeRatio=10 -Dfile.encoding=UTF-8 \"-Djava.library.path=" + Pasta + "\" -cp \"" + Path.Combine(Pasta, "motor.jar") +
                "\" io.github.gabrielxyz404.gabiflix.Motor \"" + dados + "\" \"" + Path.Combine(Pasta, "silero_v5_16k.bin") + "\"";
            // só nos testes: o addon de legendas de imitação
            if (Args.Has("--test-data") && Args.Get("--test-subs") != null) a += " subsBase " + Args.Get("--test-subs");
            var si = new ProcessStartInfo(Java, a) { UseShellExecute = false, CreateNoWindow = true, RedirectStandardInput = true, RedirectStandardOutput = true, StandardOutputEncoding = Encoding.UTF8, WorkingDirectory = Pasta };
            si.EnvironmentVariables.Remove("JAVA_TOOL_OPTIONS");
            si.EnvironmentVariables.Remove("_JAVA_OPTIONS");
            job = SafeJob.Create();
            processo = Process.Start(si);
            job.Add(processo);
            try { processo.PriorityClass = ProcessPriorityClass.BelowNormal; } catch (Exception e) when (e is Win32Exception || e is InvalidOperationException) { }   // o filme primeiro
            processo.OutputDataReceived += (s, e) => { if (e.Data != null) Linha(e.Data); };
            processo.BeginOutputReadLine();
        }

        void Linha(string l)
        {
            var o = Json.Obj(l);
            switch (o.Str("m"))
            {
                case "": break;
                case "log": Data.Log(o.Str("t")); break;
                case "cap": Task.Run(() => Enviar(captura.Ouvir(o))); break;
                case "capparar": captura.Parar(); break;
                case "capfechar": Task.Run(() => captura.Fechar()); break;
                default: Mensagem?.Invoke(o); break;
            }
        }

        public void Enviar(object o)
        {
            if (fechado) return;
            var b = Encoding.UTF8.GetBytes(Json.Text(o) + "\n");
            try { lock (cano) { processo.StandardInput.BaseStream.Write(b, 0, b.Length); processo.StandardInput.BaseStream.Flush(); } }
            catch (Exception e) when (e is IOException || e is ObjectDisposedException || e is InvalidOperationException) { }   // o processo já saiu
        }

        public void Dispose()
        {
            if (fechado) return;
            fechado = true;
            Mensagem = null;
            captura.Parar();
            job.Dispose();   // mata o processo
            processo.Dispose();
            Task.Run(() => captura.Fechar());
        }

        /// job object: o processo auxiliar acaba quando a app acabar, seja como for
        sealed class SafeJob : IDisposable
        {
            [StructLayout(LayoutKind.Sequential)] struct Basic { public long A, B; public uint Flags; public UIntPtr C, D; public uint E; public UIntPtr F; public uint G, H; }
            [StructLayout(LayoutKind.Sequential)] struct Extended { public Basic Basic; public ulong I1, I2, I3, I4, I5, I6; public UIntPtr M1, M2, M3, M4; }
            [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern IntPtr CreateJobObject(IntPtr a, string name);
            [DllImport("kernel32.dll", SetLastError = true)] static extern bool SetInformationJobObject(IntPtr job, int kind, ref Extended info, int size);
            [DllImport("kernel32.dll", SetLastError = true)] static extern bool AssignProcessToJobObject(IntPtr job, IntPtr process);
            [DllImport("kernel32.dll", SetLastError = true)] static extern bool CloseHandle(IntPtr h);
            IntPtr h;
            public static SafeJob Create()
            {
                var j = new SafeJob { h = CreateJobObject(IntPtr.Zero, null) };
                var x = new Extended { Basic = new Basic { Flags = 0x2000 } };   // KILL_ON_JOB_CLOSE
                if (j.h == IntPtr.Zero || !SetInformationJobObject(j.h, 9, ref x, Marshal.SizeOf(typeof(Extended)))) throw new Win32Exception();
                return j;
            }
            public void Add(Process p) { if (!AssignProcessToJobObject(h, p.Handle)) { var e = new Win32Exception(); try { p.Kill(); } catch (InvalidOperationException) { } throw e; } }
            public void Dispose() { if (h != IntPtr.Zero) CloseHandle(h); h = IntPtr.Zero; }
        }
    }

    /// O áudio de um trecho do filme para um WAV mono, numa segunda instância do libVLC (a do filme não é tocada): o mesmo caminho do Android (AudioCapEngine) e do Mac (AudioCap).
    /// Sem saída de som o libVLC lê e descodifica tão depressa quanto a rede e o processador deixam. Uma captura de cada vez, sempre fora da thread da janela.
    sealed class Captura
    {
        const int BytesPorSegundo = 96000;   // 48 kHz, 16 bits, mono (WavPcm.FILE_RATE)
        readonly Func<LibVLC> abrir;
        readonly object uma = new object();
        LibVLC vlc;
        volatile int geracao;

        public Captura(Func<LibVLC> vlc) { abrir = vlc; }
        public void Parar() { Interlocked.Increment(ref geracao); }
        public void Fechar() { lock (uma) { vlc?.Dispose(); vlc = null; } }

        public object Ouvir(Dictionary<string, object> o)
        {
            var minha = geracao;
            var wav = o.Str("wav");
            var relogio = Stopwatch.StartNew();
            string fim = "erro", faixa = "?";
            double pcm = 0;
            lock (uma)
                if (minha != geracao) fim = "cancelado";
                else
                    try
                    {
                        fim = Correr(o, wav, minha, out faixa);
                        var f = new FileInfo(wav);
                        if (f.Exists) pcm = Math.Max(0, f.Length - 44) / (double)BytesPorSegundo;
                    }
                    catch (Exception e) when (e is VLCException || e is IOException || e is UnauthorizedAccessException || e is UriFormatException) { fim = "erro " + e.GetType().Name; }
            var ok = pcm > 0 && minha == geracao;
            Data.Log("motor: ouviu " + o.Num("de") / 1000 + " s + " + o.Num("dur") / 1000 + " s: " + fim + ", " + pcm.ToString("0", CultureInfo.InvariantCulture) + " s de som em " + relogio.ElapsedMilliseconds + " ms");
            return new { c = "cap", id = o.Num("id"), ok, fim, pcm, seg = relogio.Elapsed.TotalSeconds, faixa };
        }

        string Correr(Dictionary<string, object> o, string wav, int minha, out string faixa)
        {
            faixa = "?";
            File.Delete(wav);
            if (vlc == null) vlc = abrir();
            long de = o.Num("de"), dur = o.Num("dur"), prazo = o.Num("prazo"), id = o.Num("faixa");
            Func<long, string> s = ms => (ms / 1000.0).ToString("0.000", CultureInfo.InvariantCulture);
            using (var fimEv = new ManualResetEventSlim())
            using (var m = new Media(vlc, new Uri(o.Str("url"))))
            using (var mp = new MediaPlayer(vlc))
            {
                foreach (var x in new[] { ":no-video", ":no-spu", ":network-caching=600", ":http-reconnect", ":no-sout-all", ":start-time=" + s(de), ":stop-time=" + s(de + dur) }) m.AddOption(x);
                if (o.Num("cfg") == 1) m.AddOption(":avcodec-threads=1");
                if (id >= 0) { m.AddOption(":audio-track-id=" + id); faixa = "pedida " + id; }
                m.AddOption(":sout=#transcode{acodec=s16l,channels=1,samplerate=48000}:std{access=file,mux=wav,dst=\"" + wav.Replace('\\', '/') + "\"}");
                var porque = "tempo esgotado";
                mp.EndReached += (a, b) => { porque = "fim"; fimEv.Set(); };
                mp.EncounteredError += (a, b) => { porque = "erro do libVLC"; fimEv.Set(); };
                mp.Play(m);
                var t = Stopwatch.StartNew();
                long tamanho = 0, cresceu = 0;
                while (!fimEv.Wait(200))
                {
                    if (minha != geracao) { porque = "cancelado"; break; }
                    var f = new FileInfo(wav);
                    var n = f.Exists ? f.Length : 0;
                    if (n > tamanho) { tamanho = n; cresceu = t.ElapsedMilliseconds; }
                    // antes do primeiro dado a procura no ficheiro remoto pode demorar; depois, 30 s parado é a rede ou o servidor
                    if (t.ElapsedMilliseconds - cresceu > (tamanho > 44 ? 30000 : 60000)) { porque = tamanho > 44 ? "a leitura parou" : "sem dados do servidor"; break; }
                    if (t.ElapsedMilliseconds > prazo) break;
                }
                var r = porque;   // o Stop a seguir não pode trocar o motivo
                mp.Stop();        // fecha o ficheiro
                return r;
            }
        }
    }
}
