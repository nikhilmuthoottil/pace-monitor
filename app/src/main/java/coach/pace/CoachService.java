package coach.pace;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Listens to the watch microphone and runs the coaching rules.
 * No audio is stored or sent anywhere; only numbers are kept.
 */
public class CoachService extends Service implements SensorEventListener {

    public static volatile boolean running = false;
    public static volatile Coach coach;          // live values for the screen
    public static volatile Analyzer analyzer;
    public static volatile int heartRate = 0, hrStart = 0, hrPeak = 0;
    public static volatile String lastSummary = "";
    private static long hrSum = 0, hrCount = 0;
    public static volatile String lastCalibration = "";
    public static volatile long endedAt = 0;

    static final int RATE = 16000, FRAME = 160;
    static final String CH = "coach";

    private Thread worker;
    private volatile boolean stop;
    private PowerManager.WakeLock wake;
    private SensorManager sensors;

    public static SharedPreferences prefs(Context c) { return c.getSharedPreferences("pace", MODE_PRIVATE); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (running) return START_NOT_STICKY;
        Coach.Mode mode = Coach.Mode.valueOf(intent != null && intent.hasExtra("mode") ? intent.getStringExtra("mode") : "LISTEN");

        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Nikhil Pace Monitor", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CH)
                .setContentTitle("Nikhil Pace Monitor is listening")
                .setContentText("Tap to open")
                .setSmallIcon(R.drawable.ic_fg)
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);

        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pace:listen");
        wake.acquire(3 * 60 * 60 * 1000L);

        sensors = getSystemService(SensorManager.class);
        Sensor hr = sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE);
        heartRate = 0; hrStart = 0; hrPeak = 0; hrSum = 0; hrCount = 0;
        if (hr != null) {
            try { sensors.registerListener(this, hr, SensorManager.SENSOR_DELAY_NORMAL); } catch (SecurityException ignored) {}
        }

        Settings s = new Settings(prefs(this));
        long now = SystemClock.elapsedRealtime();
        Analyzer a = new Analyzer(now);
        a.syllablesPerWord = s.syllablesPerWord();
        a.pauseMinMs = s.get("pauseMin") * 100L;
        a.realPauseMs = s.get("realPause") * 100L;
        if (mode == Coach.Mode.CALIBRATE) a.learning = true; else s.applyVoice(a);
        analyzer = a;
        coach = new Coach(mode, s::get, now);
        running = true; stop = false;
        worker = new Thread(() -> listen(s), "pace-listen");
        worker.start();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        stop = true;
        if (worker != null) try { worker.join(1500); } catch (InterruptedException ignored) {}
        if (sensors != null) sensors.unregisterListener(this);
        if (wake != null && wake.isHeld()) wake.release();
        running = false;
        super.onDestroy();
    }

    @Override public void onSensorChanged(SensorEvent e) {
        int v = Math.round(e.values[0]);
        if (v <= 0) return;
        heartRate = v;
        if (hrStart == 0) hrStart = v;
        if (v > hrPeak) hrPeak = v;
        hrSum += v; hrCount++;
    }
    @Override public void onAccuracyChanged(Sensor s, int a) {}

    private void buzz(long[] pattern) { vibrate(this, pattern); }

    /** Full strength, sent as an alarm so Do Not Disturb or touch settings do not silence it. */
    static void vibrate(Context ctx, long[] pattern) {
        try {
            Vibrator v = ctx.getSystemService(VibratorManager.class).getDefaultVibrator();
            int[] amp = new int[pattern.length];
            for (int i = 0; i < amp.length; i++) amp[i] = i % 2 == 1 ? 255 : 0;
            VibrationEffect e = VibrationEffect.createWaveform(pattern, amp, -1);
            if (android.os.Build.VERSION.SDK_INT >= 33)
                v.vibrate(e, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM));
            else
                v.vibrate(e, new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build());
        } catch (Exception ignored) {}
    }

    private void listen(Settings s) {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, FRAME * 40));
            rec.startRecording();
        } catch (Exception e) {
            coach.message = "Microphone not available";
            stopSelf();
            return;
        }

        Analyzer a = analyzer; Coach c = coach;
        short[] buf = new short[FRAME];
        int tickFrames = 0;
        int sens = s.get("sens");
        while (!stop) {
            int n = rec.read(buf, 0, FRAME);
            if (n <= 0) continue;
            long now = SystemClock.elapsedRealtime();
            a.frame(buf, n, now, sens);
            if (++tickFrames < 25) continue;   // about 4 times a second
            tickFrames = 0;
            c.heartRate = heartRate;
            Coach.Alert alert = c.tick(a, now);
            if (alert != null && s.get("buzz") == 1) buzz(alert.buzz);
        }
        try { rec.stop(); } catch (Exception ignored) {}
        rec.release();
        finish(s, a, c, SystemClock.elapsedRealtime());
        if (!stop) stopSelf();
    }

    /** Builds the summary and saves the session. */
    private void finish(Settings s, Analyzer a, Coach c, long now) {
        long ms = c.elapsed(now);
        if (c.mode == Coach.Mode.CALIBRATE) {
            int words = s.get("calWords");
            if (a.peaksTotal > 20 && a.speechMsTotal > 20000) {
                double spw = Math.max(0.8, Math.min(12.0, (double) a.peaksTotal / words));
                // Calm pace is your average live pace during the reading, rescaled to the new calibration,
                // so it is measured exactly the same way as the pace it is compared with later.
                int calm = (int) Math.round(c.avgPace() * a.syllablesPerWord / spw);
                if (calm < 60) calm = (int) Math.round(words / (Math.max(15000, a.speechMsTotal) / 60000.0));
                int calmHr = hrCount > 0 ? (int) (hrSum / hrCount) : 0;
                s.saveCalm(spw, calm, calmHr);
                if (a.buildProfile()) s.saveVoice(a);
                lastCalibration = String.format(Locale.UK, "Calm check done. The watch has learned your voice.\nSlow down buzz above %d.", s.get("fast"))
                        + (calmHr > 0 ? String.format(Locale.UK, "\nCalm heart: %d bpm. Buzz above %d.", calmHr, calmHr + s.get("hrRise")) : "");
            } else {
                lastCalibration = String.format(Locale.UK, "Not saved. The watch heard only %d seconds of your voice. Tap Start and read the whole passage out loud, then tap Stop.", a.speechMsTotal / 1000);
            }
            lastSummary = lastCalibration;
            endedAt = System.currentTimeMillis();
            return;
        }
        if (a.speechMsTotal < 5000) {
            lastSummary = "Not enough speech for a summary.";
            endedAt = System.currentTimeMillis();
            return;
        }
        int score = c.score();
        int avg = c.avgPace();
        SharedPreferences p = prefs(this);
        String hist = p.getString("history", "");
        int lastScore = -1;
        if (!hist.isEmpty()) {
            String[] f = hist.split("\n")[0].split(",");
            try { lastScore = Integer.parseInt(f[f.length - 1]); } catch (Exception ignored) {}
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Session ").append(Settings.fmt((int) (ms / 1000), "s")).append("\n");
        sb.append("Score ").append(score);
        if (lastScore >= 0) { int d = score - lastScore; sb.append(d >= 0 ? " (up " + d : " (down " + (-d)).append(" on last)"); }
        sb.append("\nAverage pace ").append(avg).append(" wpm");
        if (s.calibrated()) sb.append(" (calm ").append(s.calmWpm()).append(")");
        sb.append("\nFastest ").append(c.fastest).append(" wpm");
        sb.append("\nSlow down buzzes ").append(c.slowDowns);
        sb.append("\nLand the point buzzes ").append(c.lands);
        sb.append("\nBreathe buzzes ").append(c.breathes + c.heartBuzzes);
        sb.append("\nLongest talking in one go ").append(Math.round(c.longestTurn)).append(" s");
        sb.append("\nLongest without a breath ").append(Math.round(c.longestRun)).append(" s");
        if (hrStart > 0) sb.append("\nHeart ").append(hrStart).append(" to ").append(hrPeak).append(" bpm");
        lastSummary = sb.toString();

        String date = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.UK).format(new Date());
        String row = date + "," + (ms / 1000) + "," + avg + "," + c.fastest + "," + c.slowDowns + "," + (c.breathes + c.heartBuzzes) + "," + c.lands + "," + Math.round(c.longestTurn) + "," + score;
        String[] old = hist.isEmpty() ? new String[0] : hist.split("\n");
        StringBuilder nh = new StringBuilder(row);
        for (int i = 0; i < Math.min(old.length, 199); i++) nh.append("\n").append(old[i]);
        p.edit().putString("history", nh.toString()).apply();
        endedAt = System.currentTimeMillis();

        // Numbers only, to the user's own form, if one is set on this watch.
        Sender snd = new Sender(p);
        if (snd.isSet()) {
            snd.queue(Sender.formValues(date, ms, avg, c));
            new Thread(snd::sendPending, "pace-send").start();
        }
    }
}
