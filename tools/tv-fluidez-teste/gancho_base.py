#!/usr/bin/env python3
"""Marcadores de medição para a versão BASE (a nova já os tem no código, ligados por gfPerf): onde o foco foi parar (GFNAV), o tamanho das imagens
descodificadas (GFIMG), os pedidos de rede dos catálogos (GFNET), o StrictMode e o "Início pronto" (reportFullyDrawn). Só para medir antes/depois no emulador;
não muda o comportamento. Uso: gancho_base.py RAIZ_DO_REPOSITORIO_BASE"""
import sys, os
P = os.path.join(sys.argv[1], 'android/app/src/main/java/io/github/gabrielxyz404/gabiflix/tv/')

# a main atual já traz os marcadores no código (TvPerf, ligados por gfPerf): nada a acrescentar (os ganchos abaixo servem só a bases antigas)
if os.path.exists(P + 'TvPerf.java'):
    print('a base já traz os marcadores (TvPerf): sem ganchos'); sys.exit(0)

def sub(fn, a, b):
    s = open(P + fn).read()
    if b in s: return
    assert a in s, (fn, a[:80])
    open(P + fn, 'w').write(s.replace(a, b, 1))

# StrictMode (avisos no log, como a versão nova com gfStrict)
sub('TvBase.java', '        TvTestHooks.apply(getApplicationContext(), getIntent());\n',
    '''        TvTestHooks.apply(getApplicationContext(), getIntent());
        try {
            android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build());
            android.os.StrictMode.setVmPolicy(new android.os.StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build());
        } catch (Throwable ignored) {}
''')

# Início utilizável: o foco chegou a um serviço (a main atual já chama reportFullyDrawn: aí não há nada a acrescentar)
if 'reportFullyDrawn' not in open(P + 'TvHomeActivity.java').read():
    sub('TvHomeActivity.java', '''            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(pos);
                if (h != null) h.itemView.requestFocus();
                else if (tries < 10) list.postDelayed(() -> focusCard(pos, tries + 1), 30);''',
        '''            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(pos);
                if (h != null) { h.itemView.requestFocus(); if (!gfDrawn) { gfDrawn = true; reportFullyDrawn(); } }
                else if (tries < 10) list.postDelayed(() -> focusCard(pos, tries + 1), 30);''')
    sub('TvHomeActivity.java', '    private void focusCard(int pos, int tries) {', '    private boolean gfDrawn;\n\n    private void focusCard(int pos, int tries) {')


# onde o foco foi parar
sub('PosterAdapter.java', '            if (holder.a.expandable) { holder.a.setExpanded(holder, holder.a.items.get(pos), has);',
    '''            if (has) android.util.Log.i("GFNAV", "nav|" + Integer.toHexString(System.identityHashCode(holder.a)) + "|" + pos + "|" + holder.a.items.size() + "|" + holder.a.items.get(pos).optString("name"));
            if (holder.a.expandable) { holder.a.setExpanded(holder, holder.a.items.get(pos), has);''')

# tamanho das imagens descodificadas
sub('Ui.java', '''                .format(DecodeFormat.PREFER_RGB_565).centerCrop()
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(160))
                .into(img);
    }

    /** cartão 16:9''', '''                .format(DecodeFormat.PREFER_RGB_565).centerCrop()
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(160))
                .listener(new com.bumptech.glide.request.RequestListener<Drawable>() {
                    @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<Drawable> t, boolean first) { return false; }
                    @Override public boolean onResourceReady(Drawable r, Object model, com.bumptech.glide.request.target.Target<Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
                        if (r instanceof android.graphics.drawable.BitmapDrawable) {
                            android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) r).getBitmap();
                            android.util.Log.i("GFIMG", "img|poster|" + b.getWidth() + "x" + b.getHeight() + "|" + b.getConfig() + "|" + img.getWidth() + "x" + img.getHeight());
                        }
                        return false;
                    }
                })
                .into(img);
    }

    /** cartão 16:9''')

# pedidos de rede dos catálogos
sub('Net.java', '''    private static String request(String url, String body, int timeout) throws IOException {
''', '''    private static String request(String url, String body, int timeout) throws IOException {
        try {
            URL gu = new URL(url);
            String gh = gu.getHost();
            if (gh.endsWith(".github.io") || gh.contains("cinemeta")) android.util.Log.i("GFNET", (body != null ? "post" : "get") + "|" + gh + gu.getPath());
        } catch (Exception ignored) {}
''')
print('gancho aplicado')
