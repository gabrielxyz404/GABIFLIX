package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.os.Build;
import android.view.Display;
import android.view.WindowManager;

import java.util.ArrayList;

/**
 * Telemóvel: pede ao sistema a taxa de atualização mais alta do ecrã (120 Hz, 90 Hz...).
 * Muitos telemóveis (Xiaomi, OnePlus, alguns Samsung) deixam as apps a 60 Hz quando a app não pede nada; pedir o modo certo põe a rolagem e as animações a 120 Hz.
 * Só mexe na janela da atividade que a chama (a página principal): o leitor (PlayerActivity) tem a sua própria janela e a sua própria cadência, e a TV nem chega aqui.
 * Escolha do modo: DisplayRate.highest (testada na JVM). À prova de falhas (qualquer erro = não faz nada) e barata: uma leitura da lista de modos, sem escutas nem temporizadores.
 */
final class PhoneRefreshRate {
    private PhoneRefreshRate() {}

    /** devolve o texto para o registo ("120 Hz pedidos (modo 3)", "já no máximo", "sem modos"...) */
    static String apply(Activity a) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return "Android < 6: sem modos de ecrã";
            Display d = a.getWindowManager().getDefaultDisplay();
            Display.Mode cur = d.getMode();
            Display.Mode[] sup = d.getSupportedModes();
            if (cur == null || sup == null || sup.length < 2) return "sem modos";
            ArrayList<DisplayRate.Mode> all = new ArrayList<>(sup.length);
            for (Display.Mode m : sup) if (m != null) all.add(rate(m));
            DisplayRate.Mode want = DisplayRate.highest(rate(cur), all);
            if (want == null) return "já no máximo (" + DisplayRate.hzText(cur.getRefreshRate()) + " Hz)";
            WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            lp.preferredDisplayModeId = want.id;
            a.getWindow().setAttributes(lp);
            return DisplayRate.hzText(want.hz) + " Hz pedidos (modo " + want.id + "), eram " + DisplayRate.hzText(cur.getRefreshRate()) + " Hz";
        } catch (Throwable t) {
            return "falhou: " + t;
        }
    }

    private static DisplayRate.Mode rate(Display.Mode m) {
        return new DisplayRate.Mode(m.getModeId(), m.getPhysicalWidth(), m.getPhysicalHeight(), m.getRefreshRate());
    }
}
