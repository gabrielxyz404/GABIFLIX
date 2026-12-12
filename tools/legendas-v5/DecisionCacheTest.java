package io.github.gabrielxyz404.gabiflix.audiosync;

/** Prova da cache de decisões por ficheiro (as linhas têm de ser iguais às do Swift: expected-deccache.txt). Uso: DecisionCacheTest */
public final class DecisionCacheTest {
    static String ent(DecisionCache.Entry e) { return e == null ? "null" : "st=" + e.state + " scale=" + e.scale + " off=" + e.offsetMs + " at=" + e.atMs; }

    public static void main(String[] a) {
        StringBuilder o = new StringBuilder();
        DecisionCache c = new DecisionCache(7);
        String k1 = DecisionCache.fileKey("ABC123def", 0, 0), k2 = DecisionCache.fileKey("", 1234567890123L, 0xBEEF12L);
        o.append("keys ").append(k1).append(' ').append(k2).append('\n');
        o.append("put apply ").append(c.put(k1, "s1", Arbiter.APPLY, false, 1.04271, 1250.5, 1000)).append('\n');
        o.append("put already ").append(c.put(k1, "s2", Arbiter.ALREADY_ALIGNED, false, 1.0, 0.0, 2000)).append('\n');
        o.append("put needmore ").append(c.put(k1, "s3", Arbiter.NEED_MORE, false, 1.0, 5.0, 3000)).append('\n');
        o.append("put reject ").append(c.put(k1, "s4", Arbiter.REJECT, false, 1.0, 5.0, 3000)).append('\n');
        o.append("put mismatch ").append(c.put(k1, "s5", Arbiter.SEGMENT_MISMATCH, false, 1.0, 5.0, 3000)).append('\n');
        o.append("put pieces ").append(c.put(k1, "s6", Arbiter.APPLY, true, 1.0, 5.0, 3000)).append('\n');
        o.append("put sizekey ").append(c.put(k2, "s1", Arbiter.APPLY, false, 0.95904, -3200.0, 4000)).append('\n');
        o.append("size ").append(c.size()).append('\n');
        o.append("get1 ").append(ent(c.get(k1, "s1"))).append('\n');
        o.append("get2 ").append(ent(c.get(k1, "s2"))).append('\n');
        o.append("get3 ").append(ent(c.get(k1, "s3"))).append('\n');
        o.append("get4 ").append(ent(c.get(k2, "s1"))).append('\n');
        o.append("get5 ").append(ent(c.get(k2, "s9"))).append('\n');
        String txt = c.serialize();
        o.append("serialize ").append(txt.split("\n").length).append(" linhas\n").append(txt);
        DecisionCache same = DecisionCache.parse(txt, 7), other = DecisionCache.parse(txt, 8);
        o.append("parse v7 ").append(same.size()).append(" v8 ").append(other.size()).append('\n');
        o.append("parse get ").append(ent(same.get(k1, "s1"))).append('\n');
        o.append("parse lixo ").append(DecisionCache.parse("7|x|y\t9\t1\t1\t1\nlixo\n7|x|z\t0\tnan?\t1\t1\n", 7).size()).append('\n');
        // sobrescrever a mesma chave nao duplica; o limite expulsa os mais antigos
        DecisionCache d = new DecisionCache(1);
        for (int i = 0; i < 205; i++) d.put("hf", "s" + i, Arbiter.APPLY, false, 1.0, i, 100L + i);
        o.append("lru size ").append(d.size()).append(" s0 ").append(ent(d.get("hf", "s0"))).append(" s4 ").append(ent(d.get("hf", "s4"))).append(" s5 ").append(ent(d.get("hf", "s5"))).append('\n');
        d.put("hf", "s5", Arbiter.APPLY, false, 1.0, 999.0, 9999);
        o.append("lru size ").append(d.size()).append(" s5 ").append(ent(d.get("hf", "s5"))).append('\n');
        System.out.print(o);
    }
}
