package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * «Ler capa» (só telemóvel): a câmara ao vivo com mira. O texto é lido no próprio aparelho (ML Kit, modelo dentro do APK); as imagens nunca são guardadas nem
 * saem do telemóvel. Devolve à MainActivity só o título (ou «escrever o nome», ou que não conseguiu) e a página faz a pesquisa de sempre.
 * A câmara API antiga (android.hardware.Camera) chega para isto e não acrescenta nenhuma biblioteca ao APK.
 */
@SuppressWarnings("deprecation")
public class CoverActivity extends Activity implements TextureView.SurfaceTextureListener {
    static final String RESULT = "r";
    private static final int REQ_CAMERA = 51;
    private static final long WEAK_MS = 7000, GIVE_UP_MS = 20000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final CoverTitle.Stable stable = new CoverTitle.Stable();
    private JSONObject texts = new JSONObject();
    private TextRecognizer reader;
    private TextureView preview;
    private Mira mira;
    private TextView pill, hint;
    private LinearLayout denied;
    private Camera camera;
    private int rotation, previewW, previewH;
    private Bitmap testFrame;   // só nos APK de teste (gfFrame): uma imagem de cartaz no lugar da câmara
    private boolean done;

    /** há câmara, é um telemóvel e o modelo de leitura vai neste APK (o leve de 32 bits da TV não o leva) */
    static boolean available(Context c) {
        try {
            if (MainActivity.isTv(c) || !c.getPackageManager().hasSystemFeature("android.hardware.camera.any")) return false;
            String[] model = c.getAssets().list("mlkit-google-ocr-models");
            return model != null && model.length > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private String text(String key, String fallback) { return texts.optString(key, fallback); }

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private TextView label(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private TextView pill(String s, int bg, int fg) {
        TextView t = label(s, 14, fg);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(24));
        t.setBackground(g);
        t.setPadding(dp(22), dp(11), dp(22), dp(11));
        return t;
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        try { texts = new JSONObject(getIntent().getStringExtra("t")); } catch (Exception ignored) {}
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        if (BuildConfig.GF_BENCH && getIntent().getStringExtra("gfFrame") != null) {
            testFrame = BitmapFactory.decodeFile(getIntent().getStringExtra("gfFrame"));
            Log.i("GFCover", "imagem de teste: " + (testFrame == null ? "ilegível" : testFrame.getWidth() + "x" + testFrame.getHeight()));
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        preview = new TextureView(this);
        preview.setSurfaceTextureListener(this);
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        if (testFrame != null) {   // o cartaz de teste no lugar da imagem da câmara (capturas)
            android.widget.ImageView shown = new android.widget.ImageView(this);
            shown.setImageBitmap(testFrame);
            shown.setPadding(dp(64), 0, dp(64), dp(90));
            root.addView(shown, new FrameLayout.LayoutParams(-1, -1));
        }
        mira = new Mira(this);
        root.addView(mira, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout ui = new FrameLayout(this);
        ui.setFitsSystemWindows(true);
        TextView x = pill("✕", 0x99101014, Color.WHITE);
        x.setContentDescription(text("close", "Fechar"));
        x.setPadding(0, 0, 0, 0);
        x.setOnClickListener(v -> finish());
        ui.addView(x, place(dp(44), dp(44), Gravity.TOP | Gravity.LEFT, dp(16), dp(14), 0, 0));
        TextView title = label(text("title", "Ler capa"), 17, Color.WHITE);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        ui.addView(title, place(-2, dp(44), Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(14), 0, 0));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        pill = pill(text("reading", "A ler…"), 0xCC101014, Color.WHITE);
        pill.setMaxLines(1);
        pill.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bottom.addView(pill, new LinearLayout.LayoutParams(-2, -2));
        hint = label(text("hint", "Aponta ao cartaz ou à capa. A ficha abre sozinha."), 14, 0xE6F4F4F6);
        hint.setPadding(dp(40), dp(14), dp(40), dp(22));
        bottom.addView(hint);
        TextView write = pill(text("write", "Escrever o nome"), 0xCC101014, Color.WHITE);
        write.setOnClickListener(v -> finishWith("write", "1"));
        bottom.addView(write, new LinearLayout.LayoutParams(-2, -2));
        ui.addView(bottom, place(-1, -2, Gravity.BOTTOM, 0, 0, 0, dp(28)));

        denied = new LinearLayout(this);
        denied.setOrientation(LinearLayout.VERTICAL);
        denied.setGravity(Gravity.CENTER);
        denied.setPadding(dp(32), 0, dp(32), 0);
        denied.setVisibility(View.GONE);
        TextView why = label(text("denied", "Sem acesso à câmara não consigo ler a capa. Podes permitir nas definições do telemóvel."), 16, Color.WHITE);
        why.setPadding(0, 0, 0, dp(20));
        denied.addView(why);
        TextView settings = pill(text("settings", "Abrir definições"), 0xFFF4F4F6, 0xFF0B0B0F);
        settings.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))); } catch (Exception ignored) {}
        });
        denied.addView(settings);
        ui.addView(denied, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        root.addView(ui, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        if (testFrame != null) {
            startClock();
            main.post(this::readNext);
        } else if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    private static FrameLayout.LayoutParams place(int w, int h, int gravity, int l, int t, int r, int b) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h, gravity);
        p.setMargins(l, t, r, b);
        return p;
    }

    private boolean permitted() { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code != REQ_CAMERA) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startCamera();
        else showDenied();
    }

    private void showDenied() {
        Log.i("GFCover", "sem permissão da câmara");
        stopCamera();
        denied.setVisibility(View.VISIBLE);
        pill.setVisibility(View.GONE);
        hint.setVisibility(View.GONE);
        mira.setVisibility(View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        startCamera();
    }

    @Override
    protected void onPause() {
        stopCamera();
        super.onPause();
    }

    /** sair, bloquear o ecrã ou ir para segundo plano fecha o ecrã (o diálogo da permissão não passa por aqui) */
    @Override
    protected void onStop() {
        super.onStop();
        if (testFrame == null && !isChangingConfigurations()) finish();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (reader != null) reader.close();
        super.onDestroy();
    }

    private void startClock() {
        main.postDelayed(weak, WEAK_MS);
        main.postDelayed(giveUp, testFrame != null ? 6 * GIVE_UP_MS : GIVE_UP_MS);   // imagem de teste: no emulador cada leitura demora segundos
    }

    private final Runnable weak = () -> hint.setText(text("weak", "Pouca luz ou capa tremida"));
    private final Runnable giveUp = () -> finishWith("failed", "1");

    private void startCamera() {
        if (camera != null || done || testFrame != null || !permitted() || !preview.isAvailable()) return;
        try {
            Camera.CameraInfo info = new Camera.CameraInfo();
            int id = 0;
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) { id = i; break; }
            }
            Camera.getCameraInfo(id, info);
            camera = Camera.open(id);
            int display = getWindowManager().getDefaultDisplay().getRotation() * 90;   // ROTATION_0..270 = 0..3
            boolean front = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT;
            rotation = front ? (info.orientation + display) % 360 : (info.orientation - display + 360) % 360;
            camera.setDisplayOrientation(front ? (360 - rotation) % 360 : rotation);
            Camera.Parameters p = camera.getParameters();
            Camera.Size best = p.getPreviewSize();
            for (Camera.Size s : p.getSupportedPreviewSizes())   // o mais perto de 1280x720: chega para ler um título e não pesa
                if (Math.abs(s.width * s.height - 921600) < Math.abs(best.width * best.height - 921600)) best = s;
            p.setPreviewSize(best.width, best.height);
            if (p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            previewW = best.width;
            previewH = best.height;
            fitPreview();
            camera.setPreviewTexture(preview.getSurfaceTexture());
            camera.startPreview();
            Log.i("GFCover", "câmara aberta " + previewW + "x" + previewH);
            startClock();
            main.postDelayed(this::readNext, 300);
        } catch (Exception e) {
            Log.w("GFCover", "câmara: " + e.getClass().getSimpleName() + " " + e.getMessage());
            stopCamera();
            finishWith("failed", "1");
        }
    }

    private void stopCamera() {
        if (camera == null) return;
        main.removeCallbacks(weak);
        main.removeCallbacks(giveUp);
        try {
            camera.setOneShotPreviewCallback(null);
            camera.stopPreview();
        } catch (Exception ignored) {}
        camera.release();
        camera = null;
        Log.i("GFCover", "câmara fechada");
    }

    /** a imagem enche o ecrã sem esticar (corta as sobras) */
    private void fitPreview() {
        float vw = preview.getWidth(), vh = preview.getHeight();
        if (vw <= 0 || vh <= 0 || previewW <= 0) return;
        float iw = rotation % 180 == 0 ? previewW : previewH, ih = rotation % 180 == 0 ? previewH : previewW;
        float scale = Math.max(vw / iw, vh / ih);
        Matrix m = new Matrix();
        m.setScale(iw * scale / vw, ih * scale / vh, vw / 2, vh / 2);
        preview.setTransform(m);
    }

    private void readNext() {
        if (done) return;
        if (testFrame != null) { read(InputImage.fromBitmap(testFrame, 0), testFrame.getWidth(), testFrame.getHeight()); return; }
        final Camera c = camera;
        if (c == null) return;
        c.setOneShotPreviewCallback((data, cam) -> {
            if (done || cam != camera) return;
            boolean turned = rotation % 180 != 0;
            read(InputImage.fromByteArray(data, previewW, previewH, rotation, InputImage.IMAGE_FORMAT_NV21), turned ? previewH : previewW, turned ? previewW : previewH);
        });
    }

    private void read(InputImage image, int iw, int ih) {
        reader.process(image).addOnCompleteListener(task -> {
            if (done || isFinishing()) return;
            if (task.isSuccessful()) got(task.getResult(), iw, ih);
            else Log.w("GFCover", "leitura falhou: " + task.getException());
            main.postDelayed(this::readNext, 200);
        });
    }

    private void got(Text found, int iw, int ih) {
        List<CoverTitle.Line> lines = new ArrayList<>();
        for (Text.TextBlock b : found.getTextBlocks())
            for (Text.Line l : b.getLines()) {
                Rect r = l.getBoundingBox();
                if (r != null) lines.add(new CoverTitle.Line(l.getText(), r.left, r.top, r.right, r.bottom));
            }
        // a mira (no ecrã) nas coordenadas da imagem; na imagem de teste vale a imagem toda
        int[] box = {0, 0, iw, ih};
        float vw = mira.getWidth(), vh = mira.getHeight();
        if (testFrame == null && vw > 0 && vh > 0) {
            float scale = Math.max(vw / iw, vh / ih), dx = (vw - iw * scale) / 2, dy = (vh - ih * scale) / 2, pad = dp(16);
            Rect m = mira.frame();
            box = new int[]{Math.round((m.left - pad - dx) / scale), Math.round((m.top - pad - dy) / scale),
                    Math.round((m.right + pad - dx) / scale), Math.round((m.bottom + pad - dy) / scale)};
        }
        String title = CoverTitle.pick(lines, box[0], box[1], box[2], box[3]);
        if (BuildConfig.GF_BENCH) Log.i("GFCover", "linhas=" + lines.size() + " título=" + title);
        if (title != null) pill.setText(text("readingOf", "A ler:") + " " + title);
        String sure = stable.push(title);
        if (sure != null) {
            pill.setText("✓ " + sure);
            finishWith("title", sure);
        }
    }

    private void finishWith(String key, String value) {
        if (done) return;
        done = true;
        main.removeCallbacksAndMessages(null);
        stopCamera();
        Log.i("GFCover", "resultado " + key + (BuildConfig.GF_BENCH ? "=" + value : ""));
        try { setResult(RESULT_OK, new Intent().putExtra(RESULT, new JSONObject().put(key, "title".equals(key) ? value : (Object) Boolean.TRUE).toString())); } catch (Exception ignored) {}
        main.postDelayed(this::finish, "title".equals(key) ? 350 : 0);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { startCamera(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { fitPreview(); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { stopCamera(); return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) {}

    /** os quatro cantos da mira (proporção de um cartaz) e o escurecido em cima e em baixo */
    private final class Mira extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint();

        Mira(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(Color.WHITE);
        }

        Rect frame() {
            int w = Math.round(Math.min(getWidth() * 0.72f, getHeight() * 0.48f / 1.45f)), h = Math.round(w * 1.45f);
            int l = (getWidth() - w) / 2, t = Math.round(getHeight() * 0.43f - h / 2f);
            return new Rect(l, t, l + w, t + h);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            shade.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xCC000000, 0x00000000, 0x00000000, 0xE6000000}, new float[]{0, 0.22f, 0.6f, 1}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), shade);
            Rect f = frame();
            float len = dp(30), r = dp(10);
            android.graphics.Path p = new android.graphics.Path();
            for (int i = 0; i < 4; i++) {
                float x = i % 2 == 0 ? f.left : f.right, y = i < 2 ? f.top : f.bottom, sx = i % 2 == 0 ? 1 : -1, sy = i < 2 ? 1 : -1;
                p.moveTo(x, y + sy * len);
                p.lineTo(x, y + sy * r);
                p.quadTo(x, y, x + sx * r, y);
                p.lineTo(x + sx * len, y);
            }
            c.drawPath(p, paint);
        }
    }
}
