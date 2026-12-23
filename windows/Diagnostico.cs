using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using System.Runtime.InteropServices;
using Microsoft.Web.WebView2.Core;

namespace FramePlay
{
    /// «Copiar informações do PC»: texto para colar numa mensagem quando algo corre mal. Só hardware e medidas: nada de endereços, contas nem títulos.
    static class Diagnostico
    {
        public const string LastVideo = "last-video.json";

        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        struct Device
        {
            public int Size;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string Name;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string Description;
            public int Flags;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string Id;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string Key;
        }
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern bool EnumDisplayDevices(string device, uint n, ref Device d, uint flags);
        [StructLayout(LayoutKind.Sequential)] struct Memory { public int Length, Load; public ulong TotalPhys, AvailPhys, TotalPage, AvailPage, TotalVirtual, AvailVirtual, Extended; }
        [DllImport("kernel32.dll")] static extern bool GlobalMemoryStatusEx(ref Memory m);
        [DllImport("user32.dll")] static extern int GetDisplayConfigBufferSizes(uint flags, out uint paths, out uint modes);
        [DllImport("user32.dll")] static extern int QueryDisplayConfig(uint flags, ref uint paths, byte[] pathInfo, ref uint modes, byte[] modeInfo, IntPtr topology);
        [DllImport("user32.dll")] static extern int DisplayConfigGetDeviceInfo(byte[] request);

        public static string Text(string webView)
        {
            var mem = new Memory { Length = Marshal.SizeOf(typeof(Memory)) };
            GlobalMemoryStatusEx(ref mem);
            var cards = new List<string>();
            var d = new Device { Size = Marshal.SizeOf(typeof(Device)) };
            for (uint i = 0; EnumDisplayDevices(null, i, ref d, 0); i++)
                if ((d.Flags & 8) == 0 && !cards.Contains(d.Description)) cards.Add(d.Description);   // 8 = ecrã espelho
            var v = Data.Read(LastVideo);
            long app;
            using (var me = Process.GetCurrentProcess()) app = me.PrivateMemorySize64;
            return string.Join("\r\n", new[]
            {
                "FramePlay " + Updater.Shown + " (" + RuntimeInformation.ProcessArchitecture + ")",
                "Windows " + Environment.OSVersion.Version + ", " + RuntimeInformation.OSArchitecture,
                "Placa gráfica: " + (cards.Count > 0 ? string.Join(" + ", cards) : "desconhecida"),
                "HDR: " + Hdr(),
                string.Format("Memória: {0:0.0} GB ({1:0.0} GB livres); FramePlay.exe usa {2} MB", mem.TotalPhys / 1073741824.0, mem.AvailPhys / 1073741824.0, app >> 20),
                "Processadores: " + Environment.ProcessorCount,
                "WebView2 " + webView,
                v == null ? "Último vídeo: ainda nenhum" : "Último vídeo: " + v.Str("video") + "; descodificação por hardware: " + (v.Str("hw") == "True" ? "sim" : "não"),
            });
        }

        /// por cada ecrã ligado: o HDR está ligado no Windows, desligado, ou o ecrã não o tem
        static string Hdr()
        {
            if (GetDisplayConfigBufferSizes(2, out var n, out var m) != 0) return "desconhecido";   // 2 = só os caminhos ativos
            var paths = new byte[72 * n];
            var modes = new byte[64 * m];
            if (QueryDisplayConfig(2, ref n, paths, ref m, modes, IntPtr.Zero) != 0) return "desconhecido";
            var list = new List<string>();
            for (var i = 0; i < n; i++)
            {
                // o Windows 11 24H2 distingue HDR de «cor alargada» (tipo 15); antes só há o tipo 9
                var two = Ask(15, 36, paths, i * 72 + 20);
                if (two != null) { var f = BitConverter.ToInt32(two, 20); list.Add((f & 0x10) == 0 ? "o ecrã não tem" : BitConverter.ToInt32(two, 32) == 2 ? "ligado" : "desligado"); continue; }
                var one = Ask(9, 32, paths, i * 72 + 20);
                if (one != null) { var f = BitConverter.ToInt32(one, 20); list.Add((f & 1) == 0 ? "o ecrã não tem" : (f & 2) != 0 ? "ligado" : "desligado"); }
            }
            return list.Count > 0 ? string.Join(" + ", list) : "desconhecido";
        }

        static byte[] Ask(int type, int size, byte[] paths, int target)
        {
            var b = new byte[size];
            BitConverter.GetBytes(type).CopyTo(b, 0);
            BitConverter.GetBytes(size).CopyTo(b, 4);
            Array.Copy(paths, target, b, 8, 12);   // adaptador (LUID) e número do ecrã
            return DisplayConfigGetDeviceInfo(b) == 0 ? b : null;
        }
    }
}
