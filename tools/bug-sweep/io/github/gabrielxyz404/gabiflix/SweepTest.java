package io.github.gabrielxyz404.gabiflix;

import io.github.gabrielxyz404.gabiflix.audiosync.Cue;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Testes na JVM (sem emulador) do que o app faz com o TEXTO das legendas: SubtitleOverlay.parse/at/clean (o que aparece na tela)
 * e SubtitleText (bytes -> texto: BOM, CP1252/ISO-8859-1, UTF-16, ASS, zip/gzip).
 * Sai com código 1 se algum caso falhar. Cada caso é um bug real encontrado na varredura (ver o nome).
 */
public class SweepTest {
    static int fails = 0, runs = 0;

    static void eq(String name, Object want, Object got) {
        runs++;
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) { fails++; System.out.println("FALHOU  " + name + "\n   esperado: " + show(want) + "\n   obtido:   " + show(got)); }
        else System.out.println("ok      " + name);
    }

    static String show(Object o) { return o == null ? "null" : "\"" + String.valueOf(o).replace("\n", "\\n") + "\""; }

    static String cuesString(Cue[] cs) {
        StringBuilder sb = new StringBuilder();
        for (Cue c : cs) sb.append(c.startMs).append(' ').append(c.endMs).append(' ').append(c.chars).append(' ').append(c.speech ? 1 : 0).append('\n');
        return sb.toString();
    }

    static String readFile(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    static byte[] b(String s, String cs) { try { return s.getBytes(cs); } catch (Exception e) { throw new RuntimeException(e); } }

    static byte[] cat(byte[] x, byte[] y) { byte[] r = new byte[x.length + y.length]; System.arraycopy(x, 0, r, 0, x.length); System.arraycopy(y, 0, r, x.length, y.length); return r; }

    static void noite(String name, byte[] bytes, String acentos) {
        String t = SubtitleText.decode(bytes);
        SubtitleOverlay o = SubtitleOverlay.parse(t == null ? "" : t);
        String got = t == null ? "(nil)" : String.valueOf(o.at(2000));
        eq("noite " + name + ": acentos intactos", acentos, got);
        eq("noite " + name + ": sem mojibake nem U+FFFD", false, got.contains("Ã") || got.contains("\uFFFD") || got.contains("â€"));
        eq("noite " + name + ": 2 falas", 2, o.size());
    }

    static String assDe(String header, String fmt, String pre) {
        StringBuilder a = new StringBuilder(header + "\n[Events]\nFormat: " + fmt + "\n");
        for (int i = 0; i < 6; i++) a.append("Dialogue: ").append(pre).append("0:00:").append(String.format("%02d", i * 3 + 1)).append(".50,0:00:").append(String.format("%02d", i * 3 + 3)).append(".00,Default,,0,0,0,,{\\an8}{\\i1}Ação ").append(i).append(", você não vê?{\\i0}\\Nsegunda linha, até já\n");
        return a.toString();
    }

    public static void main(String[] a) throws Exception {
        // ---------- SubtitleOverlay.parse ----------
        String srt = "1\n00:00:01,000 --> 00:00:03,000\nOlá, mundo\n\n2\n00:00:04,000 --> 00:00:06,000\n<i>Tudo bem?</i>\n";
        SubtitleOverlay o = SubtitleOverlay.parse(srt);
        eq("srt: 2 falas", 2, o.size());
        eq("srt: texto aos 2 s", "Olá, mundo", o.at(2000));
        eq("srt: tag <i> tirada", "Tudo bem?", o.at(5000));
        eq("srt: entre falas nada", null, o.at(3500));

        // BOM + CRLF
        SubtitleOverlay bom = SubtitleOverlay.parse("﻿" + srt.replace("\n", "\r\n"));
        eq("srt: BOM + CRLF", "Olá, mundo", bom.at(2000));

        // BUG overlay-indice: SRT sem linha em branco entre as falas -> o número da fala seguinte vazava para o fim da fala anterior
        String noBlank = "1\n00:00:01,000 --> 00:00:03,000\nPrimeira\n2\n00:00:04,000 --> 00:00:06,000\nSegunda\n3\n00:00:07,000 --> 00:00:09,000\nTerceira\n";
        SubtitleOverlay nb = SubtitleOverlay.parse(noBlank);
        eq("sem linhas em branco: 3 falas", 3, nb.size());
        eq("sem linhas em branco: fala 1 sem o indice '2'", "Primeira", nb.at(2000));
        eq("sem linhas em branco: fala 2 sem o indice '3'", "Segunda", nb.at(5000));
        eq("sem linhas em branco: ultima fala", "Terceira", nb.at(8000));
        // um numero de verdade no fim da fala (ano, placar) NAO pode sumir quando a fala tem so uma linha
        eq("fala so com numero fica", "1984", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\n1984\n\n").at(2000));
        // fala de duas linhas cuja ultima linha e um numero, seguida de linha em branco (normal): fica
        eq("ultima linha numerica com linha em branco depois fica", "Ano:\n1984", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\nAno:\n1984\n\n2\n00:00:05,000 --> 00:00:06,000\nx\n").at(2000));

        // tags HTML e ASS
        eq("tag <font>", "Vermelho", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\n<font color=\"#ff0000\">Vermelho</font>\n").at(2000));
        eq("ASS {\\an8}", "No topo", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\n{\\an8}No topo\n").at(2000));
        eq("entidade &amp;", "Tom & Jerry", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\nTom &amp; Jerry\n").at(2000));
        // BUG overlay-entidades: &quot; e &#39; apareciam literais
        eq("entidade &quot;", "Disse \"oi\"", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\nDisse &quot;oi&quot;\n").at(2000));
        eq("entidade &#39;", "d'água", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\nd&#39;água\n").at(2000));
        eq("&amp;lt; nao decodifica duas vezes", "a &lt; b", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\na &amp;lt; b\n").at(2000));
        eq("menor-que solto fica", "2 < 3", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\n2 < 3\n").at(2000));

        // VTT
        String vtt = "WEBVTT\nKind: captions\n\nNOTE isto e um comentario\n\nintro\n00:01.000 --> 00:03.000 align:start position:10%\nOlá VTT\n\n00:04.000 --> 00:06.000\n<v Ana>Fala da Ana</v>\n";
        SubtitleOverlay v = SubtitleOverlay.parse(vtt);
        eq("vtt: 2 falas", 2, v.size());
        eq("vtt: configuracoes depois do tempo", "Olá VTT", v.at(2000));
        eq("vtt: <v Ana> tirada", "Fala da Ana", v.at(5000));
        // BUG overlay-vtt-tempo-interno: marcas de tempo <00:00:01.500> dentro da fala apareciam como texto
        eq("vtt: marca de tempo interna", "um dois", SubtitleOverlay.parse("WEBVTT\n\n00:01.000 --> 00:03.000\num <00:01.500>dois\n").at(2000));

        // sobrepostas e fora de ordem
        String ov = "1\n00:00:05,000 --> 00:00:08,000\nB\n\n2\n00:00:01,000 --> 00:00:06,000\nA\n";
        SubtitleOverlay oo = SubtitleOverlay.parse(ov);
        // sobreposição curta (<2 s): a fala nova substitui a anterior
        eq("sobrepostas curta: B substitui A", "B", oo.at(5500));
        SubtitleOverlay ol = SubtitleOverlay.parse("1\n00:00:05,000 --> 00:00:08,000\nB\n\n2\n00:00:01,000 --> 00:00:10,000\nA\n");
        eq("sobrepostas longa: ordenadas, A depois B", "A\nB", ol.at(6000));
        eq("sobrepostas: so A", "A", oo.at(2000));
        eq("sobrepostas: so B", "B", oo.at(7000));
        // tempos estranhos
        eq("tempo com ponto no SRT", "ponto", SubtitleOverlay.parse("1\n00:00:01.000 --> 00:00:03.000\nponto\n").at(2000));
        eq("fim antes do inicio vira 2 s", "x", SubtitleOverlay.parse("1\n00:00:05,000 --> 00:00:01,000\nx\n").at(6000));
        eq("entrada vazia", 0, SubtitleOverlay.parse("").size());
        eq("entrada null", 0, SubtitleOverlay.parse(null).size());
        eq("lixo", 0, SubtitleOverlay.parse("<html><body>Not found</body></html>").size());

        // ---------- SubtitleText ----------
        String pt = "1\n00:00:01,000 --> 00:00:03,000\nNão sei o que você está fazendo aqui, é muito tarde.\n\n2\n00:00:04,000 --> 00:00:06,000\nEstou aqui porque tudo isso é meu, já até vi.\n";
        eq("utf8", pt.replace("\n", "\n"), SubtitleText.decode(b(pt, "UTF-8")));
        eq("utf8 com BOM", pt, SubtitleText.decode(b("﻿" + pt, "UTF-8")));
        eq("cp1252", pt, SubtitleText.decode(b(pt, "windows-1252")));
        eq("iso-8859-1", pt, SubtitleText.decode(b(pt, "ISO-8859-1")));
        eq("utf16le com BOM", pt, SubtitleText.decode(b("﻿" + pt, "UTF-16LE")));
        eq("utf16be com BOM", pt, SubtitleText.decode(b("﻿" + pt, "UTF-16BE")));
        eq("utf16le sem BOM", pt, SubtitleText.decode(b(pt, "UTF-16LE")));
        eq("crlf", pt, SubtitleText.decode(b(pt.replace("\n", "\r\n"), "UTF-8")));
        eq("cr antigo (Mac)", pt, SubtitleText.decode(b(pt.replace("\n", "\r"), "UTF-8")));
        // mojibake (UTF-8 lido como cp1252 e salvo de novo em UTF-8)
        String moji = new String(pt.getBytes(StandardCharsets.UTF_8), "windows-1252");
        eq("mojibake desfeito", pt, SubtitleText.decode(b(moji, "UTF-8")));
        // pagina de erro HTML
        eq("html nao e legenda", null, SubtitleText.decode(b("<html><body><h1>404 Not Found</h1><p>nada aqui por favor</p></body></html>", "UTF-8")));
        // tempos em centesimos e sem fracao
        String odd = "1\n00:00:01,5 --> 00:00:03,25\nUm\n\n2\n0:00:05 --> 0:00:06\nDois\n";
        String n = SubtitleText.normalize(odd);
        eq("tempo com 1 digito de fracao", true, n.contains("00:00:01,500 --> 00:00:03,250"));
        eq("tempo sem fracao e sem zero a esquerda", true, n.contains("00:00:05,000 --> 00:00:06,000"));
        // ultima linha sem \n
        eq("normalize preserva texto final", true, SubtitleText.normalize("1\n00:00:01,5 --> 00:00:03,0\nFim").endsWith("Fim"));
        // ASS
        StringBuilder ass = new StringBuilder("[Script Info]\nTitle: x\n\n[V4+ Styles]\nFormat: Name\nStyle: Default\n\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");
        for (int i = 0; i < 6; i++) ass.append("Dialogue: 0,0:00:").append(String.format("%02d", i * 2)).append(".50,0:00:").append(String.format("%02d", i * 2 + 1)).append(".50,Default,,0,0,0,,{\\an8}Linha ").append(i).append(", com vírgula\\Nsegunda\n");
        String asrt = SubtitleText.decode(b(ass.toString(), "UTF-8"));
        eq("ass vira srt", true, asrt != null && asrt.contains("00:00:00,500 --> 00:00:01,500"));
        SubtitleOverlay ao = SubtitleOverlay.parse(asrt);
        eq("ass: texto com virgula e \\N", "Linha 0, com vírgula\nsegunda", ao.at(1000));
        // BUG ass-desenho: comandos de desenho vetorial {\p1}...{\p0} apareciam como texto
        StringBuilder ass2 = new StringBuilder(ass);
        ass2.append("Dialogue: 0,0:00:20.00,0:00:22.00,Default,,0,0,0,,{\\p1}m 0 0 l 100 0 100 100 0 100{\\p0}\n");
        String asrt2 = SubtitleText.decode(b(ass2.toString(), "UTF-8"));
        eq("ass: desenho vetorial nao vira fala", null, SubtitleOverlay.parse(asrt2).at(21000));
        // zip
        java.io.ByteArrayOutputStream zo = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(zo)) {
            z.putNextEntry(new java.util.zip.ZipEntry("leia-me.txt")); z.write("oi".getBytes()); z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("filme.srt")); z.write(b(pt, "windows-1252")); z.closeEntry();
        }
        eq("zip com leia-me antes da legenda", pt, SubtitleText.decode(zo.toByteArray()));
        java.io.ByteArrayOutputStream go = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream g = new java.util.zip.GZIPOutputStream(go)) { g.write(b(pt, "UTF-8")); }
        eq("gzip", pt, SubtitleText.decode(go.toByteArray()));
        // idioma
        eq("portugues reconhecido", true, SubtitleText.looksPortuguese(pt));
        eq("ingles recusado", false, SubtitleText.looksPortuguese("1\n00:00:01,000 --> 00:00:03,000\nYou are not what I thought, and this is what you have been told.\n"));
        eq("lastCueEnd", 6000L, SubtitleText.lastCueEnd(pt));

        // ---------- parser: bugs da bancada de 300 títulos (uma fixture por bug em tools/bug-sweep/fixtures; o Swift lê as mesmas e tem que dar igual) ----------
        // NOME.in = bytes da legenda; NOME.fps (opcional) = fps do vídeo; NOME.out = texto que o app tem que produzir; NOME.cues = falas que Cue.parseSrt tem que ler
        File fx = new File("tools/bug-sweep/fixtures");
        String[] names = fx.list((d, fn) -> fn.endsWith(".in"));
        java.util.Arrays.sort(names);
        eq("fixtures: pelo menos 17", true, names.length >= 17);
        for (String nm : names) {
            String base = nm.substring(0, nm.length() - 3);
            File fpsF = new File(fx, base + ".fps");
            double vf = fpsF.exists() ? Double.parseDouble(readFile(fpsF).trim()) : 0;
            String got = SubtitleText.decode(Files.readAllBytes(new File(fx, nm).toPath()), vf);
            eq("fixture " + base + ": texto", readFile(new File(fx, base + ".out")), got == null ? "(null)" : got);
            eq("fixture " + base + ": falas", readFile(new File(fx, base + ".cues")), cuesString(got == null ? new Cue[0] : Cue.parseSrt(got)));
        }
        // MicroDVD: o fps do vídeo só vale sem cabeçalho; sem nenhum dos dois é 23.976; com menos de 3 falas não é legenda
        byte[] mdvd = b("{50}{100}Um\n{100}{150}Dois\n{250}{300}Três\n", "UTF-8");
        eq("microdvd: fps do video 25", true, SubtitleText.decode(mdvd, 25).contains("00:00:02,000 --> 00:00:04,000"));
        eq("microdvd: fps 0 = 23.976", true, SubtitleText.decode(mdvd, 0).contains("00:00:02,085 --> 00:00:04,171"));
        eq("microdvd: fps absurdo = 23.976", true, SubtitleText.decode(mdvd, 1000).contains("00:00:02,085 --> 00:00:04,171"));
        eq("microdvd: so 2 falas nao e legenda", null, SubtitleText.decode(b("{50}{100}Um da lista de compras\n{100}{150}Dois da lista de compras\n", "UTF-8"), 25));
        // mojibake: um "Ã©" solto num texto certo cheio de acentos não é mexido; um texto todo mojibake é; duas camadas também
        String certo = "Não sei o que você está fazendo aqui, é muito tarde. Estou aqui porque tudo isso é meu, já até vi a ação. Coração, são, irmã, também, música.";
        eq("mojibake: texto certo com um Ã© solto fica", true, SubtitleText.fixMojibake(certo + " fiancÃ©e").equals(certo + " fiancÃ©e"));
        eq("mojibake: duas camadas", certo, SubtitleText.fixMojibake(new String(new String(certo.getBytes(StandardCharsets.UTF_8), "windows-1252").getBytes(StandardCharsets.UTF_8), "windows-1252")));
        eq("mojibake: um byte de controle (ISO-8859-1) volta exato", "ÍNDIA e POLÍCIA e Ïris e ÁGUA e mãe e ação", SubtitleText.fixMojibake("Ã\u008dNDIA e POLÃ\u008dCIA e Ã\u008fris e Ã\u0081GUA e mÃ£e e aÃ§Ã£o"));
        // codificação: o resultado limpo de um VTT ou de um MicroDVD passa de novo pelo app sem mudar
        String yt = SubtitleText.decode(Files.readAllBytes(new File(fx, "vtt-rolling-youtube.in").toPath()));
        eq("vtt limpo e idempotente", yt, SubtitleText.normalize(yt));
        eq("rolling caption: 3 falas e nenhuma tag de tempo", true, Cue.parseSrt(yt).length == 3 && !yt.contains("<0"));

        // ---------- noite do filme novo (portado de noite-legendas, tools/bug-sweep/mac/main.swift): codificações e formatos que as legendas PT/BR trazem na prática ----------
        final String acentos = "Ação, emoção e coração: à noite, até às seis. Você não é tão ágil, tênis, órgão, útil, pingüim, ÁGUA, ÊXITO, ÍNDIA, ÓTIMO, ÚLTIMO, ÇA, Ñ, ª e º. “Aspas” e ‘aspas’ — travessão… ok.";
        final String base2 = "1\n00:00:01,000 --> 00:00:04,000\n" + acentos + "\n\n2\n00:00:05,000 --> 00:00:08,000\nSegunda fala longa o suficiente, não é? Estou aqui, você também.\n";
        String[][] encs = {{"utf8", "UTF-8"}, {"cp1252", "windows-1252"}};
        for (String[] e : encs) noite(e[0], b(base2, e[1]), acentos);
        noite("utf8 com BOM", cat(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, b(base2, "UTF-8")), acentos);
        noite("utf8 CRLF", b(base2.replace("\n", "\r\n"), "UTF-8"), acentos);
        noite("utf8 CR antigo", b(base2.replace("\n", "\r"), "UTF-8"), acentos);
        noite("utf16le BOM", cat(new byte[]{(byte) 0xFF, (byte) 0xFE}, b(base2, "UTF-16LE")), acentos);
        noite("utf16be BOM", cat(new byte[]{(byte) 0xFE, (byte) 0xFF}, b(base2, "UTF-16BE")), acentos);
        noite("utf16le sem BOM", b(base2, "UTF-16LE"), acentos);
        noite("utf16be sem BOM", b(base2, "UTF-16BE"), acentos);
        final String acentosL1 = "Ação, emoção e coração: à noite, até às seis. Você não é tão ágil, tênis, órgão, útil, ÁGUA, ÊXITO, ÍNDIA, ÓTIMO, ÚLTIMO, ÇA, Ñ, ª e º. ok.";
        String l1 = SubtitleText.decode(b("1\n00:00:01,000 --> 00:00:04,000\n" + acentosL1 + "\n\n2\n00:00:05,000 --> 00:00:08,000\nSegunda fala longa o suficiente, não é? Estou aqui, você também.\n", "ISO-8859-1"));
        eq("noite iso-8859-1: acentos intactos", acentosL1, l1 == null ? "(nil)" : SubtitleOverlay.parse(l1).at(2000));
        eq("tempo com ponto e 1 casa", "ponto", SubtitleOverlay.parse("1\n00:00:01.5 --> 00:00:03.0\nponto\n").at(2000));
        eq("sem linha em branco + CRLF", "Dois", SubtitleOverlay.parse("1\r\n00:00:01,000 --> 00:00:03,000\r\nUm\r\n2\r\n00:00:04,000 --> 00:00:06,000\r\nDois\r\n").at(5000));
        eq("{\\an8} e {\\i1} em SRT", "Em cima em itálico", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\n{\\an8}Em cima {\\i1}em itálico{\\i0}\n").at(2000));
        eq("<i> <b> <u> <font>", "tudo junto", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\n<i><b>tudo</b></i> <u>junto</u><font color=\"red\"></font>\n").at(2000));
        eq("VTT com id de fala e horas", "Com id", SubtitleOverlay.parse("WEBVTT\n\nfala-1\n01:00:01.000 --> 01:00:03.000\nCom id\n").at(3601500));
        eq("VTT sem horas, ponto", "Curto", SubtitleOverlay.parse("WEBVTT\n\n00:01.000 --> 00:03.000\nCurto\n").at(2000));
        String assV4p = assDe("[Script Info]\nScriptType: v4.00+\n\n[V4+ Styles]\nFormat: Name\nStyle: Default", "Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text", "0,");
        String ssaV4 = assDe("[Script Info]\nScriptType: v4.00\n\n[V4 Styles]\nFormat: Name\nStyle: Default", "Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text", "Marked=0,");
        String[][] fmts = {{"ass", assV4p}, {"ssa", ssaV4}};
        for (String[] f : fmts) {
            byte[][] bs = {b(f[1], "UTF-8"), b(f[1], "windows-1252"), cat(new byte[]{(byte) 0xFF, (byte) 0xFE}, b(f[1], "UTF-16LE"))};
            String[] bn = {"utf8", "cp1252", "utf16le"};
            for (int k = 0; k < 3; k++) {
                String t = SubtitleText.decode(bs[k]);
                eq("noite " + f[0] + " " + bn[k] + ": texto limpo", "Ação 0, você não vê?\nsegunda linha, até já", t == null ? "(nil)" : SubtitleOverlay.parse(t).at(2000));
            }
        }

        // ---------- auditoria do player (coordenação com o Mac) ----------
        StringBuilder lg = new StringBuilder("1\n00:00:01,000 --> 00:02:00,000\nCANÇÃO LONGA\n\n");
        for (int i = 0; i < 12; i++) lg.append(i + 2).append("\n00:00:").append(String.format("%02d", 5 + i * 4)).append(",000 --> 00:00:").append(String.format("%02d", 7 + i * 4)).append(",000\nCurta ").append(i).append("\n\n");
        SubtitleOverlay lo = SubtitleOverlay.parse(lg.toString());
        eq("fala longa continua depois de 12 curtas", true, lo.at(55000).contains("CANÇÃO LONGA"));
        eq("fala longa + curta ativa", "CANÇÃO LONGA\nCurta 11", lo.at(50000));
        eq("duplicadas idênticas uma vez só", "Oi", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\nOi\n\n2\n00:00:01,000 --> 00:00:03,000\nOi\n").at(2000));
        eq("{ sem } fica como texto", "a { b", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\na { b\n").at(2000));
        eq("{\\an8} fechado continua tirado", "x", SubtitleOverlay.parse("1\n00:00:01,000 --> 00:00:03,000\n{\\an8}x\n").at(2000));

        System.out.println("\n" + (runs - fails) + "/" + runs + " casos ok");
        if (fails > 0) { System.out.println(fails + " FALHARAM"); System.exit(1); }
    }
}
