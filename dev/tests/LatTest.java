import com.phonekb.PhoneKbClient;
import java.util.*;

/** Times the keyboard's send path while the PC side is frozen: this is the tap-to-send cost on the UI thread. */
public class LatTest {
    public static void main(String[] a) throws Exception {
        final Map<String, String> m = new HashMap<>();
        PhoneKbClient c = new PhoneKbClient(new PhoneKbClient.Store() {
            public String get(String k) { return m.get(k); }
            public void put(String k, String v) { m.put(k, v); }
            public void remove(String k) { m.remove(k); }
        }, (s, d) -> System.out.println("  state " + s), "e2e-device-1", "TestPhone", 48221, null);
        m.put("host", a[0]); m.put("port", a[1]); m.put("token", a[2]);
        c.start();
        Thread.sleep(2500);

        int n = 2000, ok = 0;
        long worst = 0, total = 0;
        for (int i = 0; i < n; i++) {
            long t0 = System.nanoTime();
            boolean r = c.sendText("x");
            long dt = System.nanoTime() - t0;
            if (r) ok++;
            if (dt > worst) worst = dt;
            total += dt;
        }
        System.out.printf("sendText: %d calls, %d accepted, mean %.1f us, worst %.1f us%n", n, ok, total / 1000.0 / n, worst / 1000.0);
        c.stop();
        Thread.sleep(200);
        System.exit(0);
    }
}
