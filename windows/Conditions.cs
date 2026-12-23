// A app tem um só perfil em todos os PCs. Isto só serve para gastar MENOS (poupança de bateria, ligação medida, pouca memória livre); nunca para gastar mais.
// «Reduzir animações» do Windows já chega à página (prefers-reduced-motion) sem nada daqui.
using System;
using System.Runtime.InteropServices;

namespace FramePlay
{
    static class Conditions
    {
        [StructLayout(LayoutKind.Sequential)] struct Power { public byte Ac, Flag, Percent, Saver; public int Life, FullLife; }
        [DllImport("kernel32.dll")] static extern bool GetSystemPowerStatus(out Power p);
        [StructLayout(LayoutKind.Sequential)] struct Memory { public int Length, Load; public ulong TotalPhys, AvailPhys, TotalPage, AvailPage, TotalVirtual, AvailVirtual, Extended; }
        [DllImport("kernel32.dll")] static extern bool GlobalMemoryStatusEx(ref Memory m);
        [ComImport, Guid("DCB00008-570F-4A9B-8D69-199FDBA5723B"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface ICost { void GetCost(out uint cost, IntPtr destination); }

        public static bool BatterySaver => GetSystemPowerStatus(out var p) && p.Saver == 1;
        public static bool LowMemory
        {
            get
            {
                var m = new Memory { Length = Marshal.SizeOf(typeof(Memory)) };
                return GlobalMemoryStatusEx(ref m) && m.AvailPhys < 1536UL * 1024 * 1024;
            }
        }
        public static bool Metered
        {
            get
            {
                try
                {
                    var manager = (ICost)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("DCB00C01-570F-4A9B-8D69-199FDBA5723B")));
                    manager.GetCost(out var cost, IntPtr.Zero);
                    return (cost & 0x6) != 0;   // fixa (0x2) ou variável (0x4)
                }
                catch (Exception e) when (e is COMException || e is InvalidCastException) { return false; }
            }
        }
        /// a página deixa de adiantar pedidos (ela já respeita navigator.connection.saveData)
        public static bool Saving => BatterySaver || Metered || LowMemory;
    }
}
