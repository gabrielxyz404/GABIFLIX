package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.util.regex.Pattern;
import org.junit.Test;

/** Ficheiros do botão "Descarregar resultados": .json e .txt (resumo + tabela) nunca levam endereços, chaves nem a authKey. */
public class SubTestDownloadTest {
    static final String RD_KEY = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ABCDEFGHIJKLMNOP";   // 52, como as do Real-Debrid
    static final String TB_KEY = "tb_0123456789abcdef0123456789abcdef";
    static final String AUTH = "Zq7Xk2";                                                   // authKey curta: só a troca literal a apanha
    static final String STREAM = "https://rd.example.com/d/ABC123/Filme.2020.1080p.mkv?token=curto&sig=xyz";
    static final String ADDON = "https://torrentio.strem.fun/realdebrid=" + RD_KEY + "|torbox=" + TB_KEY + "/manifest.json";

    /** padrões de fuga, independentes do limpador da app */
    static final Pattern[] LEAKS = {
        Pattern.compile("(?i)(https?|ftp)://"), Pattern.compile("(?i)\\b[a-z0-9-]+\\.(com|net|org|io|tv|me|xyz|app|fun)\\b"),
        Pattern.compile("[?&][A-Za-z0-9_.-]+="), Pattern.compile("(?i)(api[_-]?key|apikey|token|password|auth(key)?|real-?debrid|torbox)\\s*[=:]"),
        Pattern.compile("[A-Za-z0-9_-]{24,}"), Pattern.compile("(?i)manifest\\.json"), Pattern.compile("tb_[0-9a-f]{8}"), Pattern.compile("ABCDEFGH|Zq7Xk2|sig=|curto")
    };

    static SubTestEngine.State dirty() {
        SubTestEngine.State s = SubTestEngine.fresh(SubTestEngineTest.cfg(SubTestEngine.MODE_COMPLETE, 3, -1));
        for (int i = 0; i < 3; i++) {
            SubTestEngine.Row r = new SubTestEngine.Row();
            r.idx = i; r.imdb = "tt" + (1000 + i); r.type = i == 1 ? "series" : "movie"; r.videoId = i == 1 ? "tt1001:2:5" : "tt" + (1000 + i);
            r.name = i == 0 ? "Gigantes de Aço" : "Titulo " + STREAM; r.catalog = i == 2 ? ADDON : "netflix";
            r.light = i == 2 ? "falha" : "ok"; r.subOrigin = "hash"; r.fonte = "RD 1080p " + STREAM;
            r.lightMs = 1200; r.lightBytes = 250_000;
            r.audioDone = i != 2; r.audio = "OK"; r.offsetMs = -1500; r.estErrMs = 80; r.audioMs = 9000; r.audioBytes = 60L << 20; r.origem = "near_etapa1 " + STREAM;
            r.fail = i == 2 ? "Falhou em " + ADDON + " auth=" + AUTH : "";
            r.note = "veio de " + STREAM + " token=" + RD_KEY + " e " + TB_KEY + " authKey " + AUTH + " ?apikey=" + TB_KEY;
            s.rows.add(r);
        }
        return s;
    }

    @Test public void jsonAndTxtNeverLeakUrlsKeysOrAuth() {
        SubTestEngine.State s = dirty();
        String j = SubTestReport.scrub(SubTestReport.json(s), AUTH), t = SubTestReport.scrub(SubTestReport.txt(s), AUTH);
        for (Pattern p : LEAKS) {
            assertFalse("json: " + p + "\n" + j, p.matcher(j).find());
            assertFalse("txt: " + p + "\n" + t, p.matcher(t).find());
        }
        assertFalse(SubTestReport.hasSecrets(j));
        assertFalse(SubTestReport.hasSecrets(t));
    }

    @Test public void cleanRemovesQueryStringsAndTokens() {
        for (String in : new String[]{STREAM, ADDON, "x ?a=b&c=d y", "rd=" + RD_KEY, "torbox: " + TB_KEY, "host.fun/abc/def"}) {
            String c = SubTestReport.clean(in);
            for (Pattern p : LEAKS) assertFalse(in + " -> " + c + " " + p, p.matcher(c).find());
        }
        assertEquals("Gigantes de Aço", SubTestReport.clean("Gigantes de Aço"));
    }

    @Test public void txtHasSummaryAndPerTitleTable() {
        String t = SubTestReport.txt(dirty());
        assertTrue(t.contains("TESTE DE LEGENDAS"));
        assertTrue(t.contains("TABELA POR TÍTULO"));
        for (String col : new String[]{"Nome", "Tipo", "Catálogo", "Leve", "Legenda", "Áudio", "Desloc.", "Erro est.", "Tempo", "Bytes", "Falha/nota"}) assertTrue(col, t.contains(col));
        assertTrue(t.contains("Gigantes de Aço"));
        assertTrue(t.contains("série"));
        assertTrue(t.contains("-1500 ms"));
        assertTrue(t.contains("80 ms"));
        assertEquals(5, t.substring(t.indexOf("TABELA POR TÍTULO"), t.indexOf("LISTA DE TÍTULOS SORTEADOS")).trim().split("\n").length);   // título + cabeçalho + 3 linhas
    }

    @Test public void fileNamesUseTimestampAndTwoExtensions() {
        long t = java.time.LocalDateTime.of(2026, 12, 6, 21, 5).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals("gabiflix-teste-legendas-20261206-2105.json", SubTestReport.fileName(t, "json"));
        assertEquals("gabiflix-teste-legendas-20261206-2105.txt", SubTestReport.fileName(t, "txt"));
    }

    @Test public void secondDownloadInTheSameMinuteGetsASuffixedName() {
        assertEquals("a-20261207-1805.txt", SubTestDownload.withSuffix("a-20261207-1805.txt", 1));
        assertEquals("a-20261207-1805-2.txt", SubTestDownload.withSuffix("a-20261207-1805.txt", 2));
        assertEquals("a-20261207-1805-3.json", SubTestDownload.withSuffix("a-20261207-1805.json", 3));
    }
}
