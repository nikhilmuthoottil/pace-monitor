package coach.pace;

import android.content.SharedPreferences;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.*;

/** Checks the form sender with made up form ids and a local test server. Run: see tests/README.md. */
public class SenderTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

    static SharedPreferences prefs(Map<String, Object> m) {
        return new SharedPreferences() {
            public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
            public float getFloat(String k, float d) { return m.containsKey(k) ? (Float) m.get(k) : d; }
            public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
            public boolean contains(String k) { return m.containsKey(k); }
            public Editor edit() { return new Editor() {
                public Editor putInt(String k, int v) { m.put(k, v); return this; }
                public Editor putFloat(String k, float v) { m.put(k, v); return this; }
                public Editor putString(String k, String v) { m.put(k, v); return this; }
                public Editor remove(String k) { m.remove(k); return this; }
                public void apply() {} }; }
        };
    }

    static final String FAKE_ID = "1FAIpQLSfFAKEFAKEFAKEFAKEFAKEFAKEFAKEFAKEFAKEFAKEFAKE";
    static final String[] IDS = {"111111111", "222222222", "333333333", "444444444", "555555555", "666666666", "777777777"};

    static String fakePage() {
        String[] titles = {"Date", "Session length (minutes)", "Average pace (words per minute)", "Longest answer (seconds)",
                "Slow down buzzes", "Long answer buzzes", "Breathe buzzes"};
        StringBuilder q = new StringBuilder();
        for (int i = 0; i < 7; i++)
            q.append(i == 0 ? "" : ",").append("[").append(900000 + i).append(",\"").append(titles[i])
             .append("\",null,0,[[").append(IDS[i]).append(",null,0]],null,null,null,null,null,null,[null,\"").append(titles[i]).append("\"]]");
        return "<html><script>var FB_PUBLIC_LOAD_DATA_ = [null,[null,[" + q + "],null,null,null,null,null,null,\"Pace Monitor sessions\"]];</script></html>";
    }

    public static void main(String[] a) throws Exception {
        // 1. Reading links and pages
        StringBuilder pre = new StringBuilder("https://docs.google.com/forms/d/e/" + FAKE_ID + "/viewform?usp=pp_url");
        for (int i = 0; i < 7; i++) pre.append("&entry.").append(IDS[i]).append("=").append(i + 1);
        check(Sender.entriesInUrl(pre.toString()).equals(Arrays.asList(IDS)), "pre-filled link gives the 7 questions in order");
        check(Sender.entriesInPage(fakePage()).equals(Arrays.asList(IDS)), "form page gives the 7 questions in order");
        check(FAKE_ID.equals(Sender.formId(pre.toString())), "form id found in link");
        check(Sender.hostOk("https://forms.gle/abc") && Sender.hostOk("https://docs.google.com/forms/d/e/x/viewform"), "Google Form addresses allowed");
        check(!Sender.hostOk("http://docs.google.com/x") && !Sender.hostOk("https://evil.example/forms/d/e/x/") && !Sender.hostOk("https://docs.google.com.evil.example/"), "anything else refused");

        // 2. Pre-filled link saved without going online
        Map<String, Object> m = new HashMap<>();
        Sender s = new Sender(prefs(m));
        check(!s.isSet() && s.status().startsWith("Not set"), "nothing set at first: nothing is sent");
        s.queue(new String[]{"a", "b", "c", "d", "e", "f", "g"});
        check(!m.containsKey("pending"), "no form set: nothing is queued");
        String msg = s.setLink(pre.toString().replace("https://", ""));
        check(s.isSet() && msg.startsWith("Form saved"), "pre-filled link accepted: " + msg);
        check(m.get("formPost").equals("https://docs.google.com/forms/d/e/" + FAKE_ID + "/formResponse"), "sends to the form's own answer address");
        check(s.setLink("https://example.com/hello").startsWith("Could not reach") || !m.get("formPost").toString().contains("example"), "bad link refused, old form kept");
        check(m.get("formPost").toString().contains(FAKE_ID), "old form still set after bad link");

        check(Sender.hostOk("https://forms.gle/AbC123xyz"), "short code becomes a forms.gle link");

        // 3. Local test server: short link redirect, form page, and answers
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> bodies = new ArrayList<>();
        srv.createContext("/short", x -> { x.getResponseHeaders().add("Location", "/forms/d/e/" + FAKE_ID + "/viewform"); x.sendResponseHeaders(302, -1); x.close(); });
        srv.createContext("/forms/d/e/" + FAKE_ID + "/viewform", x -> { byte[] b = fakePage().getBytes(); x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); });
        srv.createContext("/answer", x -> { bodies.add(new String(x.getRequestBody().readAllBytes())); x.sendResponseHeaders(200, -1); x.close(); });
        srv.start();
        String base = "http://127.0.0.1:" + srv.getAddress().getPort();
        Sender.allowLocalForTests = true;
        String[] r = Sender.fetch(base + "/short");
        check(r[0].endsWith("/viewform") && Sender.entriesInPage(r[1]).size() == 7, "short link followed to the form page and read");

        Map<String, Object> m2 = new HashMap<>();
        Sender s2 = new Sender(prefs(m2));
        String msg2 = s2.setLink(base + "/short");
        check(msg2.startsWith("Form saved") && m2.get("formPost").equals("https://docs.google.com/forms/d/e/" + FAKE_ID + "/formResponse")
                && m2.get("formEntries").equals(String.join(",", IDS)), "short link: form read and saved with its 7 questions: " + msg2);
        // Use the fake answers address directly to test sending
        m2.put("formPost", base + "/answer"); m2.put("formEntries", String.join(",", IDS));
        String[] v = CoachServiceValues.sample();
        s2.queue(v);
        s2.queue(v);
        int left = s2.sendPending();
        check(left == 0 && bodies.size() == 2, "two sessions sent, none waiting");
        check(bodies.get(0).equals("entry.111111111=2026-12-18+16%3A30&entry.222222222=12.5&entry.333333333=148&entry.444444444=52&entry.555555555=3&entry.666666666=1&entry.777777777=2"),
                "exactly the 7 numbers sent: " + bodies.get(0));
        check(s2.status().startsWith("Last session"), "status says sent");
        srv.stop(0);

        // 4. Offline: kept and retried
        s2.queue(v);
        left = s2.sendPending();
        check(left == 1 && s2.status().startsWith("Not sent yet"), "offline: kept for later");
        s2.clear();
        check(!s2.isSet() && !m2.containsKey("pending"), "Stop sending removes the form and anything waiting");

        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}

/** Builds the values the same way the app does after a session. */
class CoachServiceValues {
    static String[] sample() {
        Coach c = new Coach(Coach.Mode.LISTEN, k -> 0, 0);
        c.longestTurn = 51.6f; c.slowDowns = 3; c.lands = 1; c.breathes = 1; c.heartBuzzes = 1;
        return Sender.formValues("2026-12-18 16:30", 750000, 148, c);
    }
}
