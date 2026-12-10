package io.github.gabrielxyz404.gabiflix.audiosync;
import java.util.*;
public class Dbg {
  public static void main(String[] a) throws Exception {
    Trocos.Params TP = new Trocos.Params();
    TrocosSynth.refSpec = new double[]{4_100_000, -15827, -8827};
    Cue[][] hold = new Cue[1][];
    java.util.ArrayList<Window> seen = new java.util.ArrayList<>();
    V5Flow.Out o = TrocosSynth.run(Integer.getInteger("s",3), 2_600_000, -15827, -18753, true, 0, 0, TP, hold);
    // refazer observacoes: janelas ouvidas nao estao expostas; reconstruir a partir do plano
    System.out.println("kind="+o.dec.kind+" win="+o.windows+" "+(o.trocos==null?"":o.trocos.best+" | "+o.trocos.why+" | "+o.trocos.blocks));
  }
}
