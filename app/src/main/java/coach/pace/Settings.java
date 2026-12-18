package coach.pace;

import android.content.SharedPreferences;

/** Every number the coach uses, each one changeable on the watch. */
public class Settings {
    /** key, label, default, step, min, max, unit, shown in the main list (true) or under More settings (false). */
    public static final Object[][] ALL = {
        {"buzz",     "Vibration",                        1, 1, 0, 1, "onoff", true},
        {"boost",    "Slow down buzz: faster than usual by", 15, 1, 4, 40, "%", true},
        {"rush",     "Breathe buzz: no pause for",      20, 1, 6, 60, "s", true},
        {"land",     "Land the point buzz: talking in one go for", 45, 5, 0, 180, "s", true},
        {"hrRise",   "Breathe buzz: heart up by",       15, 1, 0, 40, "bpm", true},

        {"cool",     "Quiet time between buzzes",      30, 5, 5, 120, "s", false},
        {"others",   "Ignore voices quieter than yours by", 6, 1, 2, 20, "dB", false},
        {"sustain",  "Fast for this long before buzz",  2, 1, 1, 20, "s", false},
        {"window",   "Pace measured over",              6, 2, 4, 60, "s", false},
        {"realPause", "Pause that ends a stretch of talking", 15, 1, 5, 40, "d", false},
        {"pauseMin", "Shortest pause that counts",      5, 1, 2, 15, "d", false},
        {"fastNo",   "Slow down above (before calm check)", 200, 5, 100, 300, "wpm", false},
        {"fastFloor", "Slow down limit never below", 200, 5, 100, 300, "wpm", false},
        {"sens",     "Mic sensitivity (lower hears more)", 10, 1, 4, 20, "dB", false},
    };

    final SharedPreferences p;
    public Settings(SharedPreferences p) { this.p = p; }

    private int raw(String key) {
        for (Object[] s : ALL) if (s[0].equals(key)) return p.getInt(key, (Integer) s[2]);
        throw new IllegalArgumentException(key);
    }

    /** "fast" follows your calm pace once you have done a calm check. */
    public int get(String key) {
        switch (key) {
            // Upper limit from the calm check: always buzz above this, even if you were fast all along.
            case "fast": {
                // Reading off the small screen is often slower than real speech, so never set the limit below a normal speaking pace.
                int calm = calmWpm();
                return calm > 0 ? Math.max(Math.round(calm * 1.3f), raw("fastFloor")) : raw("fastNo");
            }
            case "calmHr": return calibrated() ? p.getInt("calmHr", 0) : 0;
            case "calWords": return 100;
            default: return raw(key);
        }
    }
    public void set(String key, int v) { p.edit().putInt(key, v).apply(); }

    public double syllablesPerWord() { return p.getFloat("spw", 3.0f); }
    public int calmWpm() { return calibrated() ? p.getInt("calm", 0) : 0; }
    public boolean calibrated() { return p.getInt("calmV", 0) == 3 && p.contains("calm"); }

    public void saveCalm(double spw, int calmWpm, int calmHr) {
        SharedPreferences.Editor e = p.edit().putFloat("spw", (float) spw).putInt("calm", calmWpm).putInt("calmV", 3);
        if (calmHr > 0) e.putInt("calmHr", calmHr);
        e.apply();
    }
    /** Your voice profile from the calm check: how loud you are at the wrist and your pitch range. */
    public void saveVoice(Analyzer a) {
        p.edit().putFloat("ownDb", (float) a.ownDb).putFloat("pLo", (float) a.pLo).putFloat("pHi", (float) a.pHi).apply();
    }
    public void applyVoice(Analyzer a) {
        if (!calibrated() || !p.contains("ownDb")) return;
        a.ownDb = p.getFloat("ownDb", 0); a.pLo = p.getFloat("pLo", 0); a.pHi = p.getFloat("pHi", 10000);
        a.levelTol = get("others");
    }
    public void resetCalm() { p.edit().remove("spw").remove("calm").remove("calmHr").apply(); }

    public static String fmt(int v, String unit) {
        switch (unit) {
            case "s": if (v == 0) return "Off"; return v >= 60 ? (v / 60) + ":" + String.format("%02d", v % 60) : v + " s";
            case "d": return String.format("%.1f s", v / 10.0);
            case "onoff": return v == 1 ? "On" : "Off";
            case "%": return v + "%";
            case "bpm": return v == 0 ? "Off" : "+" + v + " bpm";
            default: return v + " " + unit;
        }
    }
}
