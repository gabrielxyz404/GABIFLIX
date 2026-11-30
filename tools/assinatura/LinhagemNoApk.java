import com.android.apksig.ApkVerifier;
import java.io.File;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.List;

/**
 * Lê de DENTRO de um APK o certificado que o assina e a linhagem de rotação (APK Signature Scheme v3) e imprime as impressões SHA-256.
 * uso: java -cp <build-tools>/lib/apksigner.jar LinhagemNoApk.java <apk>
 * saída: "assinante=<sha256>" e "linhagem=<sha256>" (uma linha por certificado, do mais antigo para o atual); nada de segredos.
 */
public class LinhagemNoApk {
    static String sha(X509Certificate c) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(c.getEncoded())) s.append(String.format("%02x", b));
        return s.toString();
    }
    static Object chamar(Object o, String nome) {
        try { Method m = o.getClass().getMethod(nome); return m.invoke(o); } catch (Exception e) { return null; }
    }
    public static void main(String[] a) throws Exception {
        ApkVerifier.Result r = new ApkVerifier.Builder(new File(a[0])).setMinCheckedPlatformVersion(28).build().verify();
        System.out.println("verifica=" + r.isVerified() + " v1=" + r.isVerifiedUsingV1Scheme() + " v2=" + r.isVerifiedUsingV2Scheme() + " v3=" + r.isVerifiedUsingV3Scheme());
        for (X509Certificate c : r.getSignerCertificates()) System.out.println("assinante=" + sha(c));
        Object lin = chamar(r, "getSigningCertificateLineage");
        if (lin == null) for (Object s : r.getV3SchemeSigners()) { lin = chamar(s, "getSigningCertificateLineage"); if (lin != null) break; }
        if (lin == null) { System.out.println("linhagem=INDISPONIVEL"); return; }
        @SuppressWarnings("unchecked") List<X509Certificate> l = (List<X509Certificate>) chamar(lin, "getCertificatesInLineage");
        for (X509Certificate c : l) System.out.println("linhagem=" + sha(c));
    }
}
