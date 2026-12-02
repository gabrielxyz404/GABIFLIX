#!/usr/bin/env python3
"""Marcadores GFPERF do banner para a versão BASE (a nova já os tem no código): banner-open ao abrir o banner e banner-art quando a imagem larga chega.
Só para medir antes/depois no emulador; não muda o comportamento. Uso: gancho_base.py RAIZ"""
import sys, os
P = os.path.join(sys.argv[1], 'android/app/src/main/java/io/github/gabrielxyz404/gabiflix/tv/')
def sub(fn, a, b):
    s = open(P + fn).read()
    if b in s: return
    assert a in s, (fn, a[:70])
    open(P + fn, 'w').write(s.replace(a, b, 1))
sub('PosterAdapter.java', '        h.expanded = true;\n        Context c = h.poster.getContext();\n',
    '        h.expanded = true;\n        android.util.Log.i("GFPERF", "banner-open|" + m.optString("name"));\n        Context c = h.poster.getContext();\n')
sub('Ui.java', '''        Glide.with(v.getContext()).load(url).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx).centerCrop()
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(200)).into(v);''',
'''        Glide.with(v.getContext()).load(url).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx).centerCrop()
                .listener(new com.bumptech.glide.request.RequestListener<Drawable>() {
                    @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<Drawable> t, boolean first) { return false; }
                    @Override public boolean onResourceReady(Drawable r, Object model, com.bumptech.glide.request.target.Target<Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
                        android.util.Log.i("GFPERF", "banner-art|x|backdrop|" + ds); return false; }
                })
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(200)).into(v);''')
