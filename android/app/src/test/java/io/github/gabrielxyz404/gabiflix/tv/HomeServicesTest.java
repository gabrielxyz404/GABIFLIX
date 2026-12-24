package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Serviços do Início por perfil: ordem, escondidos, serviços novos e valores guardados estragados. */
public class HomeServicesTest {
    private static final List<String> ALL = Arrays.asList("netflix", "disney", "prime");

    @Test public void semNadaGuardadoMostraTodosPelaOrdemDaApp() {
        assertEquals(ALL, HomeServices.parse(null, ALL).visible());
        assertEquals(ALL, HomeServices.parse("", ALL).visible());
    }

    @Test public void esconderMoverEVoltarALer() {
        HomeServices h = HomeServices.parse(null, ALL);
        assertTrue(h.toggle("disney"));
        assertTrue(h.move("prime", -1));
        assertTrue(h.move("prime", -1));
        assertEquals(Arrays.asList("prime", "netflix"), h.visible());
        assertEquals(h.visible(), HomeServices.parse(h.serialize(), ALL).visible());
    }

    @Test public void nasPontasNaoAnda() {
        HomeServices h = HomeServices.parse(null, ALL);
        assertFalse(h.move("netflix", -1));
        assertFalse(h.move("prime", 1));
        assertFalse(h.move("outro", 1));
    }

    @Test public void nuncaFicaSemServicos() {
        HomeServices h = HomeServices.parse(null, ALL);
        assertTrue(h.toggle("netflix"));
        assertTrue(h.toggle("disney"));
        assertFalse(h.toggle("prime"));
        assertEquals(Arrays.asList("prime"), h.visible());
        assertEquals(ALL, HomeServices.parse("|netflix,disney,prime", ALL).visible());
    }

    @Test public void servicoNovoApareceNoFimEDesconhecidoSai() {
        HomeServices h = HomeServices.parse("disney,antigo,disney,netflix|antigo", ALL);
        assertEquals(Arrays.asList("disney", "netflix", "prime"), h.visible());
    }
}
