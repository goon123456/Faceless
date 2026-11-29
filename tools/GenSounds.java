import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/**
 * Synthesizes every Faceless sound from scratch (noise, oscillators, filters, envelopes).
 * Writes mono 44.1 kHz WAVs to build/gen-sounds/; tools/convert-sounds.ps1 turns them into .ogg.
 *
 * Run from the project folder:  java tools/GenSounds.java
 */
public class GenSounds {
    static final int SR = 44100;
    static final Random R = new Random(1666);
    static final File OUT = new File("build/gen-sounds");

    public static void main(String[] args) throws Exception {
        OUT.mkdirs();
        write("static_loop", staticLoop(), 0.5);
        write("drone", drone(), 0.7);
        write("sighting_sting", sightingSting(), 0.9);
        write("jumpscare", jumpscare(), 0.97);
        // Whispers and breath are real recordings now (tools/import_oga_sounds.py). These synthesized
        // versions are still generated (so the random sequence for the rest stays the same) but not used.
        for (int i = 1; i <= 3; i++) write("unused_whisper" + i, whisper(i), 0.8);
        write("unused_breath", breath(), 0.8);
        write("knock", knock(), 0.9);
        System.out.println("Sounds written to " + OUT.getPath());
    }

    // ================================================================ sounds

    /** 4 s of crackling TV static that loops seamlessly. */
    static double[] staticLoop() {
        int n = sec(4.0);
        double[] out = new double[n + sec(0.15)];
        Biquad bp = Biquad.bandpass(3200, 0.6);
        Biquad hp = Biquad.highpass(400, 0.7);
        double flutter = 1;
        for (int i = 0; i < out.length; i++) {
            if (i % 600 == 0) flutter = 0.75 + R.nextDouble() * 0.25;
            double w = noise();
            double s = hp.run(w) * 0.55 + bp.run(w) * 0.6;
            if (R.nextDouble() < 0.0016) s += (R.nextBoolean() ? 1 : -1) * (0.6 + R.nextDouble()); // crackle
            out[i] = s * flutter;
        }
        return loopCrossfade(out, n);
    }

    /** Low, beating sub drone. Something is near. */
    static double[] drone() {
        int n = sec(10);
        double[] out = new double[n];
        Biquad lp = Biquad.lowpass(180, 0.9);
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double lfo = 0.6 + 0.4 * Math.sin(2 * Math.PI * 0.13 * t);
            double s = Math.sin(2 * Math.PI * 41.2 * t) * 0.5
                    + Math.sin(2 * Math.PI * 41.9 * t) * 0.5
                    + Math.sin(2 * Math.PI * 55.0 * t + Math.sin(t * 0.7)) * 0.3
                    + Math.sin(2 * Math.PI * 82.4 * t) * 0.12
                    + lp.run(noise()) * 1.6;
            out[i] = Math.tanh(s * lfo * 1.4) * fade(t, 2.0, 3.0, 10);
        }
        return out;
    }

    /** The moment you notice him: a low impact and a screeching dissonant cluster. */
    static double[] sightingSting() {
        int n = sec(3.2);
        double[] out = new double[n];
        Biquad nlp = Biquad.lowpass(900, 0.7);
        Biquad clp = Biquad.lowpass(1400, 0.8);
        double[] cluster = {69.3, 73.4, 98.0, 103.8};
        double[] screech = {1760, 1864.7, 2489};
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double sub = Math.sin(2 * Math.PI * (48 - 10 * t) * t) * Math.exp(-t * 2.2);
            double thud = nlp.run(noise()) * Math.exp(-t * 14) * 2.5;
            double c = 0;
            for (double f : cluster) c += saw(f * t);
            c = clp.run(c * 0.25) * Math.exp(-t * 1.3);
            double sc = 0;
            double vib = 1 + 0.006 * Math.sin(2 * Math.PI * 6.5 * t);
            for (double f : screech) sc += Math.sin(2 * Math.PI * f * vib * t) + 0.3 * Math.sin(4 * Math.PI * f * vib * t);
            sc *= 0.12 * Math.min(1, t * 8) * Math.exp(-t * 1.1);
            out[i] = Math.tanh((sub * 0.9 + thud + c + sc) * 1.8) * fade(t, 0.002, 0.6, 3.2);
        }
        return out;
    }

    /** Loud, harsh, all at once. */
    static double[] jumpscare() {
        int n = sec(2.2);
        double[] out = new double[n];
        Biquad hp = Biquad.highpass(1500, 0.7);
        double[] freqs = {1180, 1250, 1870, 2650, 311};
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double bend = 1 - 0.18 * t;
            double c = 0;
            for (double f : freqs) c += saw(f * bend * t + 0.002 * Math.sin(2 * Math.PI * 9 * t));
            c *= 0.3 * Math.exp(-t * 1.2);
            double nz = (noise() * 0.6 + hp.run(noise()) * 0.8) * Math.exp(-t * 1.6);
            double sub = Math.sin(2 * Math.PI * (60 - 25 * t) * t) * Math.exp(-t * 2.5) * 1.2;
            out[i] = Math.tanh((c + nz + sub) * 3.0) * fade(t, 0.001, 0.5, 2.2);
        }
        return out;
    }

    /** Breathy, unintelligible syllables. Formant-filtered noise shaped like speech. */
    static double[] whisper(int variant) {
        Random r = new Random(variant * 7919L);
        double len = 1.6 + variant * 0.3;
        int n = sec(len);
        double[] out = new double[n];
        double[][] vowels = {{800, 1200}, {500, 1900}, {300, 2300}, {500, 900}, {350, 800}, {650, 1700}};
        double t0 = 0.08;
        while (t0 < len - 0.3) {
            boolean sibilant = r.nextDouble() < 0.3;
            double dur = sibilant ? 0.07 + r.nextDouble() * 0.12 : 0.1 + r.nextDouble() * 0.2;
            double[] v = vowels[r.nextInt(vowels.length)];
            Biquad f1 = Biquad.bandpass(v[0], 5), f2 = Biquad.bandpass(v[1], 7), f3 = Biquad.bandpass(2600, 6);
            Biquad sib = Biquad.highpass(5200, 0.7);
            int a = sec(t0), b = Math.min(n, sec(t0 + dur));
            for (int i = a; i < b; i++) {
                double p = (i - a) / (double) (b - a);
                double env = Math.sin(Math.PI * p);
                env *= env;
                double w = noise();
                double s = sibilant ? sib.run(w) * 0.5 : (f1.run(w) * 1.0 + f2.run(w) * 0.7 + f3.run(w) * 0.3);
                out[i] += s * env;
            }
            t0 += dur + (r.nextDouble() < 0.25 ? 0.15 + r.nextDouble() * 0.2 : 0.01 + r.nextDouble() * 0.05);
        }
        return out;
    }

    /** Slow inhale, slow exhale. Right behind your head. */
    static double[] breath() {
        int n = sec(3.2);
        double[] out = new double[n];
        Biquad in1 = Biquad.bandpass(1100, 1.2), in2 = Biquad.bandpass(2400, 2);
        Biquad ex1 = Biquad.bandpass(550, 1.0), ex2 = Biquad.bandpass(1300, 2);
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double rasp = 1 + 0.25 * Math.sin(2 * Math.PI * 31 * t);
            double w = noise() * rasp;
            double s = 0;
            if (t < 1.2) {
                double e = Math.sin(Math.PI * t / 1.2);
                s = (in1.run(w) + in2.run(w) * 0.4) * e * e * 0.9;
            } else if (t > 1.5) {
                double p = (t - 1.5) / 1.6;
                if (p < 1) {
                    double e = Math.pow(Math.sin(Math.PI * Math.pow(p, 0.6)), 2);
                    s = (ex1.run(w) * 1.2 + ex2.run(w) * 0.4) * e;
                }
            }
            out[i] = s;
        }
        return out;
    }

    /** Three slow knocks on a wooden door, the last one heavier. */
    static double[] knock() {
        int n = sec(1.8);
        double[] out = new double[n];
        double[] times = {0.05, 0.42, 0.85};
        double[] gains = {0.8, 0.85, 1.0};
        for (int k = 0; k < times.length; k++) {
            Biquad click = Biquad.lowpass(2200, 0.7);
            int a = sec(times[k]);
            for (int i = a; i < n; i++) {
                double t = (i - a) / (double) SR;
                double s = Math.sin(2 * Math.PI * 92 * t) * Math.exp(-t / 0.07)
                        + Math.sin(2 * Math.PI * 205 * t) * Math.exp(-t / 0.045) * 0.7
                        + Math.sin(2 * Math.PI * 470 * t) * Math.exp(-t / 0.015) * 0.4
                        + click.run(noise()) * Math.exp(-t / 0.006) * 1.5;
                out[i] += s * gains[k];
            }
        }
        // A small, empty room.
        double[] wet = out.clone();
        int[] delays = {sec(0.031), sec(0.047), sec(0.071)};
        for (int d : delays)
            for (int i = d; i < n; i++) wet[i] += wet[i - d] * 0.28;
        for (int i = 0; i < n; i++) out[i] = Math.tanh(out[i] * 0.8 + wet[i] * 0.25);
        return out;
    }

    // ================================================================ DSP helpers

    static int sec(double s) { return (int) (s * SR); }

    static double noise() { return R.nextDouble() * 2 - 1; }

    static double saw(double phase) { return 2 * (phase - Math.floor(phase + 0.5)); }

    static double fade(double t, double in, double out, double len) {
        double g = 1;
        if (t < in) g = t / in;
        if (t > len - out) g = Math.min(g, Math.max(0, (len - t) / out));
        return g;
    }

    /** Blend the tail into the head so the sample loops without a click. */
    static double[] loopCrossfade(double[] src, int n) {
        int x = src.length - n;
        double[] out = new double[n];
        System.arraycopy(src, 0, out, 0, n);
        for (int i = 0; i < x; i++) {
            double g = i / (double) x;
            out[i] = src[n + i] * (1 - g) + src[i] * g;
        }
        return out;
    }

    /** RBJ cookbook biquad. */
    static final class Biquad {
        double b0, b1, b2, a1, a2, x1, x2, y1, y2;

        static Biquad lowpass(double f, double q) { return make(f, q, 0); }
        static Biquad highpass(double f, double q) { return make(f, q, 1); }
        static Biquad bandpass(double f, double q) { return make(f, q, 2); }

        static Biquad make(double f, double q, int type) {
            double w = 2 * Math.PI * f / SR, cos = Math.cos(w), alpha = Math.sin(w) / (2 * q);
            double a0 = 1 + alpha;
            Biquad bq = new Biquad();
            switch (type) {
                case 0 -> { bq.b0 = (1 - cos) / 2; bq.b1 = 1 - cos; bq.b2 = (1 - cos) / 2; }
                case 1 -> { bq.b0 = (1 + cos) / 2; bq.b1 = -(1 + cos); bq.b2 = (1 + cos) / 2; }
                default -> { bq.b0 = alpha; bq.b1 = 0; bq.b2 = -alpha; }
            }
            bq.a1 = -2 * cos;
            bq.a2 = 1 - alpha;
            bq.b0 /= a0; bq.b1 /= a0; bq.b2 /= a0; bq.a1 /= a0; bq.a2 /= a0;
            return bq;
        }

        double run(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x; y2 = y1; y1 = y;
            return y;
        }
    }

    // ================================================================ WAV output

    static void write(String name, double[] samples, double peak) throws Exception {
        double max = 1e-9;
        for (double s : samples) max = Math.max(max, Math.abs(s));
        double gain = peak / max;

        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        for (double s : samples) {
            int v = (int) Math.round(Math.max(-1, Math.min(1, s * gain)) * 32767);
            pcm.write(v & 0xFF);
            pcm.write((v >> 8) & 0xFF);
        }
        byte[] data = pcm.toByteArray();
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt(36 + data.length).put("WAVE".getBytes());
        h.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(SR).putInt(SR * 2).putShort((short) 2).putShort((short) 16);
        h.put("data".getBytes()).putInt(data.length);
        try (FileOutputStream fo = new FileOutputStream(new File(OUT, name + ".wav"))) {
            fo.write(h.array());
            fo.write(data);
        }
    }
}
