package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.*;

import org.junit.Test;

/** v4 passo 3: R1 (banda), F1 (inútil continuar), E1 (erro do hash), X1 (política do caminho), N1 (planConfirm a partir de um ponto); os vetores correm também no Swift (V3Parity) */
public class Passo3Test {
    private static final long DUR = 5_400_000L;

    private static Result.Win win(long start, double delay, boolean confident) {
        Result.Win w = new Result.Win();
        w.startMs = start; w.centerMs = start + 45_000; w.delayMs = delay; w.confident = confident; w.speech = true; w.z = confident ? 9 : 2; w.ncc = 0.6;
        return w;
    }

    private static Result res(Result.Win... ws) {
        Result r = new Result();
        r.wins = ws;
        r.scale = 1.0;
        return r;
    }

    // ---------------------------------------------------------------- R1
    @Test public void bandaComQuatroJanelasConfiaveisEstreitasECobrindoOFilme() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result r = res(win(60_000, 3000, true), win(900_000, 3300, true), win(2_000_000, 3150, true), win(3_000_000, 3400, true));
        double[] b = AudioAligner.bandOf(r, DUR, P);
        assertNotNull(b);
        assertEquals(4, (int) b[3]);
        assertEquals(3225.0, b[1], 1e-9);   // mediana de 4: média das duas do meio
        assertEquals(400.0, b[2], 1e-9);
    }

    @Test public void bandaNaoVale() {
        AudioAligner.Params P = new AudioAligner.Params();
        // três janelas só
        assertNull(AudioAligner.bandOf(res(win(60_000, 3000, true), win(900_000, 3100, true), win(3_000_000, 3050, true)), DUR, P));
        // uma janela confiável fora da banda estraga tudo
        assertNull(AudioAligner.bandOf(res(win(60_000, 3000, true), win(900_000, 3100, true), win(2_000_000, 3050, true), win(3_000_000, 4500, true)), DUR, P));
        // as janelas não cobrem o filme (todas nos primeiros minutos)
        assertNull(AudioAligner.bandOf(res(win(60_000, 3000, true), win(150_000, 3100, true), win(300_000, 3050, true), win(450_000, 3020, true)), DUR, P));
        // sem nenhuma janela tardia
        assertNull(AudioAligner.bandOf(res(win(60_000, 3000, true), win(700_000, 3100, true), win(1_400_000, 3050, true), win(1_900_000, 3020, true)), DUR, P));
        // as janelas fracas não contam (nem para o mal nem para o bem)
        assertNull(AudioAligner.bandOf(res(win(60_000, 3000, true), win(900_000, 3100, true), win(2_000_000, 3050, false), win(3_000_000, 3020, false)), DUR, P));
        // exigindo mais janelas do que as que há
        P.bandMinWins = 99;
        assertNull(AudioAligner.bandOf(res(win(60_000, 3000, true), win(900_000, 3100, true), win(2_000_000, 3050, true), win(3_000_000, 3020, true)), DUR, P));
    }

    // ---------------------------------------------------------------- F1
    @Test public void inutilSemJanelaConfiavelESoRuido() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result r = res(win(60_000, 0, false), win(300_000, 0, false), win(900_000, 0, false), win(1_500_000, 0, false));
        r.z = 3;
        assertTrue(AudioAligner.futile(r, 4, P));
        assertFalse(AudioAligner.futile(r, 3, P));   // com menos de 4 janelas ouvidas ainda não
        r.z = 8;
        assertFalse(AudioAligner.futile(r, 4, P));   // há sinal: continua
        r.z = 3; r.accepted = true;
        assertFalse(AudioAligner.futile(r, 4, P));   // aceite: não há nada a desistir
    }

    @Test public void inutilComConfiaveisEspalhadasDeOutraVersao() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result r = res(win(60_000, 1000, true), win(900_000, 6000, true), win(2_000_000, -2000, true), win(3_000_000, 9000, true));
        r.z = 9;
        assertTrue(AudioAligner.futile(r, 4, P));
        r.scale = 1.04;   // com escala diferente de 1 pode ser um fps: não desiste
        assertFalse(AudioAligner.futile(r, 4, P));
        r.scale = 1.0;
        P.futileStop = false;
        assertFalse(AudioAligner.futile(r, 4, P));
    }

    // ---------------------------------------------------------------- E1
    @Test public void erroDoHashPorFicheiroCurto() {
        long T90 = 90 * 60_000L;
        assertFalse(SourceNotice.byHashError("início do arquivo curto (450000 bytes)", T90));   // acima de 64 KiB não é o erro de início curto
        assertTrue(SourceNotice.byHashError("início do arquivo curto (65535 bytes)", T90));
        assertFalse(SourceNotice.byHashError("início do arquivo curto (65536 bytes)", T90));
        assertTrue(SourceNotice.byHashError("início do arquivo curto (0 bytes)", T90));
        assertFalse(SourceNotice.byHashError("início do arquivo curto (abc bytes)", T90));
        assertFalse(SourceNotice.byHashError("início do arquivo curto (", T90));
        assertFalse(SourceNotice.byHashError("tempo esgotado", T90));
        assertFalse(SourceNotice.byHashError(null, T90));
        assertFalse(SourceNotice.byHashError("início do arquivo curto (100 bytes)", 10 * 60_000L));   // título curto: pode ser mesmo curto
    }

    // ---------------------------------------------------------------- X1
    @Test public void politicaDoCaminhoSoComReferenciaEmbutida() {
        assertFalse(PathPolicy.skipFarWindows(false, true, 0));    // a referência do hash tem ruído: nunca dispensa
        assertFalse(PathPolicy.skipFarWindows(false, false, 0));
        assertTrue(PathPolicy.skipFarWindows(true, false, 0));     // embutida e nenhuma PT validada por ela
        assertFalse(PathPolicy.skipFarWindows(true, false, 2));    // há PT validadas: a etapa 2 corre
        assertFalse(PathPolicy.skipFarWindows(true, true, 2));     // (a) está desligada
    }

    // ---------------------------------------------------------------- N1
    @Test public void planConfirmSoAPartirDeUmPonto() {
        Cue[] cues = new Cue[400];
        for (int i = 0; i < cues.length; i++) cues[i] = new Cue(30_000L + i * 12_000L, 30_000L + i * 12_000L + 2_500, 30, true);
        long[][] any = AudioSyncSession.planConfirm(cues, 1.0, 0, DUR, 1, 90_000, new long[]{60_000});
        assertEquals(1, any.length);
        long[][] late = AudioSyncSession.planConfirm(cues, 1.0, 0, DUR, 1, 90_000, new long[]{60_000}, DUR / 2 - 45_000);
        assertEquals(1, late.length);
        assertTrue(late[0][0] >= DUR / 2 - 45_000);
        long[][] none = AudioSyncSession.planConfirm(cues, 1.0, 0, DUR, 1, 90_000, new long[]{60_000}, DUR);   // não há lugar a partir do fim
        assertEquals(0, none.length);
    }
}
