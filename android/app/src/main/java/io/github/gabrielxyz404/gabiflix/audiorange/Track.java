package io.github.gabrielxyz404.gabiflix.audiorange;

import java.util.Locale;

/** Uma faixa de áudio de um ficheiro (MKV ou MP4), já normalizada. */
public final class Track {
    /** número da faixa no contentor (MKV: TrackNumber; MP4: track_ID) */
    public int id;
    /** nome normalizado do codec: aac, ac3, eac3, dts, truehd, opus, flac, vorbis, mp3, mp2, pcm, alac; ou "outro" */
    public String codec = "outro";
    /** o identificador do contentor (ex.: A_AAC/MPEG4/LC, mp4a) */
    public String codecId = "";
    public String lang = "", name = "";
    public boolean def, forced, commentary, original, impaired, enabled = true, encrypted;
    public int channels = 2;
    public double rate = 48000;
    /** MKV: elementos a copiar para a faixa do mini-contentor (CodecPrivate, Audio, ContentEncodings, CodecDelay...), já codificados */
    byte[] mkvExtra;
    /** CodecPrivate no formato MKV (MP4: construído a partir do esds/dOps/dfLa) */
    byte[] codecPrivate;
    long defaultDurNs;
    /** MKV CodecDelay (Opus): o instante do primeiro som descodificado é o tempo do bloco MENOS este atraso */
    long codecDelayNs;
    /** estimativa do débito em kbps (só para escolher a faixa mais leve) */
    public double estKbps;

    /** uma só chave de língua (ISO 639-2/B de 3 letras ou o que vier), sem região */
    public static String lang3(String l) {
        if (l == null) return "";
        String s = l.trim().toLowerCase(Locale.ROOT);
        int i = s.indexOf('-');
        if (i < 0) i = s.indexOf('_');
        if (i > 0) s = s.substring(0, i);
        switch (s) {
            case "pt": case "por": case "ptb": return "por";
            case "en": case "eng": return "eng";
            case "es": case "spa": return "spa";
            case "fr": case "fre": case "fra": return "fra";
            case "de": case "ger": case "deu": return "deu";
            case "it": case "ita": return "ita";
            case "ja": case "jpn": return "jpn";
            case "ko": case "kor": return "kor";
            case "zh": case "chi": case "zho": case "cmn": return "zho";
            case "ru": case "rus": return "rus";
            case "nl": case "dut": case "nld": return "nld";
            case "sv": case "swe": return "swe";
            case "da": case "dan": return "dan";
            case "no": case "nor": case "nob": return "nor";
            case "fi": case "fin": return "fin";
            case "pl": case "pol": return "pol";
            case "tr": case "tur": return "tur";
            case "ar": case "ara": return "ara";
            case "he": case "heb": return "heb";
            case "hi": case "hin": return "hin";
            case "cs": case "cze": case "ces": return "ces";
            case "el": case "gre": case "ell": return "ell";
            case "hu": case "hun": return "hun";
            case "ro": case "rum": case "ron": return "ron";
            case "uk": case "ukr": return "ukr";
            case "th": case "tha": return "tha";
            case "und": case "mul": case "zxx": case "": return "";
            default: return s;
        }
    }

    boolean looksLikeExtra() {
        if (commentary || impaired) return true;
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return n.contains("comment") || n.contains("descri") || n.contains("audio desc") || n.matches(".*\\bad\\b.*") || n.contains("isolated")
                || n.contains("narrat") || n.contains("trivia") || n.contains("karaoke");
    }

    @Override public String toString() {
        return "#" + id + " " + codec + " " + channels + "ch " + (lang.isEmpty() ? "und" : lang) + (name.isEmpty() ? "" : " \"" + name + "\"") + " ~" + (int) estKbps + "kbps"
                + (def ? " padrão" : "") + (commentary ? " comentário" : "");
    }
}
