package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;

import android.view.KeyEvent;

import org.junit.Test;

/** Para que cartão vai cada seta numa grade de 7 colunas com 24 títulos (última linha com 3). */
public class GradeSetasTest {
    private static int t(int pos, int k) { return PosterAdapter.gridTarget(pos, 24, 7, k); }

    @Test public void setas() {
        assertEquals(1, t(0, KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(6, t(6, KeyEvent.KEYCODE_DPAD_RIGHT));     // fim da linha: não salta para a seguinte
        assertEquals(23, t(23, KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(7, t(7, KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(-1, t(3, KeyEvent.KEYCODE_DPAD_UP));       // sai por cima
        assertEquals(3, t(10, KeyEvent.KEYCODE_DPAD_UP));
        assertEquals(17, t(10, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(23, t(18, KeyEvent.KEYCODE_DPAD_DOWN));    // coluna sem cartão na última linha: o último
        assertEquals(22, t(22, KeyEvent.KEYCODE_DPAD_DOWN));    // já na última linha: fica
    }
}
