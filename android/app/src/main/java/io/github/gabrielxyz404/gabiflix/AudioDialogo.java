package io.github.gabrielxyz404.gabiflix;

import android.content.Context;

/**
 * Flag do modo "diálogo" da captura de áudio para a sincronização das legendas (ver audiosync/DialogReduce): em vez do mono do libVLC, a captura traz o layout
 * nativo da faixa e a redução fica com o canal central (5.1) ou com o centro estéreo. DESLIGADO por omissão; quem decide ligar é o dono do app
 * (SharedPreferences "audiosync" chave "dialogo", ou o extra de teste gfAudioDialogo=true/false).
 */
final class AudioDialogo {
    private AudioDialogo() {}

    /** só nos testes (extra gfAudioDialogo): -1 = não definido, 0 = desligado, 1 = ligado */
    static volatile int testOverride = -1;

    static boolean enabled(Context c) {
        if (testOverride >= 0) return testOverride == 1;
        try { return c.getSharedPreferences("audiosync", Context.MODE_PRIVATE).getBoolean("dialogo", false); } catch (Throwable t) { return false; }
    }
}
