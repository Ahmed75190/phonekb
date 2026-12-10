import com.phonekb.PhoneKbClient;
import java.util.*;
public class ClipTest {
    public static void main(String[] a) throws Exception {
        final Map<String,String> m = new HashMap<>();
        PhoneKbClient c = new PhoneKbClient(new PhoneKbClient.Store() {
            public String get(String k) { return m.get(k); }
            public void put(String k, String v) { m.put(k, v); }
            public void remove(String k) { m.remove(k); }
        }, (s, d) -> System.out.println("  state " + s), "e2e-device-1", "TestPhone", 48221, null);
        m.put("host", a[0]); m.put("port", a[1]); m.put("token", a[2]);
        c.start();
        Thread.sleep(2500);
        System.out.println("sendClip=" + c.sendClip("hello-from-phone"));
        Thread.sleep(1200);
        c.stop();
        Thread.sleep(200);
        System.exit(0);
    }
}
