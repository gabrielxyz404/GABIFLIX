package io.github.gabrielxyz404.gabiflix.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import io.github.gabrielxyz404.gabiflix.R;

/**
 * Abertura «Montagem» da TV: por cima da Início (que carrega por trás, sem esperar), o cubo do FramePlay monta-se (a face de cima desce, a do F vem da esquerda,
 * a do P da direita), aparece «FramePlay» e tudo esmorece. ~0,9 s, só translação e opacidade em ImageViews (ViewPropertyAnimator), sem camadas de placa de vídeo.
 * Só no arranque a frio (o primeiro Início deste processo); qualquer tecla salta. As imagens leem-se numa thread a partir do início do onCreate, em paralelo com a
 * construção da Início; se ainda não estiverem prontas no fim, não há abertura (nunca atrasa o arranque).
 */
final class Abertura {
    private static final int BG = 0xFF0B0C10;
    // tamanhos em píxeis das imagens (drawable-nodpi, o cubo a 1080p); posição das faces dentro do cubo
    private static final int CUBO_W = 374, CUBO_H = 430, NOME_W = 386, NOME_H = 75, FOLGA = 44;
    private static final int[][] POS = {{0, 0}, {0, 107}, {186, 107}};   // cima, esquerda (F), direita (P)
    private static final int[] RES = {R.drawable.ab_cima, R.drawable.ab_esq, R.drawable.ab_dir};
    private static final float TAMANHO = 0.38f;   // altura do cubo / altura do ecrã (a 1080p: 410 px; com o nome ocupa metade do ecrã, como na versão web)

    private static boolean jaMostrou;   // só o primeiro Início de cada processo (arranque a frio)

    private final TvHomeActivity a;
    private final Thread leitura;
    private volatile Bitmap[] faces;
    private volatile Bitmap nome;
    private FrameLayout raiz;
    private ImageView[] iv = new ImageView[4];   // cima, F, P, nome
    private boolean ativa, saltou;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable limite = this::fim;   // tempo-limite de segurança: a abertura sai sempre, mesmo que a animação não termine
    private static final int LIMITE_MS = 1500;

    /** a camada de cima: o esmorecer (alpha) aplica-se a cada imagem em vez de criar uma camada do ecrã inteiro fora do ecrã (poupa memória e tempo de GPU na TV fraca) */
    private static final class Camada extends FrameLayout {
        Camada(android.content.Context c) { super(c); }
        @Override public boolean hasOverlappingRendering() { return false; }
    }

    private Abertura(TvHomeActivity a) {
        this.a = a;
        leitura = new Thread(this::ler, "gf-abertura");
        leitura.setPriority(Thread.NORM_PRIORITY);
    }

    /** no início do onCreate (depois de o duplicado ter saído): devolve a abertura a mostrar, ou null (não é arranque a frio) */
    static Abertura preparar(TvHomeActivity a, Bundle guardado) {
        if (jaMostrou) return null;
        jaMostrou = true;   // mesmo que esta não apareça, voltar à Início neste processo nunca a repete
        if (guardado != null) return null;
        // nos APK de teste só com gfAbertura (as outras provas mandam teclas logo a seguir ao arranque e a abertura comê-las-ia)
        if (TvTestHooks.ON && !a.getIntent().getBooleanExtra("gfAbertura", false)) return null;
        Abertura x = new Abertura(a);
        x.leitura.start();
        return x;
    }

    private void ler() {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            Bitmap[] f = new Bitmap[3];
            for (int i = 0; i < 3; i++) f[i] = BitmapFactory.decodeResource(a.getResources(), RES[i], o);
            nome = BitmapFactory.decodeResource(a.getResources(), R.drawable.ab_nome, o);
            faces = f;
        } catch (Throwable ignored) {}
    }

    /** no fim do onCreate, com a Início já posta no ecrã: cobre-a e anima. Não espera pelas imagens mais do que um instante. */
    void montar() {
        try {
            try { leitura.join(60); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            final Bitmap[] f = faces; final Bitmap n = nome;
            if (f == null || n == null || f[0] == null || f[1] == null || f[2] == null || n == null) return;   // sem as imagens a tempo: sem abertura
            int altEcra = a.getResources().getDisplayMetrics().heightPixels;
            float s = TAMANHO * altEcra / (float) CUBO_H;
            raiz = new Camada(a);
            raiz.setBackgroundColor(Ui.bg(raiz.getContext(), BG));
            raiz.setClickable(true);                 // toques e cliques do rato ficam aqui (e saltam)
            raiz.setOnClickListener(v -> salta());
            raiz.setFocusable(false);
            raiz.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            int totalH = CUBO_H + FOLGA + NOME_H;
            FrameLayout cena = new FrameLayout(a);
            cena.setClipChildren(false);
            cena.setScaleX(s); cena.setScaleY(s);
            cena.setPivotX(CUBO_W / 2f); cena.setPivotY(totalH / 2f);
            for (int i = 0; i < 3; i++) {
                ImageView v = new ImageView(a);
                v.setImageBitmap(f[i]);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(f[i].getWidth(), f[i].getHeight());
                lp.leftMargin = POS[i][0]; lp.topMargin = POS[i][1];
                cena.addView(v, lp);
                iv[i] = v;
            }
            ImageView nv = new ImageView(a);
            nv.setImageBitmap(n);
            nv.setScaleType(ImageView.ScaleType.FIT_XY);
            FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(NOME_W, NOME_H);
            nl.leftMargin = (CUBO_W - NOME_W) / 2; nl.topMargin = CUBO_H + FOLGA;
            cena.addView(nv, nl);
            iv[3] = nv;
            raiz.addView(cena, new FrameLayout.LayoutParams(CUBO_W, totalH, Gravity.CENTER));
            // estado de partida (escondido); o resto da Início continua a ser construída por baixo
            iv[0].setAlpha(0f); iv[0].setTranslationY(-230f);
            iv[1].setAlpha(0f); iv[1].setTranslationX(-300f);
            iv[2].setAlpha(0f); iv[2].setTranslationX(300f);
            iv[3].setAlpha(0f); iv[3].setTranslationY(16f);
            a.addContentView(raiz, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ativa = true;
            h.postDelayed(limite, LIMITE_MS);   // conta desde já (mesmo que o primeiro quadro nunca chegue ou o fim da animação se perca)
            android.util.Log.i("GFABERTURA", "montada");
            // a animação só começa depois do primeiro quadro (o mais pesado: a Início a medir e a desenhar), para o começo não ser comido
            raiz.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    raiz.getViewTreeObserver().removeOnPreDrawListener(this);
                    raiz.post(Abertura.this::animar);
                    return true;
                }
            });
        } catch (Throwable t) {
            fim();
        }
    }

    private void animar() {
        if (!ativa || saltou) return;
        android.util.Log.i("GFABERTURA", "inicio");
        DecelerateInterpolator dec = new DecelerateInterpolator(2.2f);
        iv[0].animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(300).setInterpolator(dec).start();
        iv[1].animate().alpha(1f).translationX(0f).setStartDelay(80).setDuration(300).setInterpolator(dec).start();
        iv[2].animate().alpha(1f).translationX(0f).setStartDelay(160).setDuration(300).setInterpolator(dec).start();
        iv[3].animate().alpha(1f).translationY(0f).setStartDelay(400).setDuration(200).setInterpolator(dec).start();
        raiz.animate().alpha(0f).setStartDelay(250).setDuration(160).withEndAction(this::fim).start();
    }

    boolean ativa() { return ativa; }

    /** qualquer tecla ou clique: esmorece depressa a partir de onde estiver */
    void salta() {
        if (!ativa || saltou) return;
        saltou = true;
        android.util.Log.i("GFABERTURA", "salta");
        for (ImageView v : iv) if (v != null) v.animate().cancel();
        raiz.animate().cancel();
        raiz.animate().alpha(0f).setStartDelay(0).setDuration(120).withEndAction(this::fim).start();
    }

    private void fim() {
        if (!ativa && raiz == null) return;
        ativa = false;
        h.removeCallbacks(limite);
        android.util.Log.i("GFABERTURA", "fim");
        try {
            if (raiz != null) {
                raiz.setVisibility(View.GONE);   // some já, mesmo que a remoção abaixo falhe
                raiz.animate().cancel();
                for (ImageView v : iv) if (v != null) { v.animate().cancel(); v.setImageDrawable(null); }
                ViewGroup p = (ViewGroup) raiz.getParent();
                if (p != null) p.removeView(raiz);
            }
        } catch (Throwable ignored) {}
        raiz = null; faces = null; nome = null;
    }

    /** onPause/onStop/onDestroy da Início: a abertura nunca fica parada nem volta */
    void limpar() { fim(); }
}
