using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.Drawing.Text;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace FramePlay
{
    /// Uma só faixa no topo, como no Mac: a janela não tem barra de título própria (a página vai até cima e é ela que se arrasta, por app-region)
    /// e por cima ficam duas janelas filhas transparentes: os botões do Windows e a tira de redimensionar pela borda de cima.
    static class Win32
    {
        [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
        [StructLayout(LayoutKind.Sequential)] public struct SIZE { public int W, H; }
        [StructLayout(LayoutKind.Sequential)] public struct POINT { public int X, Y; }
        [StructLayout(LayoutKind.Sequential, Pack = 1)] public struct BLEND { public byte Op, Flags, Alpha, Format; }
        [StructLayout(LayoutKind.Sequential)] public struct TRACK { public int Size, Flags; public IntPtr Window; public int Hover; }
        public const int WM_NCCALCSIZE = 0x83, WM_NCHITTEST = 0x84, WM_NCMOUSEMOVE = 0xA0, WM_NCLBUTTONDOWN = 0xA1, WM_NCLBUTTONUP = 0xA2, WM_NCLBUTTONDBLCLK = 0xA3, WM_NCMOUSELEAVE = 0x2A2;
        public const int HTCAPTION = 2, HTMAXBUTTON = 9, HTTOP = 12;

        [DllImport("user32.dll")] public static extern bool IsZoomed(IntPtr h);
        [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr h);
        [DllImport("user32.dll")] public static extern int GetSystemMetricsForDpi(int index, uint dpi);
        [DllImport("user32.dll")] public static extern bool ReleaseCapture();
        [DllImport("user32.dll")] public static extern IntPtr SendMessage(IntPtr h, int msg, IntPtr w, IntPtr l);
        [DllImport("user32.dll")] public static extern bool TrackMouseEvent(ref TRACK t);
        [DllImport("user32.dll")] public static extern bool UpdateLayeredWindow(IntPtr h, IntPtr dst, IntPtr pos, ref SIZE size, IntPtr src, ref POINT srcPos, int key, ref BLEND blend, int flags);
        [DllImport("gdi32.dll")] public static extern IntPtr CreateCompatibleDC(IntPtr dc);
        [DllImport("gdi32.dll")] public static extern IntPtr SelectObject(IntPtr dc, IntPtr obj);
        [DllImport("gdi32.dll")] public static extern bool DeleteDC(IntPtr dc);
        [DllImport("gdi32.dll")] public static extern bool DeleteObject(IntPtr obj);

        /// como se o utilizador tivesse agarrado a barra de título (ou a borda) da janela
        public static void Grab(Form f, int hit) { ReleaseCapture(); SendMessage(f.Handle, WM_NCLBUTTONDOWN, (IntPtr)hit, IntPtr.Zero); }
    }

    /// janela filha com transparência por pixel por cima do WebView2 (alfa 1 = invisível mas ainda recebe o rato)
    abstract class Overlay : Control
    {
        protected override CreateParams CreateParams { get { var p = base.CreateParams; p.ExStyle |= 0x80000; return p; } }   // WS_EX_LAYERED
        protected virtual void Draw(Graphics g) { }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Redraw(); }
        protected override void OnSizeChanged(EventArgs e) { base.OnSizeChanged(e); Redraw(); }

        public void Redraw()
        {
            if (!IsHandleCreated || Width <= 0 || Height <= 0) return;
            using (var bmp = new Bitmap(Width, Height, PixelFormat.Format32bppPArgb))
            {
                using (var g = Graphics.FromImage(bmp)) { g.Clear(Color.FromArgb(1, 0, 0, 0)); Draw(g); }
                IntPtr dc = Win32.CreateCompatibleDC(IntPtr.Zero), hbmp = bmp.GetHbitmap(Color.FromArgb(0)), old = Win32.SelectObject(dc, hbmp);
                var size = new Win32.SIZE { W = Width, H = Height };
                var zero = new Win32.POINT();
                var blend = new Win32.BLEND { Alpha = 255, Format = 1 };
                Win32.UpdateLayeredWindow(Handle, IntPtr.Zero, IntPtr.Zero, ref size, dc, ref zero, 0, ref blend, 2);
                Win32.SelectObject(dc, old); Win32.DeleteObject(hbmp); Win32.DeleteDC(dc);
            }
        }
    }

    sealed class TopEdge : Overlay
    {
        public TopEdge() { Cursor = Cursors.SizeNS; TabStop = false; }
        protected override void OnMouseDown(MouseEventArgs e) { if (e.Button == MouseButtons.Left) Win32.Grab(FindForm(), Win32.HTTOP); }
    }

    /// minimizar, maximizar e fechar com as medidas do Windows 11; o de maximizar diz que é «o botão de maximizar», para os encaixes aparecerem
    sealed class Caption : Overlay
    {
        int hover = -1, pressed = -1;
        bool active = true;
        public bool Active { set { active = value; Redraw(); } }
        int ButtonWidth => (int)Math.Round(46 * DeviceDpi / 96f);
        public Size Wanted => new Size(ButtonWidth * 3, (int)Math.Round(32 * DeviceDpi / 96f));
        int At(int x) => Math.Max(0, Math.Min(2, x / Math.Max(1, ButtonWidth)));
        void Hover(int i) { if (hover != i) { hover = i; if (i < 0) pressed = -1; Redraw(); } }

        void Act(int i)
        {
            var f = FindForm();
            if (i == 0) f.WindowState = FormWindowState.Minimized;
            else if (i == 1) f.WindowState = f.WindowState == FormWindowState.Maximized ? FormWindowState.Normal : FormWindowState.Maximized;
            else f.Close();
        }

        protected override void Draw(Graphics g)
        {
            g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
            var f = FindForm();
            var glyphs = new[] { "\uE921", f != null && Win32.IsZoomed(f.Handle) ? "\uE923" : "\uE922", "\uE8BB" };
            using (var font = new Font("Segoe Fluent Icons", 10f * DeviceDpi / 96f, GraphicsUnit.Pixel))
            using (var fallback = new Font("Segoe MDL2 Assets", 10f * DeviceDpi / 96f, GraphicsUnit.Pixel))
            using (var fmt = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center })
                for (var i = 0; i < 3; i++)
                {
                    var r = new Rectangle(i * ButtonWidth, 0, ButtonWidth, Height);
                    if (i == hover)
                        using (var back = new SolidBrush(i == 2 ? Color.FromArgb(pressed == i ? 200 : 255, 196, 43, 28) : Color.FromArgb(pressed == i ? 16 : 26, 255, 255, 255))) g.FillRectangle(back, r);
                    var use = font.Name == "Segoe Fluent Icons" ? font : fallback;
                    var box = new RectangleF(r.X, r.Y, r.Width, r.Height);
                    using (var shade = new SolidBrush(Color.FromArgb(110, 0, 0, 0))) { var s = box; s.Offset(0, 1); g.DrawString(glyphs[i], use, shade, s, fmt); }
                    using (var ink = new SolidBrush(active || i == hover ? Color.White : Color.FromArgb(120, 255, 255, 255))) g.DrawString(glyphs[i], use, ink, box, fmt);
                }
        }

        protected override void OnMouseMove(MouseEventArgs e) => Hover(At(e.X));
        protected override void OnMouseLeave(EventArgs e) => Hover(-1);
        protected override void OnMouseDown(MouseEventArgs e) { if (e.Button == MouseButtons.Left) { pressed = At(e.X); Redraw(); } }
        protected override void OnMouseUp(MouseEventArgs e)
        {
            var i = pressed; pressed = -1; Redraw();
            if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location) && At(e.X) == i) Act(i);
        }

        protected override void WndProc(ref Message m)
        {
            switch (m.Msg)
            {
                case Win32.WM_NCHITTEST:
                    var p = PointToClient(new Point(unchecked((short)(long)m.LParam), unchecked((short)((long)m.LParam >> 16))));
                    if (At(p.X) == 1) { m.Result = (IntPtr)Win32.HTMAXBUTTON; return; }
                    break;
                case Win32.WM_NCMOUSEMOVE:
                    var t = new Win32.TRACK { Size = Marshal.SizeOf(typeof(Win32.TRACK)), Flags = 0x12, Window = Handle };   // TME_LEAVE | TME_NONCLIENT
                    Win32.TrackMouseEvent(ref t);
                    Hover(1);
                    break;
                case Win32.WM_NCMOUSELEAVE: Hover(-1); break;
                case Win32.WM_NCLBUTTONDOWN: case Win32.WM_NCLBUTTONDBLCLK: pressed = 1; Redraw(); m.Result = IntPtr.Zero; return;
                case Win32.WM_NCLBUTTONUP:
                    var was = pressed; pressed = -1; Redraw();
                    if (was == 1) Act(1);
                    m.Result = IntPtr.Zero; return;
            }
            base.WndProc(ref m);
        }
    }

    /// janela sem a barra de título do Windows: os botões ficam por cima do conteúdo (a janela principal e o leitor)
    class Framed : Form
    {
        protected bool fullscreen;
        protected Size normalSize, normalClient;
        readonly Caption caption = new Caption();
        readonly TopEdge topEdge = new TopEdge();

        protected Framed()
        {
            Controls.Add(caption);
            Controls.Add(topEdge);
            Activated += (s, e) => caption.Active = true;
            Deactivate += (s, e) => caption.Active = false;
        }

        /// no leitor os botões somem com os comandos
        protected virtual bool ShowCaption => !fullscreen;

        protected override void WndProc(ref Message m)
        {
            if (m.Msg == Win32.WM_NCCALCSIZE && m.WParam != IntPtr.Zero && !fullscreen) { NoCaption(ref m); return; }
            base.WndProc(ref m);
        }

        /// tira só a barra de título: as bordas de redimensionar, a sombra, os cantos e as animações do Windows ficam
        void NoCaption(ref Message m)
        {
            var top = ((Win32.RECT)Marshal.PtrToStructure(m.LParam, typeof(Win32.RECT))).Top;
            base.WndProc(ref m);
            var r = (Win32.RECT)Marshal.PtrToStructure(m.LParam, typeof(Win32.RECT));
            // maximizada, o Windows põe a moldura fora do ecrã: a página começa por baixo dela
            var dpi = (uint)DeviceDpi;
            r.Top = Win32.IsZoomed(Handle) ? top + Win32.GetSystemMetricsForDpi(33, dpi) + Win32.GetSystemMetricsForDpi(92, dpi) : top;
            Marshal.StructureToPtr(r, m.LParam, false);
        }

        // O WinForms guarda o tamanho em janela pela área de cliente e, ao restaurar, volta a somar-lhe uma barra de título que aqui não existe:
        // a janela crescia 31 px a cada maximizar ou minimizar. Repõe-se o tamanho que ela tinha mesmo.
        protected override void SetBoundsCore(int x, int y, int width, int height, BoundsSpecified specified)
        {
            if (!fullscreen && !normalSize.IsEmpty && new Size(width, height) == SizeFromClientSize(normalClient)) { width = normalSize.Width; height = normalSize.Height; }
            base.SetBoundsCore(x, y, width, height, specified);
        }

        protected override void OnResize(EventArgs e)
        {
            if (IsHandleCreated && !fullscreen && !Win32.IsZoomed(Handle) && !Win32.IsIconic(Handle)) { normalSize = Size; normalClient = ClientSize; }
            base.OnResize(e);
        }

        protected override void OnLayout(LayoutEventArgs e) { base.OnLayout(e); PlaceOverlays(); }

        protected void PlaceOverlays()
        {
            if (caption == null || !IsHandleCreated) return;
            var size = caption.Wanted;
            caption.Visible = ShowCaption;
            topEdge.Visible = !fullscreen && !Win32.IsZoomed(Handle);
            caption.SetBounds(ClientSize.Width - size.Width, 0, size.Width, size.Height);
            topEdge.SetBounds(0, 0, Math.Max(0, ClientSize.Width - size.Width), (int)Math.Round(5 * DeviceDpi / 96f));
            topEdge.BringToFront();
            caption.BringToFront();
            caption.Redraw();
        }
    }
}
