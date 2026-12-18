package coach.pace;

import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sends the numbers of each session to a Google Form that the user chooses on the watch.
 * The form link is stored only on this watch (app backup is off). Nothing is sent when no form is set.
 * Only these 7 numbers are ever sent: date, minutes, average pace, longest answer, and the three buzz counts.
 * No words, no audio.
 */
public class Sender {
    public static final int FIELDS = 7;
    static final String FORM_HOST = "docs.google.com", SHORT_HOST = "forms.gle";
    /** Only for the computer tests: lets them send to a local test server. */
    static boolean allowLocalForTests = false;

    final SharedPreferences p;
    public Sender(SharedPreferences p) { this.p = p; }

    public boolean isSet() { return !p.getString("formPost", "").isEmpty(); }

    public void clear() { p.edit().remove("formPost").remove("formEntries").remove("pending").remove("sendMsg").apply(); }

    /** What the screen shows under the setting. */
    public String status() {
        if (!isSet()) return "Not set. Nothing is sent.";
        String m = p.getString("sendMsg", "");
        return m.isEmpty() ? "Form set. Numbers are sent after each session." : m;
    }

    /**
     * Checks the link the user typed and remembers where to send. Runs off the main thread.
     * Returns a message for the screen.
     */
    public String setLink(String typed) {
        String link = typed == null ? "" : typed.trim().replace(" ", "");
        if (link.isEmpty()) { clear(); return "Not set. Nothing is sent."; }
        if (link.matches("[A-Za-z0-9_-]{6,40}")) link = SHORT_HOST + "/" + link;   // just the code after forms.gle/
        if (!link.startsWith("http")) link = "https://" + link;
        try {
            List<String> entries = entriesInUrl(link);
            String finalUrl = link, page = null;
            if (entries.size() < FIELDS) {
                String[] r = fetch(link);
                finalUrl = r[0]; page = r[1];
                entries = entriesInPage(page);
            }
            String id = formId(finalUrl);
            if (id == null && page != null) id = formId(page);
            if (id == null || !hostOk(finalUrl)) return "That is not a Google Form link. Nothing saved.";
            if (entries.size() < FIELDS) return "Could not read that form. It needs 7 short answer questions. Nothing saved.";
            StringBuilder e = new StringBuilder();
            for (int i = 0; i < FIELDS; i++) e.append(i == 0 ? "" : ",").append(entries.get(i));
            p.edit().putString("formPost", "https://" + FORM_HOST + "/forms/d/e/" + id + "/formResponse")
                    .putString("formEntries", e.toString()).remove("sendMsg").apply();
            return "Form saved. Numbers will be sent after each session.";
        } catch (Exception ex) {
            return "Could not reach that link. Check Wi-Fi and try again. Nothing saved.";
        }
    }

    /** Adds one session to the queue. Values in form order. */
    public void queue(String[] values) {
        if (!isSet() || values.length != FIELDS) return;
        StringBuilder row = new StringBuilder();
        for (int i = 0; i < FIELDS; i++) row.append(i == 0 ? "" : "\t").append(values[i].replace("\t", " ").replace("\n", " "));
        String old = p.getString("pending", "");
        String[] rows = old.isEmpty() ? new String[0] : old.split("\n");
        StringBuilder all = new StringBuilder(row);
        for (int i = 0; i < Math.min(rows.length, 49); i++) all.append("\n").append(rows[i]);   // keep at most 50 waiting
        p.edit().putString("pending", all.toString()).apply();
    }

    /** Tries to send everything waiting. Runs off the main thread. Returns how many are still waiting. */
    public int sendPending() {
        if (!isSet()) return 0;
        String old = p.getString("pending", "");
        if (old.isEmpty()) return 0;
        String[] rows = old.split("\n");
        String[] entries = p.getString("formEntries", "").split(",");
        List<String> left = new ArrayList<>();
        int sent = 0;
        for (int i = rows.length - 1; i >= 0; i--) {   // oldest first
            try { post(p.getString("formPost", ""), entries, rows[i].split("\t", -1)); sent++; }
            catch (Exception e) { left.add(0, rows[i]); }
        }
        StringBuilder rest = new StringBuilder();
        for (String r : left) rest.append(rest.length() == 0 ? "" : "\n").append(r);
        p.edit().putString("pending", rest.toString())
                .putString("sendMsg", left.isEmpty() ? "Last session's numbers sent to your form."
                        : "Not sent yet. The watch will try again when it is online.").apply();
        return left.size();
    }

    static String body(String[] entries, String[] values) throws Exception {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < FIELDS; i++)
            b.append(i == 0 ? "" : "&").append("entry.").append(entries[i]).append("=").append(URLEncoder.encode(values[i], "UTF-8"));
        return b.toString();
    }

    static void post(String url, String[] entries, String[] values) throws Exception {
        if (!hostOk(url) || entries.length != FIELDS || values.length != FIELDS) throw new Exception("bad");
        byte[] data = body(entries, values).getBytes("UTF-8");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try {
            try (OutputStream o = c.getOutputStream()) { o.write(data); }
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
        } finally { c.disconnect(); }
    }

    /** Fetches a page, following redirects (forms.gle goes to docs.google.com). Returns {final address, page}. */
    static String[] fetch(String url) throws Exception {
        String u = url;
        for (int hop = 0; hop < 5; hop++) {
            if (!hostOk(u)) throw new Exception("host");
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false);
            try {
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) { u = new URL(new URL(u), c.getHeaderField("Location")).toString(); continue; }
                if (code != 200) throw new Exception("HTTP " + code);
                try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] b = new byte[16384]; int r;
                    while ((r = in.read(b)) > 0) { out.write(b, 0, r); if (out.size() > 3_000_000) break; }
                    return new String[]{u, out.toString("UTF-8")};
                }
            } finally { c.disconnect(); }
        }
        throw new Exception("too many redirects");
    }

    static boolean hostOk(String url) {
        try {
            URL u = new URL(url);
            String h = u.getHost();
            if (allowLocalForTests && (h.equals("127.0.0.1") || h.equals("localhost"))) return true;
            return u.getProtocol().equals("https") && (h.equals(FORM_HOST) || h.equals(SHORT_HOST));
        } catch (Exception e) { return false; }
    }

    static String formId(String s) {
        Matcher m = Pattern.compile("/forms/d/e/([A-Za-z0-9_-]{20,})/").matcher(s);
        return m.find() ? m.group(1) : null;
    }

    /** A pre-filled link already lists the questions in order: entry.123=... */
    static List<String> entriesInUrl(String url) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("[?&]entry\\.(\\d+)=").matcher(url);
        while (m.find()) if (!out.contains(m.group(1))) out.add(m.group(1));
        return out;
    }

    /** The form page lists each question's answer field as [[number,null,... in question order. */
    static List<String> entriesInPage(String page) {
        List<String> out = new ArrayList<>();
        int start = page.indexOf("FB_PUBLIC_LOAD_DATA_");
        if (start < 0) return out;
        Matcher m = Pattern.compile("\\[\\[(\\d{5,12}),null,").matcher(page.substring(start));
        while (m.find()) if (!out.contains(m.group(1))) out.add(m.group(1));
        return out;
    }

    /** The 7 numbers in form order: date, minutes, average pace, longest answer, slow down, long answer, breathe. */
    public static String[] formValues(String date, long ms, int avg, Coach c) {
        return new String[]{date, String.format(java.util.Locale.UK, "%.1f", ms / 60000.0), String.valueOf(avg),
                String.valueOf(Math.round(c.longestTurn)), String.valueOf(c.slowDowns), String.valueOf(c.lands),
                String.valueOf(c.breathes + c.heartBuzzes)};
    }
}
