import com.phonekb.PhoneKbClient;

/** Checks the QR parsing the app uses for the pairing QR. */
public class PairTest {
    static int pass = 0, fail = 0;
    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (ok) pass++; else fail++;
    }
    public static void main(String[] a) {
        PhoneKbClient.PairInfo p = PhoneKbClient.parsePairUri("phonekb://pair?c=123456&p=48222&h=192.168.1.5,10.0.0.7");
        check("valid uri parsed", p != null);
        check("code", p != null && "123456".equals(p.code));
        check("port", p != null && p.port == 48222);
        check("two hosts", p != null && p.hosts.size() == 2 && p.hosts.get(0).equals("192.168.1.5"));

        check("wrong scheme rejected", PhoneKbClient.parsePairUri("https://example.com/?c=1") == null);
        check("no port rejected", PhoneKbClient.parsePairUri("phonekb://pair?c=123456&h=1.2.3.4") == null);
        check("port out of range rejected", PhoneKbClient.parsePairUri("phonekb://pair?c=123456&p=70000&h=1.2.3.4") == null);
        check("no host rejected", PhoneKbClient.parsePairUri("phonekb://pair?c=123456&p=48222&h=") == null);
        check("non numeric code rejected", PhoneKbClient.parsePairUri("phonekb://pair?c=12ab56&p=48222&h=1.2.3.4") == null);
        check("short code rejected", PhoneKbClient.parsePairUri("phonekb://pair?c=123&p=48222&h=1.2.3.4") == null);
        check("null rejected", PhoneKbClient.parsePairUri(null) == null);

        // the exact URI shape the receiver prints
        PhoneKbClient.PairInfo real = PhoneKbClient.parsePairUri("phonekb://pair?c=681724&p=48222&h=172.20.178.237");
        check("receiver-style uri", real != null && real.hosts.size() == 1 && "172.20.178.237".equals(real.hosts.get(0)) && real.port == 48222);
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
