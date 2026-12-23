using System;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;

namespace FramePlay
{
    static class Program
    {
        [DllImport("user32.dll")] static extern bool AllowSetForegroundWindow(int pid);

        [STAThread]
        static void Main(string[] argv)
        {
            Args.All = argv;
            if (Args.Get("--test-data") != null) Data.Dir = Args.Get("--test-data");
            var suffix = Args.Has("--test-data") ? ".teste" : "";
            // uma só instância por utilizador: a segunda só traz a primeira para a frente
            using (var mutex = new Mutex(true, @"Local\FramePlay.Instance" + suffix, out var first))
            using (var show = new EventWaitHandle(false, EventResetMode.AutoReset, @"Local\FramePlay.Show" + suffix))
            {
                if (!first) { AllowSetForegroundWindow(-1); show.Set(); return; }
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Application.ThreadException += (s, e) => Data.Log("erro: " + e.Exception);
                AppDomain.CurrentDomain.UnhandledException += (s, e) => Data.Log("erro fatal: " + e.ExceptionObject);
                Data.Log("arranque " + Updater.Current + " " + RuntimeInformation.ProcessArchitecture);
                var form = new MainForm();
                var wait = ThreadPool.RegisterWaitForSingleObject(show, (s, t) =>
                {
                    if (form.IsHandleCreated) form.BeginInvoke(new Action(form.ComeToFront));
                }, null, -1, false);
                Application.Run(form);
                wait.Unregister(null);
                GC.KeepAlive(mutex);
            }
        }
    }
}
