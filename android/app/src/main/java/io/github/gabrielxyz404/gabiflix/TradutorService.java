package io.github.gabrielxyz404.gabiflix;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.SystemClock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Tradução no aparelho, num PROCESSO À PARTE (":traducao"): o Bergamot usa ~330 MB de RAM e é código nativo. Fora do processo do leitor, o vídeo nunca
 * perde memória para ele nem cai se ele falhar, e ao desligar (o leitor larga a ligação: ao sair do vídeo, ou quando acaba) o processo morre e a RAM volta toda.
 * Protocolo (Messenger): MSG_RUN {in, out, cfg, model} -> MSG_PROGRESS {done,total}* -> MSG_DONE {ok, err, loadMs, translateMs, translated, total, peakKb, skipped}.
 * O ficheiro de saída só aparece completo (escreve-se num .tmp e renomeia-se) e só se traduziu quase tudo; uma tradução incompleta nunca entra.
 */
public final class TradutorService extends Service {
    static final int MSG_RUN = 1, MSG_PROGRESS = 2, MSG_DONE = 3;
    private volatile boolean cancelled = false;
    private Thread worker;

    private final Messenger inbox = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message m) {
            if (m.what != MSG_RUN || worker != null) return;
            final Messenger reply = m.replyTo;
            final Bundle b = m.getData();
            worker = new Thread(() -> run(b, reply), "gf-tradutor");
            worker.setDaemon(true);
            worker.start();
        }
    });

    @Override public IBinder onBind(Intent i) { return inbox.getBinder(); }

    @Override public boolean onUnbind(Intent i) { cancelled = true; return false; }

    /** a RAM do modelo nunca fica presa: ao largarem a ligação o processo acaba */
    @Override public void onDestroy() { cancelled = true; super.onDestroy(); Process.killProcess(Process.myPid()); }

    private void run(Bundle b, Messenger reply) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST);   // prioridade mínima: o vídeo e a interface vêm sempre primeiro
        Bundle res = new Bundle();
        SubTranslate.Engine eng = null;
        try {
            long t0 = SystemClock.elapsedRealtime();
            if (b.getBoolean("fake") && BuildConfig.GF_BENCH) {
                // só nos APK de teste (emulador x86, sem a biblioteca arm64): motor de mentira que devolve português; prova o fluxo todo menos o Bergamot (provado à parte no ARM)
                eng = new SubTranslate.Engine() {
                    int n = 0;
                    @Override public String id() { return "fake"; }
                    @Override public String[] translate(String[] src) { String[] o = new String[src.length]; for (int i = 0; i < o.length; i++) o[i] = "Você não sabe o que ela fez para nós, mas também está tudo bem [" + (++n) + "]"; return o; }
                };
            } else eng = new NativeBergamot(b.getString("cfg"), b.getString("model", "enpt"));
            long loadMs = SystemClock.elapsedRealtime() - t0;
            String en = new String(Files.readAllBytes(new File(b.getString("in")).toPath()), StandardCharsets.UTF_8);
            List<SubTranslate.Entry> es = SubTranslate.parse(en);
            final long[] lastTick = {0};
            SubTranslate.Stats st = SubTranslate.translate(es, eng, 0, 48, 0, () -> cancelled, (done, total) -> {
                long now = SystemClock.elapsedRealtime();
                if (now - lastTick[0] < 1500 || reply == null) return;
                lastTick[0] = now;
                Message pm = Message.obtain(null, MSG_PROGRESS);
                pm.getData().putInt("done", done);
                pm.getData().putInt("total", total);
                try { reply.send(pm); } catch (Throwable ignored) {}
            });
            int need = st.total - st.skippedMusic;
            boolean ok = !st.stopped && st.failedBatches == 0 && need > 0 && st.translated >= Math.ceil(need * 0.95);
            if (ok) {
                File out = new File(b.getString("out")), tmp = new File(out.getPath() + ".tmp");
                Files.write(tmp.toPath(), SubTranslate.toSrt(es).getBytes(StandardCharsets.UTF_8));
                if (!tmp.renameTo(out)) { out.delete(); ok = tmp.renameTo(out); }
            }
            res.putBoolean("ok", ok);
            res.putString("err", ok ? "" : st.stopped ? "interrompida" : "só " + st.translated + " de " + need + " falas traduzidas (" + st.failedBatches + " lotes falharam)");
            res.putLong("loadMs", loadMs);
            res.putLong("translateMs", st.ms);
            res.putInt("translated", st.translated);
            res.putInt("total", st.total);
            res.putInt("skipped", st.skippedMusic);
            res.putLong("peakKb", Math.max(0, NativeBergamot.peakRssKb()));
        } catch (Throwable t) {
            res.putBoolean("ok", false);
            res.putString("err", t.getClass().getSimpleName() + ": " + (t.getMessage() == null ? "" : t.getMessage()));
        } finally {
            if (eng instanceof NativeBergamot) { try { ((NativeBergamot) eng).close(); } catch (Throwable ignored) {} }
        }
        Message dm = Message.obtain(null, MSG_DONE);
        dm.setData(res);
        try { if (reply != null) reply.send(dm); } catch (Throwable ignored) {}
    }
}
