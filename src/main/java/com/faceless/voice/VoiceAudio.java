package com.faceless.voice;

import java.io.ByteArrayOutputStream;

/** Small sound helpers. Voice chat audio is 48 000 samples a second, mono, 16-bit. */
public final class VoiceAudio {
    private VoiceAudio() {}

    public static final int RATE = 48000;

    /** How loud a frame of audio is, in decibels: about -90 for silence, 0 for the loudest possible. */
    public static float decibels(short[] pcm) {
        if (pcm.length == 0) return -90f;
        double sum = 0;
        for (short s : pcm) sum += (double) s * s;
        double rms = Math.sqrt(sum / pcm.length) / 32768.0;
        return rms <= 0.00003 ? -90f : (float) (20 * Math.log10(rms));
    }

    /** 48 kHz to 16 kHz (averaging each 3 samples): a third of the size, still perfectly clear speech. */
    public static short[] downsample3(short[] pcm) {
        short[] out = new short[pcm.length / 3];
        for (int i = 0; i < out.length; i++) {
            out[i] = (short) ((pcm[i * 3] + pcm[i * 3 + 1] + pcm[i * 3 + 2]) / 3);
        }
        return out;
    }

    /** A complete .wav file (16-bit mono PCM). */
    public static byte[] wav(short[] pcm, int rate) {
        int dataLen = pcm.length * 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataLen);
        writeAscii(out, "RIFF");
        writeInt(out, 36 + dataLen);
        writeAscii(out, "WAVE");
        writeAscii(out, "fmt ");
        writeInt(out, 16);          // fmt chunk size
        writeShort(out, 1);         // PCM
        writeShort(out, 1);         // mono
        writeInt(out, rate);
        writeInt(out, rate * 2);    // bytes per second
        writeShort(out, 2);         // bytes per sample frame
        writeShort(out, 16);        // bits per sample
        writeAscii(out, "data");
        writeInt(out, dataLen);
        for (short s : pcm) writeShort(out, s);
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String s) {
        for (int i = 0; i < s.length(); i++) out.write(s.charAt(i));
    }

    private static void writeInt(ByteArrayOutputStream out, int v) {
        out.write(v);
        out.write(v >> 8);
        out.write(v >> 16);
        out.write(v >> 24);
    }

    private static void writeShort(ByteArrayOutputStream out, int v) {
        out.write(v);
        out.write(v >> 8);
    }
}
