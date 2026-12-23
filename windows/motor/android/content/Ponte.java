package android.content;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;

import java.io.*;
import java.util.*;

/**
 * Um «serviço» do Android noutro processo: a mesma JRE e o mesmo jar, com as mensagens pelo stdin/stdout. Largar a ligação mata-o e a memória volta toda;
 * se o motor acabar, o stdin dele fecha e ele acaba também (no Windows está ainda no mesmo «job object»).
 */
public final class Ponte {
    private static final Map<ServiceConnection, Process> LIGADOS = Collections.synchronizedMap(new IdentityHashMap<>());

    static boolean ligar(Class<?> servico, ServiceConnection c) {
        final Handler ui = new Handler(Looper.getMainLooper());
        final Process p;
        try {
            p = new ProcessBuilder(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java", "-Xms8m", "-Xmx96m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Dfile.encoding=UTF-8",
                    "-Djava.library.path=" + System.getProperty("java.library.path"), "-Dgf.bench=" + System.getProperty("gf.bench"), "-cp", System.getProperty("java.class.path"), Ponte.class.getName(), servico.getName())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) { return false; }
        LIGADOS.put(c, p);
        final DataOutputStream para = new DataOutputStream(new BufferedOutputStream(p.getOutputStream()));
        final Messenger[] resposta = {null};
        Thread t = new Thread(() -> {
            try (DataInputStream de = new DataInputStream(new BufferedInputStream(p.getInputStream()))) {
                while (true) { Message m = Message.ler(de); Messenger r = resposta[0]; if (r != null) r.send(m); }
            } catch (IOException fim) { }
            ui.post(() -> { if (LIGADOS.remove(c) != null) c.onServiceDisconnected(new ComponentName()); });
        }, "motor-ponte");
        t.setDaemon(true);
        t.start();
        ui.post(() -> c.onServiceConnected(new ComponentName(), m -> { if (m.replyTo != null) resposta[0] = m.replyTo; m.escrever(para); }));
        return true;
    }

    static void largar(ServiceConnection c) { Process p = LIGADOS.remove(c); if (p != null) p.destroyForcibly(); }

    /** o processo do serviço */
    public static void main(String[] a) throws Exception {
        final DataOutputStream para = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out)));
        System.setOut(System.err);   // nada mais escreve no cano
        final Messenger eco = new Messenger((android.os.IBinder) m -> m.escrever(para));
        final Messenger s = new Messenger(((android.app.Service) Class.forName(a[0]).getDeclaredConstructor().newInstance()).onBind(null));
        try (DataInputStream de = new DataInputStream(new BufferedInputStream(System.in))) {
            while (true) { Message m = Message.ler(de); m.replyTo = eco; s.send(m); }
        } catch (IOException fim) { }
        Runtime.getRuntime().halt(0);
    }
}
