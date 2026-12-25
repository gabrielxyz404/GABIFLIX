package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** A transferência do APK contra um servidor de mentira: certa, já transferida, cortada, ficheiro errado, cancelada e sem rede. */
public class UpdateFileTest {
    @Rule public TemporaryFolder pasta = new TemporaryFolder();

    private static final byte[] CORPO = new byte[300_000];
    static { for (int i = 0; i < CORPO.length; i++) CORPO[i] = (byte) i; }

    /** responde a cada pedido com «anunciado» bytes no cabeçalho e manda só «enviados» */
    private static final class Servidor implements AutoCloseable {
        final ServerSocket s = new ServerSocket(0);
        final AtomicInteger pedidos = new AtomicInteger();
        Servidor(int anunciado, int enviados) throws IOException {
            Thread t = new Thread(() -> {
                while (true) try (Socket c = s.accept()) {
                    pedidos.incrementAndGet();
                    c.getInputStream().read(new byte[4096]);
                    OutputStream o = c.getOutputStream();
                    o.write(("HTTP/1.1 200 OK\r\nContent-Length: " + anunciado + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
                    o.write(CORPO, 0, enviados);
                    o.flush();
                } catch (IOException e) { if (s.isClosed()) return; }
            });
            t.setDaemon(true);
            t.start();
        }
        String url() { return "http://127.0.0.1:" + s.getLocalPort() + "/a.apk"; }
        @Override public void close() throws IOException { s.close(); }
    }

    private File destino() throws IOException { return new File(pasta.newFolder(), "FramePlay.apk"); }

    private static String digest() throws Exception {
        File f = File.createTempFile("gfa", "bin");
        Files.write(f.toPath(), CORPO);
        String d = "sha256:" + UpdateFile.sha256(f);
        f.delete();
        return d;
    }

    @Test public void transfereUmaVezEReaproveitaOQueJaEstaCerto() throws Exception {
        File out = destino();
        long[] ultimo = new long[1];
        try (Servidor s = new Servidor(CORPO.length, CORPO.length)) {
            UpdateFile.fetch(s.url(), out, CORPO.length, digest(), (got, total) -> ultimo[0] = got, new AtomicBoolean());
            UpdateFile.fetch(s.url(), out, CORPO.length, digest(), (got, total) -> {}, new AtomicBoolean());
            assertEquals(1, s.pedidos.get());
        }
        assertEquals(CORPO.length, ultimo[0]);
        assertArrayEquals(CORPO, Files.readAllBytes(out.toPath()));
    }

    @Test public void cortadaNaoDeixaFicheiro() throws Exception {
        File out = destino();
        try (Servidor s = new Servidor(CORPO.length, 1000)) {
            UpdateFile.fetch(s.url(), out, CORPO.length, "", (g, t) -> {}, new AtomicBoolean());
            fail();
        } catch (UpdateFile.Truncated esperado) { /* certo */ }
        assertFalse(out.exists());
        assertFalse(new File(out.getPath() + ".part").exists());
    }

    @Test public void ficheiroDiferenteDoPublicado() throws Exception {
        File out = destino();
        try (Servidor s = new Servidor(CORPO.length, CORPO.length)) {
            UpdateFile.fetch(s.url(), out, CORPO.length, "sha256:00", (g, t) -> {}, new AtomicBoolean());
            fail();
        } catch (UpdateFile.Wrong esperado) { /* certo */ }
        assertFalse(out.exists());
    }

    @Test public void cancelar() throws Exception {
        File out = destino();
        AtomicBoolean cancel = new AtomicBoolean();
        try (Servidor s = new Servidor(CORPO.length, CORPO.length)) {
            UpdateFile.fetch(s.url(), out, CORPO.length, "", (g, t) -> cancel.set(true), cancel);
            fail();
        } catch (UpdateFile.Cancelled esperado) { /* certo */ }
        assertFalse(out.exists());
    }

    @Test(expected = IOException.class) public void semRede() throws Exception {
        UpdateFile.fetch("http://127.0.0.1:9/a.apk", destino(), 10, "", (g, t) -> {}, new AtomicBoolean());
    }

    @Test public void semNadaComQueCompararNaoReaproveita() throws Exception {
        File f = pasta.newFile();
        Files.write(f.toPath(), new byte[]{1});
        assertFalse(UpdateFile.matches(f, 0, ""));
        assertTrue(UpdateFile.matches(f, 1, ""));
    }

    @Test public void limpaSoOsApksJaInstalados() throws Exception {
        File velho = pasta.newFile("FramePlay.apk"), meio = pasta.newFile("FramePlay.apk.part"), novo = pasta.newFile("novo.apk");
        long instalada = 1_700_000_000_000L;
        assertTrue(velho.setLastModified(instalada - 60_000) && meio.setLastModified(instalada - 60_000) && novo.setLastModified(instalada + 60_000));
        UpdateFile.sweep(pasta.getRoot(), 0);
        assertTrue(velho.exists());
        UpdateFile.sweep(pasta.getRoot(), instalada);
        assertFalse(velho.exists());
        assertFalse(meio.exists());
        assertTrue(novo.exists());
        UpdateFile.sweep(new File(pasta.getRoot(), "nao-existe"), instalada);
    }
}
