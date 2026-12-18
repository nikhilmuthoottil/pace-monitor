package coach.pace;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    static final int BG = 0xFF14183A, CALM = 0xFF8FC2FF, INK = 0xFFEEF0FF, MUTE = 0xFFA7ACD6, CARD = 0xFF2E3466;
    static final int GREEN = 0xFF4CC38A, AMBER = 0xFFF2B33D, RED = 0xFFFF6B4A;

    static final String PASSAGE = "Good morning, and thank you for having me. I would like to tell you about my background and why this role interests me. "
            + "For the last few years I have worked on customer experience, helping teams understand what people need and where journeys break. "
            + "I enjoy turning research into clear decisions that a whole team can act on. In my current role I lead projects from the first interview to the final design. "
            + "What I value most is honest feedback, steady progress and work that makes life easier for real customers. I am excited to learn more about your team.";

    private final Handler h = new Handler(Looper.getMainLooper());
    private Settings st;
    private View bar;
    private TextView wpmTv, overallTv, msgTv, infoTv, summaryTv, historyTv, passageTv;
    private Button go, redo, updBtn;
    private Updater.Info update;
    private TextView calmTv;
    private LinearLayout root;
    private Coach.Mode mode = Coach.Mode.LISTEN;
    private boolean wasRunning;
    private final java.util.Map<String, TextView> values = new java.util.HashMap<>();

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextColor(fg); b.setTextSize(14);
        GradientDrawable d = new GradientDrawable(); d.setColor(bg); d.setCornerRadius(dp(30));
        b.setBackground(d); b.setMinHeight(dp(46));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6); b.setLayoutParams(lp);
        return b;
    }

    private void stepper(Object[] s, LinearLayout parent) {
        String key = (String) s[0], label = (String) s[1], unit = (String) s[6];
        int step = (Integer) s[3], min = (Integer) s[4], max = (Integer) s[5];
        TextView l = text(label, 12, MUTE, false); l.setPadding(0, dp(8), 0, 0);
        parent.addView(l);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER);
        Button minus = button("−", CARD, INK), plus = button("+", CARD, INK);
        TextView val = text("", 16, INK, true);
        LinearLayout.LayoutParams side = new LinearLayout.LayoutParams(dp(50), dp(46));
        minus.setLayoutParams(side); plus.setLayoutParams(side);
        val.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(minus); row.addView(val); row.addView(plus);
        parent.addView(row);
        values.put(key, val);
        Runnable show = () -> { val.setText(Settings.fmt(st.get(key), unit)); showCalm(); };
        minus.setOnClickListener(v -> { st.set(key, Math.max(min, st.get(key) - step)); show.run(); });
        plus.setOnClickListener(v -> { st.set(key, Math.min(max, st.get(key) + step)); show.run(); });
        if (unit.equals("onoff")) { minus.setText("Off"); plus.setText("On"); }
        show.run();
    }

    private void refreshValues() {
        for (Object[] s : Settings.ALL) {
            TextView v = values.get((String) s[0]);
            if (v != null) v.setText(Settings.fmt(st.get((String) s[0]), (String) s[6]));
        }
        showCalm();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        st = new Settings(CoachService.prefs(this));
        mode = st.calibrated() ? Coach.Mode.LISTEN : Coach.Mode.CALIBRATE;

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(26), dp(22), dp(26), dp(56));
        sv.addView(root);
        setContentView(sv);

        bar = new View(this);
        GradientDrawable bd = new GradientDrawable(); bd.setColor(GREEN); bd.setCornerRadius(dp(6));
        bar.setBackground(bd);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(110), dp(12));
        blp.bottomMargin = dp(6); bar.setLayoutParams(blp);
        root.addView(bar);

        msgTv = text("Ready", 17, INK, true); root.addView(msgTv);
        wpmTv = text("0", 40, CALM, true); root.addView(wpmTv);
        overallTv = text("words per minute", 11, MUTE, false); root.addView(overallTv);
        infoTv = text("", 12, MUTE, false); root.addView(infoTv);


        go = button("Start", CALM, BG);
        go.setOnClickListener(v -> toggle());
        root.addView(go);
        redo = button("Redo calm check", CARD, INK);
        redo.setOnClickListener(v -> { if (!CoachService.running) { mode = Coach.Mode.CALIBRATE; summaryTv.setText(""); showMode(); } });
        root.addView(redo);
        updBtn = button("Update the app", CALM, BG);
        updBtn.setVisibility(View.GONE);
        updBtn.setOnClickListener(v -> startUpdate());
        root.addView(updBtn);

        passageTv = text("", 12, INK, false);
        passageTv.setGravity(Gravity.START);
        passageTv.setPadding(0, dp(8), 0, 0);
        root.addView(passageTv);

        summaryTv = text("", 13, INK, false);
        summaryTv.setGravity(Gravity.START);
        summaryTv.setPadding(0, dp(10), 0, dp(4));
        root.addView(summaryTv);

        calmTv = text("", 12, CALM, false);
        calmTv.setPadding(0, dp(6), 0, 0);
        root.addView(calmTv);

        TextView hh = text("Past sessions", 14, INK, true); hh.setPadding(0, dp(14), 0, 0);
        root.addView(hh);
        historyTv = text("", 11, MUTE, false);
        historyTv.setGravity(Gravity.START);
        root.addView(historyTv);

        TextView sh = text("Settings", 14, INK, true); sh.setPadding(0, dp(14), 0, 0);
        root.addView(sh);
        for (Object[] s : Settings.ALL) if ((Boolean) s[7]) stepper(s, root);
        formSetting();
        LinearLayout more = new LinearLayout(this);
        more.setOrientation(LinearLayout.VERTICAL);
        more.setGravity(Gravity.CENTER_HORIZONTAL);
        more.setVisibility(View.GONE);
        Button moreBtn = button("More settings", CARD, INK);
        moreBtn.setOnClickListener(v -> {
            boolean show = more.getVisibility() != View.VISIBLE;
            more.setVisibility(show ? View.VISIBLE : View.GONE);
            moreBtn.setText(show ? "Hide more settings" : "More settings");
        });
        root.addView(moreBtn);
        root.addView(more);
        for (Object[] s : Settings.ALL) if (!(Boolean) s[7]) stepper(s, more);
        Button test = button("Test the three vibrations", CARD, INK);
        test.setOnClickListener(v -> testBuzz());
        root.addView(test);
        root.addView(text("No audio and no words are saved or sent. The app goes online only to look for its own updates on GitHub and, if you set a form, to send the 7 session numbers to it.", 11, MUTE, false));

        showMode();
        showHistory();
    }

    private TextView formStatus;

    /** One setting: where to send the session numbers. Stored only on this watch. Empty means nothing is sent. */
    private void formSetting() {
        Sender snd = new Sender(CoachService.prefs(this));
        TextView l = text("Send session numbers to", 12, MUTE, false); l.setPadding(0, dp(10), 0, 0);
        root.addView(l);
        formStatus = text(snd.status(), 12, INK, false);
        root.addView(formStatus);
        EditText in = new EditText(this);
        in.setHint("forms.gle/...");
        in.setSingleLine(true);
        in.setTextColor(INK); in.setHintTextColor(MUTE); in.setTextSize(13);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        in.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(in);
        Button save = button("Save form link", CARD, INK);
        Button clear = button("Stop sending", CARD, INK);
        clear.setVisibility(snd.isSet() ? View.VISIBLE : View.GONE);
        save.setOnClickListener(v -> {
            String typed = in.getText().toString();
            if (typed.trim().isEmpty()) return;
            formStatus.setText("Checking the form");
            new Thread(() -> {
                String msg = snd.setLink(typed);
                h.post(() -> {
                    formStatus.setText(msg);
                    if (snd.isSet()) in.setText("");
                    clear.setVisibility(snd.isSet() ? View.VISIBLE : View.GONE);
                });
            }).start();
        });
        clear.setOnClickListener(v -> { snd.clear(); formStatus.setText(snd.status()); clear.setVisibility(View.GONE); });
        root.addView(save);
        root.addView(clear);
    }

    private void testBuzz() {
        new Thread(() -> {
            try {
                Vibrator vib = getSystemService(VibratorManager.class).getDefaultVibrator();
                for (Coach.Alert a : Coach.Alert.values()) {
                    h.post(() -> msgTv.setText(a.text));
                    CoachService.vibrate(MainActivity.this, a.buzz);
                    Thread.sleep(2800);
                }
                h.post(() -> msgTv.setText("Ready"));
            } catch (Exception ignored) {}
        }).start();
    }

    private void showMode() {
        boolean cal = mode == Coach.Mode.CALIBRATE;
        if (!CoachService.running) {
            infoTv.setText(cal ? "Calm check: tap Start, read ALL of the passage below out loud at your calm pace, then tap Stop."
                               : "Tap Start before you speak. Tap Stop when you finish.");
            go.setText(cal ? "Start calm check" : "Start");
        }
        passageTv.setText(cal ? "Read this in your normal interview voice, in the room you use for interviews. The watch learns your voice from it.\n\n" + PASSAGE : "");
        passageTv.setVisibility(cal ? View.VISIBLE : View.GONE);
        redo.setVisibility(cal || !st.calibrated() ? View.GONE : View.VISIBLE);
    }

    private void showCalm() {
        if (calmTv == null) return;
        if (!st.calibrated()) { calmTv.setText("Do a Calm check first, so the watch learns your calm pace."); return; }
        String t = "Voice learned. Slow down buzz above " + st.get("fast") + ".";
        int hr = st.get("calmHr");
        if (hr > 0 && st.get("hrRise") > 0) t += "\nCalm heart " + hr + ". Buzz above " + (hr + st.get("hrRise")) + ".";
        calmTv.setText(t);
    }

    private void showHistory() {
        String hist = CoachService.prefs(this).getString("history", "");
        if (hist.isEmpty()) { historyTv.setText("None yet."); return; }
        StringBuilder sb = new StringBuilder();
        String[] rows = hist.split("\n");
        for (int i = 0; i < Math.min(8, rows.length); i++) {
            String[] f = rows[i].split(",");
            if (f.length < 7) continue;
            sb.append(f[0].substring(5)).append("  ").append(f[2]).append(" wpm  score ").append(f[f.length - 1]).append("\n");
        }
        historyTv.setText(sb.toString().trim());
    }

    private void toggle() {
        if (CoachService.running) { stopService(new Intent(this, CoachService.class)); return; }
        // Ask only for what is missing, so heart rate is asked for even after an update.
        java.util.List<String> need = new java.util.ArrayList<>();
        String heart = android.os.Build.VERSION.SDK_INT >= 36 ? "android.permission.health.READ_HEART_RATE" : Manifest.permission.BODY_SENSORS;
        for (String p : new String[]{Manifest.permission.RECORD_AUDIO, heart, Manifest.permission.POST_NOTIFICATIONS})
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED && !getSharedPreferences("pace", MODE_PRIVATE).getBoolean("asked_" + p, false)
                    || p.equals(Manifest.permission.RECORD_AUDIO) && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (!need.isEmpty()) {
            android.content.SharedPreferences.Editor e = getSharedPreferences("pace", MODE_PRIVATE).edit();
            for (String p : need) e.putBoolean("asked_" + p, true);
            e.apply();
            requestPermissions(need.toArray(new String[0]), 1);
            return;
        }
        startCoach();
    }

    private void startCoach() {
        summaryTv.setText(""); passageTv.setVisibility(mode == Coach.Mode.CALIBRATE ? View.VISIBLE : View.GONE);
        Intent i = new Intent(this, CoachService.class).putExtra("mode", mode.name());
        startForegroundService(i);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startCoach();
        else msgTv.setText("Microphone permission needed");
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean on = CoachService.running;
            Coach c = CoachService.coach;
            Analyzer a = CoachService.analyzer;
            if (on && c != null && a != null) {
                long now = SystemClock.elapsedRealtime();
                int col = c.level == 2 ? RED : c.level == 1 ? AMBER : GREEN;
                ((GradientDrawable) bar.getBackground()).setColor(col);
                msgTv.setText(c.message);
                wpmTv.setText(String.valueOf(c.speakingWpm));
                overallTv.setText(c.mode == Coach.Mode.CALIBRATE ? "calm check" : "words per minute  ·  buzz above " + c.liveFast);
                long el = c.elapsed(now) / 1000;
                String info = Settings.fmt((int) el, "s").replace(" s", "s") + "  ·  no pause " + Math.round(a.runSeconds(now)) + "s";
                if (CoachService.heartRate > 0) info += "  ·  heart " + CoachService.heartRate;
                if (c.mode == Coach.Mode.LISTEN) { int h = a.hearing(); info += h == 1 ? "\nHearing: you" : h == 2 ? "\nHearing: other voice (ignored)" : "\nHearing: quiet"; }
                infoTv.setText(info);
            } else {
                ((GradientDrawable) bar.getBackground()).setColor(CARD);
            }
            if (on) go.setText("Stop");
            ((GradientDrawable) go.getBackground()).setColor(on ? RED : CALM);
            go.setTextColor(on ? Color.WHITE : BG);
            redo.setAlpha(on ? 0.4f : 1f);
            if (wasRunning && !on) {
                h.postDelayed(() -> {
                    summaryTv.setText(CoachService.lastSummary);
                    msgTv.setText(mode == Coach.Mode.CALIBRATE ? "Calm check saved" : "Session saved");
                    if (st.calibrated()) mode = Coach.Mode.LISTEN;
                    showMode(); showHistory();
                    showCalm();
                    h.postDelayed(() -> { if (formStatus != null) formStatus.setText(new Sender(CoachService.prefs(MainActivity.this)).status()); }, 5000);
                }, 600);
            }
            wasRunning = on;
            h.postDelayed(this, 250);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        wasRunning = CoachService.running;
        if (!wasRunning && CoachService.endedAt > 0) { summaryTv.setText(CoachService.lastSummary); showHistory(); }
        refreshValues(); h.post(tick);
        String um = CoachService.prefs(this).getString("updateMsg", null);
        if (um != null) { msgTv.setText(um); CoachService.prefs(this).edit().remove("updateMsg").apply(); }
        checkForUpdate();
        Sender snd = new Sender(CoachService.prefs(this));
        if (snd.isSet() && !CoachService.running) new Thread(() -> {
            snd.sendPending();
            h.post(() -> { if (formStatus != null) formStatus.setText(snd.status()); });
        }).start();
        else if (formStatus != null) formStatus.setText(snd.status());
    }

    private int myVersion() {
        try { return (int) getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode(); }
        catch (Exception e) { return Integer.MAX_VALUE; }
    }

    /** Looks for a new version on GitHub when the app opens, at most once an hour, never while listening. */
    private void checkForUpdate() {
        if (getIntent() != null && getIntent().getBooleanExtra("testInstall", false)) {   // used only by the emulator test
            getIntent().removeExtra("testInstall");
            java.io.File f = new java.io.File(getFilesDir(), "test-update.apk");
            new Thread(() -> { try { Updater.installFile(this, f); } catch (Exception e) { h.post(() -> msgTv.setText("Test install failed: " + e.getMessage())); } }).start();
            return;
        }
        android.content.SharedPreferences p = CoachService.prefs(this);
        long last = p.getLong("lastUpdateCheck", 0);
        if (CoachService.running || System.currentTimeMillis() - last < 3600000L && update == null) return;
        p.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
        int mine = myVersion();
        new Thread(() -> {
            Updater.Info i = Updater.check(mine);
            h.post(() -> {
                update = i;
                if (i != null) { updBtn.setText("Update the app" + (i.notes.isEmpty() ? "" : "\n" + i.notes)); updBtn.setVisibility(View.VISIBLE); }
                else updBtn.setVisibility(View.GONE);
            });
        }).start();
    }

    private void startUpdate() {
        if (update == null || CoachService.running) return;
        if (!Updater.allowedOrAsk(this)) { msgTv.setText("Turn on the switch, come back, tap Update again"); return; }
        msgTv.setText("Downloading update");
        Updater.Info i = update;
        new Thread(() -> {
            try { Updater.install(this, i); h.post(() -> msgTv.setText("Tap Install on the next screen")); }
            catch (Exception e) { h.post(() -> msgTv.setText("Update failed. Check Wi-Fi and try again.")); }
        }).start();
    }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
}
