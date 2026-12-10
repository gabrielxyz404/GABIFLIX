package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.IOException;

/**
 * Origem de bytes com leitura por intervalo (HTTP Range ou um ficheiro). Java puro: nada de Android, para correr tal e qual nos testes.
 * Tem de aguentar chamadas de várias threads ao mesmo tempo.
 */
public interface RangeSource {
    /** tamanho total em bytes */
    long length() throws IOException;

    /** lê [off, off+len); devolve menos bytes só no fim do ficheiro (nunca null) */
    byte[] read(long off, int len) throws IOException;

    /** o servidor não respeita Range (devolveu o ficheiro inteiro): este caminho não serve, quem chama usa o caminho antigo */
    final class NoRange extends IOException {
        public NoRange(String m) { super(m); }
    }

    /** contadores de bytes e de pedidos (o que o servidor mandou de facto) à volta de outra origem */
    final class Counting implements RangeSource {
        private final RangeSource in;
        private final java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();
        private final java.util.concurrent.atomic.AtomicLong reqs = new java.util.concurrent.atomic.AtomicLong();
        private volatile long maxReqs = Long.MAX_VALUE;

        public Counting(RangeSource in) { this.in = in; }

        public long bytes() { return bytes.get(); }
        public long requests() { return reqs.get(); }
        /** passado este número de pedidos, read() falha com {@link Budget} (o caminho antigo assume) */
        public void setMaxRequests(long m) { maxReqs = m; }

        @Override public long length() throws IOException { return in.length(); }

        @Override public byte[] read(long off, int len) throws IOException {
            if (reqs.incrementAndGet() > maxReqs) throw new Budget("pedidos a mais (" + maxReqs + ")");
            byte[] b = in.read(off, len);
            bytes.addAndGet(b.length);
            return b;
        }
    }

    /** o orçamento de pedidos acabou */
    final class Budget extends IOException {
        public Budget(String m) { super(m); }
    }
}
