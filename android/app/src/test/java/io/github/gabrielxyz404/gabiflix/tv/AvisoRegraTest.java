package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Quando se procura e quando se mostra o aviso de versão nova na TV. */
public class AvisoRegraTest {
    private static final long H = 3600_000L, AGORA = 1_000_000 * H;

    @Test public void procuraAoAbrirEDepoisDeMeiaHora() {
        long cada = AvisoRegra.DE_QUANTO_EM_QUANTO, min = 60_000L;
        assertTrue(AvisoRegra.procurar(0, AGORA, cada));
        assertFalse(AvisoRegra.procurar(AGORA - 29 * min, AGORA, cada));
        assertTrue(AvisoRegra.procurar(AGORA - 30 * min, AGORA, cada));
        assertTrue(AvisoRegra.procurar(AGORA + H, AGORA, cada));   // o relógio andou para trás
    }

    @Test public void soVersaoMaisNova() {
        assertTrue(AvisoRegra.mostrar(11, 10, 0, 0, AGORA));
        assertFalse(AvisoRegra.mostrar(10, 10, 0, 0, AGORA));
        assertFalse(AvisoRegra.mostrar(-1, 10, 0, 0, AGORA));
    }

    @Test public void maisTardeCalaUmDiaEUmaVersaoMaisNovaVoltaAAvisar() {
        long ate = AvisoRegra.adiar(AGORA);
        assertFalse(AvisoRegra.mostrar(11, 10, 11, ate, AGORA + 23 * H));
        assertTrue(AvisoRegra.mostrar(11, 10, 11, ate, AGORA + 24 * H));
        assertTrue(AvisoRegra.mostrar(12, 10, 11, ate, AGORA + H));
        assertTrue(AvisoRegra.mostrar(11, 10, 11, ate, AGORA - 100 * H));   // relógio trocado: não fica calado para sempre
    }
}
