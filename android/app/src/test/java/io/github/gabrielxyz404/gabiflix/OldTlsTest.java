package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.security.cert.X509Certificate;
import java.util.List;

import org.junit.Test;

/** As raízes ISRG que a app leva para o Android antigo são mesmo as da ISRG (impressão SHA-256 publicada) e ainda estão no prazo. */
public class OldTlsTest {
    @Test public void asDuasRaizesSaoAsDaIsrg() throws Exception {
        List<X509Certificate> r = OldTls.roots();
        assertEquals(2, r.size());
        assertEquals(OldTls.X1_SHA256, OldTls.sha256(r.get(0)));
        assertEquals(OldTls.X2_SHA256, OldTls.sha256(r.get(1)));
        for (X509Certificate c : r) {
            c.checkValidity();
            assertTrue(c.getSubjectX500Principal().getName().contains("Internet Security Research Group"));
            assertEquals(c.getSubjectX500Principal(), c.getIssuerX500Principal());   // autoassinadas: são raízes
        }
    }
}
