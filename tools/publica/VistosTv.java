// Ponte da prova cruzada (provar_vistos.js): uma linha «op \t texto \t ids separados por vírgulas \t id» -> o que o EpisodeFlow.java da TV responde.
import io.github.gabrielxyz404.gabiflix.EpisodeFlow;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.List;

public class VistosTv {
    public static void main(String[] a) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        for (String l = in.readLine(); l != null; l = in.readLine()) {
            String[] c = l.split("\t", -1);
            List<String> ids = Arrays.asList(c[2].split(","));
            String texto = c[1].isEmpty() ? null : c[1];
            if (c[0].equals("marca")) {
                String r = EpisodeFlow.markWatched(texto, ids, c[3]);
                System.out.println(r == null ? "" : r);
            } else {
                StringBuilder b = new StringBuilder();
                java.util.Set<String> vistos = EpisodeFlow.watchedSet(texto, ids);
                for (String id : ids) if (vistos.contains(id)) b.append(b.length() > 0 ? "," : "").append(id);
                System.out.println(b);
            }
        }
    }
}
