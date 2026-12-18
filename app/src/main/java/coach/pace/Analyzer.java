package coach.pace;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Turns 10 ms frames of 16 kHz audio into speech timing.
 * Pace: counts the rises of the voice's loudness rhythm (1 to 16 per second) in the 200 to 1000 Hz band,
 * per second of voiced time. Words are this count divided by beatsPerWord, learnt in the calm check.
 * Tested on real recorded speech, sped up to imitate nervous talking, with room echo and noise.
 */
public class Analyzer {
    static final int RATE = 16000;
    static final int RING = 6000;          // 60 s of 10 ms frames

    // 200 Hz high pass and 1000 Hz low pass, second order each.
    private final Biquad hp = Biquad.highPass(200, RATE), lp = Biquad.lowPass(1000, RATE);
    private double slow = Double.NaN, rhythm, var = 1;
    private int state;
    // Syllable beats: band amplitude, smoothed over 30 ms, divided by its 1 s average.
    private double a1, a2, ampMean = Double.NaN, trough = 1e9, top; private int lastBeat = -1000;
    public double beatProm = 0.5; public int beatGap = 14;
    private final double aSlow = 1 - Math.exp(-2 * Math.PI * 1.0 / 100), aFast = 1 - Math.exp(-2 * Math.PI * 16.0 / 100);
    // Noise floor: the quietest tenth of the last 10 seconds.
    private final double[] dbRing = new double[1000]; private int di, dFilled; private double floor = 0;
    private final boolean[] ring = new boolean[RING]; private int ri, frames;

    public final ArrayDeque<Long> peaks = new ArrayDeque<>();
    public final long start;
    public long lastVoice = -100000, runStart, firstVoice = -1, turnStart;
    public long realPauseMs = 1500;   // a pause this long ends a stretch of talking
    public int peaksTotal, pauseCount, goodPauseCount;
    public long speechMsTotal;
    public boolean speaking;
    public double syllablesPerWord = 3.0;   // beats per word
    public long pauseMinMs = 500;
    public int voicedDb = 6;

    // ---- Your voice profile (learnt in the calm check) ----
    private final Biquad plp = Biquad.lowPass(900, RATE);   // for pitch
    private final double[] pbuf = new double[320]; private int pfill;  // last 40 ms at 8 kHz
    public double pitch;                         // Hz of the current frame, 0 if none
    public double ownDb = Double.NaN, pLo, pHi; // profile, NaN = no profile yet
    public double levelTol = 6;                 // dB below your usual level still counted as you
    private double ownScore = 0.4;   // start unsure, so the first sounds are not taken as you
    public double scoreRate = 0.05;
    private final boolean[] otherRing = new boolean[RING];
    public boolean learning;                     // collecting your profile
    public final java.util.ArrayList<Double> learnDb = new java.util.ArrayList<>(), learnPitch = new java.util.ArrayList<>();
    public int otherFrames; public double lastDb, lastFloor, env = -100;                      // frames of someone else's voice that were ignored

    public Analyzer(long now) { start = now; }

    /** Simple pitch: normalised autocorrelation on the last 40 ms, 70 to 400 Hz. */
    private double estimatePitch() {
        if (pfill < pbuf.length) return 0;
        double best = 0; int bk = 0;
        for (int k = 20; k <= 115; k++) {
            double num = 0, e1 = 0, e2 = 0;
            for (int i = 0; i + k < pbuf.length; i++) { double x = pbuf[i], y = pbuf[i + k]; num += x * y; e1 += x * x; e2 += y * y; }
            double rr = num / Math.sqrt(e1 * e2 + 1e-9);
            if (rr > best) { best = rr; bk = k; }
        }
        return best > 0.55 ? 8000.0 / bk : 0;
    }

    /** Builds the profile from what was collected during the calm check. Returns false if too little. */
    public boolean buildProfile() {
        if (learnDb.size() < 300) return false;
        java.util.Collections.sort(learnDb);
        ownDb = learnDb.get(learnDb.size() / 2);
        if (learnPitch.size() >= 100) {
            java.util.Collections.sort(learnPitch);
            pLo = learnPitch.get(learnPitch.size() / 10) * 0.85;
            pHi = learnPitch.get(learnPitch.size() * 9 / 10) * 1.2;
        } else { pLo = 0; pHi = 10000; }
        return true;
    }

    public void frame(short[] buf, int n, long now, int sensIgnored) {
        double sum = 0;
        for (int i = 0; i < n; i++) {
            double y = lp.f(hp.f(buf[i])); sum += y * y;
            double z = plp.f(buf[i]);
            if ((i & 1) == 0) { System.arraycopy(pbuf, 1, pbuf, 0, pbuf.length - 1); pbuf[pbuf.length - 1] = z; if (pfill < pbuf.length) pfill++; }
        }
        double db = 10 * Math.log10(sum / n + 1e-6); lastDb = db;
        frames++;

        dbRing[di] = db; di = (di + 1) % dbRing.length; if (dFilled < dbRing.length) dFilled++;
        if (frames % 25 == 0 || dFilled < 50) {
            double[] c = Arrays.copyOf(dbRing, dFilled); Arrays.sort(c); floor = c[c.length / 10];
        }
        boolean sound = dFilled > 30 && db > floor + voicedDb; lastFloor = floor;
        pitch = sound ? estimatePitch() : 0;
        // Peak hold over about a quarter second, so soft syllables keep the level of the word around them.
        env = Math.max(db, env - 0.25);
        if (learning && sound) { learnDb.add(env); if (pitch > 0) learnPitch.add(pitch); }
        // Is it you? Loud enough for your voice at your wrist, and the right pitch when there is one.
        boolean voiced = sound;
        if (!Double.isNaN(ownDb)) {
            boolean levelOk = env >= ownDb - levelTol;
            if (sound) {
                double vote = !levelOk ? 0 : pitch <= 0 ? -1 : (pitch >= pLo && pitch <= pHi ? 1 : 0);
                if (vote >= 0) ownScore += (vote - ownScore) * scoreRate;
            }
            voiced = sound && ownScore > 0.5;
            if (sound && !voiced) otherFrames++;
        }

        // Syllable beats: a rise and fall of at least beatProm in the normalised amplitude.
        double amp = Math.sqrt(sum / n), sm = (amp + a1 + a2) / 3; a2 = a1; a1 = amp;
        if (Double.isNaN(ampMean)) ampMean = sm;
        ampMean += (sm - ampMean) * 0.01;
        double rel = sm / (ampMean + 1e-9);
        if (state == 0) { trough = Math.min(trough, rel); if (rel > trough + beatProm) { state = 1; top = rel; } }
        else {
            top = Math.max(top, rel);
            if (rel < top - beatProm) {
                if (frames - lastBeat >= beatGap && voiced) { peaks.addLast(now); peaksTotal++; lastBeat = frames; }
                state = 0; trough = rel;
            }
        }

        if (voiced) {
            long gap = now - lastVoice;
            if (gap >= pauseMinMs) {
                if (firstVoice >= 0) { pauseCount++; if (gap <= 1500) goodPauseCount++; }
                runStart = now;
            }
            if (gap >= realPauseMs || firstVoice < 0) turnStart = now;
            if (firstVoice < 0) { firstVoice = now; runStart = now; }
            lastVoice = now;
        }
        speaking = now - lastVoice < pauseMinMs;
        otherRing[ri] = sound && !voiced;
        ring[ri] = voiced; ri = (ri + 1) % RING;
        if (voiced) speechMsTotal += 10;
    }

    private void trim(long now, long window) {
        while (!peaks.isEmpty() && now - peaks.peekFirst() > window) peaks.removeFirst();
    }

    /** Milliseconds of voiced sound in the last window. */
    public long speakingMs(long window) {
        int fr = (int) Math.min(RING, window / 10), c = 0;
        for (int k = 1; k <= fr; k++) if (ring[(ri - k + RING) % RING]) c++;
        return c * 10L;
    }

    /** Speaking pace, pauses removed. 0 until there is at least minSpeechMs of voice in the window. */
    public int speakingWpm(long now, long window, long minSpeechMs) {
        trim(now, window);
        long ms = speakingMs(window);
        if (ms < minSpeechMs) return 0;
        return (int) Math.round(peaks.size() / syllablesPerWord / (ms / 60000.0));
    }

    /** Share of the sound in the window that was someone else's voice (0 to 1). */
    public double otherShare(long window) {
        int fr = (int) Math.min(RING, window / 10), me = 0, ot = 0;
        for (int k = 1; k <= fr; k++) { int j = (ri - k + RING) % RING; if (ring[j]) me++; else if (otherRing[j]) ot++; }
        return me + ot == 0 ? 0 : ot / (double) (me + ot);
    }

    /** What the watch hears right now: 0 quiet, 1 you, 2 someone else. */
    public int hearing() {
        int me = 0, ot = 0;
        for (int k = 1; k <= 100; k++) { int j = (ri - k + RING) % RING; if (ring[j]) me++; else if (otherRing[j]) ot++; }
        return me + ot < 15 ? 0 : me >= ot ? 1 : 2;
    }

    /** Seconds of talking since the last real pause (or someone else speaking). */
    public float turnSeconds(long now) { return now - lastVoice < realPauseMs ? (now - turnStart) / 1000f : 0f; }

    public float runSeconds(long now) { return speaking ? (now - runStart) / 1000f : 0f; }
    public long silenceMs(long now) { return now - lastVoice; }
    public boolean hasSpoken() { return firstVoice >= 0; }

    /** Second order filter (RBJ cookbook). */
    static final class Biquad {
        final double b0, b1, b2, a1, a2; double x1, x2, y1, y2;
        Biquad(double b0, double b1, double b2, double a0, double a1, double a2) {
            this.b0 = b0 / a0; this.b1 = b1 / a0; this.b2 = b2 / a0; this.a1 = a1 / a0; this.a2 = a2 / a0;
        }
        static Biquad lowPass(double f, double fs) {
            double w = 2 * Math.PI * f / fs, c = Math.cos(w), al = Math.sin(w) / Math.sqrt(2);
            return new Biquad((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al);
        }
        static Biquad highPass(double f, double fs) {
            double w = 2 * Math.PI * f / fs, c = Math.cos(w), al = Math.sin(w) / Math.sqrt(2);
            return new Biquad((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al);
        }
        double f(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x; y2 = y1; y1 = y; return y;
        }
    }
}
