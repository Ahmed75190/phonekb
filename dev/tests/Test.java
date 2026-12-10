import com.phonekb.PhoneKbClient;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Drives the real PhoneKbClient (the class the APK ships) against the real receiver code. */
public class Test {
    static class Store implements PhoneKbClient.Store {
        final Map<String, String> m = new LinkedHashMap<>();
        final String path;
        Store(String p) {
            path = p;
            try {
                for (String ln : java.nio.file.Files.readAllLines(new File(p).toPath())) {
                    int i = ln.indexOf('=');
                    if (i > 0) m.put(ln.substring(0, i), ln.substring(i + 1));
                }
            } catch (Exception ignored) {}
        }
        public String get(String k) { return m.get(k); }
        public void put(String k, String v) { m.put(k, v); save(); }
        public void remove(String k) { m.remove(k); save(); }
        void save() {
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            try { java.nio.file.Files.write(new File(path).toPath(), b.toString().getBytes("UTF-8")); } catch (Exception ignored) {}
        }
    }

    static final BlockingQueue<String> q = new LinkedBlockingQueue<>();
    static PhoneKbClient c;

    static String waitFor(String prefix, long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            String s = q.poll(200, TimeUnit.MILLISECONDS);
            if (s == null) continue;
            System.out.println("  state " + s);
            if (s.startsWith(prefix)) return s;
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        String mode = a[0];              // pair | resume | forget
        Store st = new Store("/tmp/e2e/store.txt");
        System.out.println("stored before start: host=" + st.get("host") + " token=" + (st.get("token") == null ? "none" : "yes"));
        c = new PhoneKbClient(st, (s, d) -> q.add(s + ":" + d), "e2e-device-1", "TestPhone", 48221, null);
        c.setClipListener(t -> System.out.println("  CLIP_FROM_PC [" + t + "]"));
        long t0 = System.currentTimeMillis();
        c.start();

        if (mode.equals("pair")) {
            waitFor("SEARCHING", 10000);
            System.out.println("discovery: host=" + st.get("host") + " port=" + st.get("port") + " after " + (System.currentTimeMillis() - t0) + " ms");
            waitFor("NEED_PAIR", 10000);
            c.pair(a[1]);
            System.out.println("connected=" + (waitFor("CONNECTED", 10000) != null) + " token=" + (st.get("token") == null ? "missing" : "stored"));
            System.out.println("sendText=" + c.sendText("hello") + " sendKey=" + c.sendKey("enter") + " sendClip=" + c.sendClip("from-phone"));
            Thread.sleep(1200);
            try (FileWriter w = new FileWriter("/tmp/e2e/clip.txt")) { w.write("from-pc"); }
            Thread.sleep(1500);
        } else if (mode.equals("resume")) {
            System.out.println("connected=" + (waitFor("CONNECTED", 12000) != null));
            System.out.println("sendText=" + c.sendText("after-restart"));
            Thread.sleep(800);
        } else {
            System.out.println("reached=" + (waitFor("NEED_PAIR", 15000) != null) + " token now=" + (st.get("token") == null ? "cleared" : "still stored"));
        }
        c.stop();
        Thread.sleep(300);
        System.out.println("END");
        System.exit(0);
    }
}
