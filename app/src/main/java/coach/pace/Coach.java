package coach.pace;

/**
 * The coaching rules, kept to two things: do not speak too fast, and take a breath.
 * Plain Java, no Android, so it can be tested on recordings.
 */
public class Coach {
    public interface Conf { int get(String key); }

    public enum Mode { CALIBRATE("Calm check"), LISTEN("Listening");
        public final String label; Mode(String l) { label = l; } }

    /** Three cues you can learn by feel: one buzz, two buzzes, one long buzz. */
    public enum Alert {
        SLOW_DOWN("Slow down", new long[]{0, 450}),
        LAND("Pause and land your point", new long[]{0, 350, 250, 350}),
        BREATHE("Take a breath", new long[]{0, 1500});
        public final String text; public final long[] buzz;
        Alert(String t, long[] b) { text = t; buzz = b; }
    }

    public final Mode mode;
    final Conf c;
    final long start;
    long lastAlert = -1000000, fastSince = 0;
    // Your own recent pace in this conversation: speeding up from it is the sign of nerves.
    private final java.util.ArrayDeque<long[]> history = new java.util.ArrayDeque<>();
    public int baseline;
    public double maxOther = 0.2;

    // Live values for the screen.
    public int speakingWpm, level, liveFast;   // level 0 green, 1 amber, 2 red
    public int heartRate;             // set by the service before each tick
    public String message = "Listening";
    long redUntil, landedTwice = -1, hrSince, lastHeartAlert = -1000000;

    // Session totals.
    public int slowDowns, breathes, heartBuzzes, lands, fastest, paceSamples, calmSamples;
    public float longestRun, longestTurn;
    long landedTurn = -1;
    public long paceSum;

    public Coach(Mode mode, Conf c, long now) { this.mode = mode; this.c = c; this.start = now; }

    public long elapsed(long now) { return now - start; }

    /** Returns an alert to show and buzz, or null. */
    public Alert tick(Analyzer a, long now) {
        long window = c.get("window") * 1000L;
        speakingWpm = a.speakingWpm(now, window, Math.min(window / 2, 6000));
        // Someone else was talking in this window (the interviewer): do not judge your pace on it.
        if (a.otherShare(window) > maxOther) speakingWpm = 0;
        // Baseline = median of your pace from 15 s to 3 min ago. Until there is enough, use the calm check.
        if (speakingWpm > 0 && a.speaking) history.addLast(new long[]{now, speakingWpm});
        while (!history.isEmpty() && now - history.peekFirst()[0] > 180000) history.removeFirst();
        java.util.List<Long> old = new java.util.ArrayList<>();
        for (long[] hv : history) if (now - hv[0] > 15000) old.add(hv[1]);
        int calmFast = c.get("fast");
        int fast;
        if (old.size() >= 60) {
            java.util.Collections.sort(old);
            baseline = (int) (long) old.get(old.size() / 2);
            fast = Math.min(calmFast, Math.round(baseline * (100 + c.get("boost")) / 100f));
        } else { baseline = 0; fast = calmFast; }
        liveFast = fast;
        long sustain = c.get("sustain") * 1000L;
        float run = a.runSeconds(now), turn = a.turnSeconds(now);
        if (run > longestRun) longestRun = run;
        if (turn > longestTurn) longestTurn = turn;
        // Talking a long time in one go, with no real pause: once per stretch, again if it goes on much longer.
        int land = c.get("land");
        boolean longTurn = land > 0 && turn >= land && (landedTurn != a.turnStart || turn >= 2 * land && landedTwice != a.turnStart);

        if (speakingWpm > 0 && a.speaking) {
            paceSum += speakingWpm; paceSamples++;
            if (speakingWpm <= fast) calmSamples++;
            if (a.speakingMs(window) >= window / 2 && speakingWpm > fastest) fastest = speakingWpm;
        }

        // Fast for a few seconds while speaking. A pause resets it, because pausing is the fix.
        if (a.speaking && speakingWpm > fast) { if (fastSince == 0) fastSince = now; } else fastSince = 0;
        boolean tooFast = fastSince > 0 && now - fastSince >= sustain;

        // No breath: talking too long without a pause, or heart rising while talking.
        boolean noPause = run >= c.get("rush") && a.otherShare(10000) <= 0.3;
        int calmHr = c.get("calmHr"), rise = c.get("hrRise");
        // A soft hint only: heart up for 10 s while you have been talking for at least 5 s, at most every 3 minutes.
        if (rise > 0 && calmHr > 0 && heartRate >= calmHr + rise) { if (hrSince == 0) hrSince = now; } else hrSince = 0;
        // Only when the last 10 s were clearly your voice, not the interviewer.
        boolean mine = a.otherShare(10000) <= 0.3;
        boolean heartUp = mine && hrSince > 0 && now - hrSince >= 10000 && turn >= 5 && now - lastHeartAlert >= 180000;

        Alert out = null;
        if (mode == Mode.LISTEN && now - lastAlert >= c.get("cool") * 1000L) {
            if (tooFast) { out = Alert.SLOW_DOWN; slowDowns++; }
            else if (noPause) { out = Alert.BREATHE; breathes++; }
            else if (heartUp) { out = Alert.BREATHE; heartBuzzes++; lastHeartAlert = now; }
            else if (longTurn && mine) { out = Alert.LAND; lands++; if (landedTurn == a.turnStart) landedTwice = a.turnStart; landedTurn = a.turnStart; }
        }

        boolean near = speakingWpm > fast * 0.93 || run >= c.get("rush") * 0.7;
        if (out != null) {
            lastAlert = now; message = out.text; redUntil = now + 3000;
        } else if (now - lastAlert > 4000) {
            message = mode == Mode.CALIBRATE ? "Reading. Tap Stop at the end."
                    : !a.hasSpoken() ? "Ready when you are" : a.speaking ? (near ? "Easy now" : "Good") : "Good pause";
        }
        level = now < redUntil || (mode == Mode.LISTEN && (tooFast || noPause)) ? 2 : near ? 1 : 0;
        return out;
    }

    public int avgPace() { return paceSamples > 0 ? (int) (paceSum / paceSamples) : 0; }

    /** Score out of 100: share of speaking time at a calm pace (70) and taking breaths (30). */
    public int score() {
        double calm = paceSamples > 0 ? 70.0 * calmSamples / paceSamples : 0;
        double breath = Math.max(0, 30 - 10 * (breathes + heartBuzzes) - 5 * lands);
        return (int) Math.round(calm + breath);
    }
}
