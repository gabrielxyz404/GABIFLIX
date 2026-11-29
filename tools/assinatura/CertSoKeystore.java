import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

/**
 * Cria um keystore PKCS12 com o certificado PÚBLICO dado e uma chave privada descartável (que NÃO é a do certificado).
 * Serve só para o "apksigner rotate" gerar a linhagem sem precisar da chave privada nova: a linhagem leva o certificado novo e a assinatura da chave ANTIGA.
 * Nunca serve para assinar um APK (o apksigner sign recusaria/produziria um APK inválido).
 * uso: java CertSoKeystore.java cert.pem saida.p12 senha
 */
public class CertSoKeystore {
    public static void main(String[] a) throws Exception {
        Certificate c;
        try (FileInputStream in = new FileInputStream(a[0])) { c = CertificateFactory.getInstance("X.509").generateCertificate(in); }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        ks.setKeyEntry("gabiflix", g.generateKeyPair().getPrivate(), a[2].toCharArray(), new Certificate[]{c});
        try (FileOutputStream o = new FileOutputStream(a[1])) { ks.store(o, a[2].toCharArray()); }
    }
}
