package io.github.gabrielxyz404.gabiflix.tv;


/**
 * A cópia da biblioteca da conta e a hora a que foi pedida: decide se a que existe ainda serve e junta os pedidos que chegam ao mesmo tempo num só
 * (quem chega enquanto outro pedido corre espera por esse e fica com o resultado dele). Separado da Conta para a prova na JVM.
 */
final class LibCache<T> {
    interface Loader<T> { T load() throws Exception; }

    /** "só a cópia que houver, por velha que seja" */
    static final long ANY = Long.MAX_VALUE;

    private volatile T value;
    private volatile long at;        // quando foi pedida; 0 = a cópia já não é de confiança (mudou algo localmente durante o pedido)
    private volatile int mut;        // alterações locais (gravar progresso, Mais Tarde...)
    private final Object lock = new Object();
    /** relógio em ms (interface própria: java.util.function.LongSupplier só existe a partir do Android 7) */
    interface Clock { long now(); }
    private final Clock clock;

    LibCache() { this(System::currentTimeMillis); }
    LibCache(Clock clock) { this.clock = clock; }

    /** a cópia que há (sem rede, sem esperar); null se ainda não houve */
    T peek() { return value; }

    /** põe uma cópia já pronta (testes) */
    void set(T v) { value = v; at = v == null ? 0 : clock.now(); }

    /** esquece a cópia (sair da conta, entrar noutra, "Atualizar") */
    void clear() { value = null; at = 0; }

    /** o que está na cópia foi alterado aqui: um pedido que estava a correr pode ter trazido o estado de antes, por isso a cópia que ele deixa não vale como "acabada de pedir" */
    void mutated() { mut++; }

    private boolean fresh(long maxAgeMs) {
        if (maxAgeMs == ANY) return true;
        long a = at;
        return maxAgeMs > 0 && a > 0 && clock.now() - a <= maxAgeMs;
    }

    /** a cópia, se tem no máximo {@code maxAgeMs}; senão pede-a (0 pede sempre) */
    T get(long maxAgeMs, Loader<T> loader) throws Exception {
        T have = value;
        if (have != null && fresh(maxAgeMs)) return have;
        synchronized (lock) {
            if (value != null && fresh(maxAgeMs)) return value;   // o pedido de quem estava à frente acabou entretanto
            final int mut0 = mut;
            T v = loader.load();
            value = v;
            at = mut == mut0 ? clock.now() : 0;
            return v;
        }
    }
}
