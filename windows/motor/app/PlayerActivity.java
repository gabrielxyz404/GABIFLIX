package io.github.gabrielxyz404.gabiflix;
/** o que as classes partilhadas pedem ao leitor do Android */
final class PlayerActivity {
    /** o processo só existe com o leitor aberto: a captura é do Motor */
    static volatile boolean visible = true;
    static byte[] httpGet(String u) throws java.io.IOException {
        byte[] pre = NextPrep.bytes(u);   // o episódio anterior já a descarregou
        return pre != null ? pre : HttpFetch.get(u, 8000, 12000, 15000);
    }
}
