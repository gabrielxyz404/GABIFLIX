package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/**
 * Escreve um Matroska mínimo só com uma faixa de áudio (os pacotes que {@link Mkv}/{@link Mp4} foram buscar). É o que o descodificador que a app já
 * usa (libVLC no Android, VLCKit no Mac) recebe em vez do ficheiro remoto: decodifica tudo (AAC, AC3, EAC3, DTS, TrueHD, Opus, FLAC...) e o
 * "transcode -> WAV 16 kHz mono" fica igual. Os tempos são rebaseados: o primeiro bloco fica em 0.
 */
final class MiniMkv {
    private MiniMkv() { }

    /** o que a faixa do ficheiro pequeno leva */
    static final class Desc {
        String codecId;
        byte[] codecPrivate;      // pode ser null
        byte[] extra;             // elementos já codificados para dentro do TrackEntry (Audio, CodecDelay, ContentEncodings...); pode ser null
        int channels = 2;
        double rate = 48000;
        long scaleNs = 1_000_000;
    }

    /** escreve o ficheiro; devolve o tempo (em ticks de scaleNs) do primeiro bloco: o instante 0 do ficheiro pequeno */
    static long write(File f, Desc d, List<Mkv.Blk> blocks) throws IOException {
        try (OutputStream os = new java.io.BufferedOutputStream(new FileOutputStream(f), 1 << 16)) {
            return write(os, d, blocks);
        }
    }

    static long write(OutputStream os, Desc d, List<Mkv.Blk> blocks) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        // cabeçalho EBML
        ByteArrayOutputStream eh = new ByteArrayOutputStream();
        Ebml.uintElement(eh, 0x4286, 1);      // EBMLVersion
        Ebml.uintElement(eh, 0x42F7, 1);      // EBMLReadVersion
        Ebml.uintElement(eh, 0x42F2, 4);      // EBMLMaxIDLength
        Ebml.uintElement(eh, 0x42F3, 8);      // EBMLMaxSizeLength
        Ebml.strElement(eh, Ebml.DOCTYPE, "matroska");
        Ebml.uintElement(eh, 0x4287, 4);      // DocTypeVersion
        Ebml.uintElement(eh, 0x4285, 2);      // DocTypeReadVersion
        Ebml.element(head, Ebml.EBML, eh.toByteArray());
        // Segment de tamanho desconhecido (escrevemos em fluxo)
        Ebml.writeId(head, Ebml.SEGMENT);
        head.write(0x01);
        for (int i = 0; i < 7; i++) head.write(0xff);
        // Info
        ByteArrayOutputStream info = new ByteArrayOutputStream();
        Ebml.uintElement(info, Ebml.TIMESCALE, d.scaleNs);
        Ebml.strElement(info, 0x4D80, "audiorange");
        Ebml.strElement(info, 0x5741, "audiorange");
        Ebml.element(head, Ebml.INFO, info.toByteArray());
        // Tracks
        ByteArrayOutputStream te = new ByteArrayOutputStream();
        Ebml.uintElement(te, Ebml.TRACKNUMBER, 1);
        Ebml.uintElement(te, Ebml.TRACKUID, 1);
        Ebml.uintElement(te, Ebml.TRACKTYPE, 2);
        Ebml.uintElement(te, Ebml.FLAGLACING, 0);
        Ebml.strElement(te, Ebml.CODECID, d.codecId);
        if (d.codecPrivate != null && d.codecPrivate.length > 0) Ebml.element(te, Ebml.CODECPRIVATE, d.codecPrivate);
        boolean hasAudioEl = false;
        if (d.extra != null) {
            te.write(d.extra, 0, d.extra.length);
            hasAudioEl = containsAudio(d.extra);
        }
        if (!hasAudioEl) {
            ByteArrayOutputStream au = new ByteArrayOutputStream();
            Ebml.floatElement(au, Ebml.SAMPFREQ, d.rate);
            Ebml.uintElement(au, Ebml.CHANNELS, d.channels);
            Ebml.element(te, Ebml.AUDIO, au.toByteArray());
        }
        ByteArrayOutputStream tr = new ByteArrayOutputStream();
        Ebml.element(tr, Ebml.TRACKENTRY, te.toByteArray());
        Ebml.element(head, Ebml.TRACKS, tr.toByteArray());
        os.write(head.toByteArray());
        if (blocks.isEmpty()) return 0;
        long base = blocks.get(0).ticks;
        int i = 0;
        while (i < blocks.size()) {
            long clTs = blocks.get(i).ticks - base;
            ByteArrayOutputStream cl = new ByteArrayOutputStream();
            Ebml.uintElement(cl, Ebml.CTS, clTs);
            int j = i;
            while (j < blocks.size() && blocks.get(j).ticks - base - clTs <= 30000 && j - i < 4000) {
                Mkv.Blk b = blocks.get(j);
                int rel = (int) (b.ticks - base - clTs);
                ByteArrayOutputStream blk = new ByteArrayOutputStream(b.payload.length + 8);
                blk.write(0x81);
                blk.write(rel >> 8);
                blk.write(rel);
                blk.write(b.flags);
                blk.write(b.payload, 0, b.payload.length);
                if (b.groupExtra == null) {
                    Ebml.element(cl, Ebml.SIMPLEBLOCK, blk.toByteArray());
                } else {
                    ByteArrayOutputStream g = new ByteArrayOutputStream(blk.size() + b.groupExtra.length + 8);
                    Ebml.element(g, Ebml.BLOCK, blk.toByteArray());
                    g.write(b.groupExtra, 0, b.groupExtra.length);
                    Ebml.element(cl, Ebml.BLOCKGROUP, g.toByteArray());
                }
                j++;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(cl.size() + 16);
            Ebml.element(out, Ebml.CLUSTER, cl.toByteArray());
            os.write(out.toByteArray());
            i = j;
        }
        return base;
    }

    private static boolean containsAudio(byte[] b) {
        final boolean[] r = {false};
        try { Ebml.children(b, 0, b.length, (id, off, sz) -> { if (id == Ebml.AUDIO) r[0] = true; }); } catch (IOException ignored) { }
        return r[0];
    }
}
