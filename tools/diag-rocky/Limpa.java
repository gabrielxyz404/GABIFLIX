package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** diagnóstico: passa um ficheiro de texto pelo ReportSanitizer (a mesma limpeza da app) */
final class Limpa {
    public static void main(String[] a) throws Exception {
        String s = new String(Files.readAllBytes(Paths.get(a[0])), StandardCharsets.UTF_8);
        Files.write(Paths.get(a[1]), ReportSanitizer.clean(s).getBytes(StandardCharsets.UTF_8));
    }
}
