import com.phonekb.PhoneKbClient;
import java.io.*;
import java.util.*;

/** JVM test driver: runs the real PhoneKbClient and takes commands on stdin. */
public class CliClient {
    public static void main(String[] a) throws Exception {
        final Map<String, String> mem = new HashMap<String, String>();
        File persist = new File(a[1]);
        if (persist.exists()) for (String l : java.nio.file.Files.readAllLines(persist.toPath())) { String[] kv = l.split("=", 2); if (kv.length == 2) mem.put(kv[0], kv[1]); }
        final PhoneKbClient.Store st = new PhoneKbClient.Store() {
            public synchronized String get(String k) { return mem.get(k); }
            public synchronized void put(String k, String v) { mem.put(k, v); save(); }
            public synchronized void remove(String k) { mem.remove(k); save(); }
            void save() { try (PrintWriter w = new PrintWriter(persist)) { for (Map.Entry<String, String> e : mem.entrySet()) w.println(e.getKey() + "=" + e.getValue()); } catch (IOException e) {} }
        };
        PhoneKbClient c = new PhoneKbClient(st, new PhoneKbClient.Listener() {
            public void onState(PhoneKbClient.State s, String d) { System.out.println("STATE " + s + " " + d); System.out.flush(); }
        }, "test-device-1", "Test Phone", Integer.parseInt(a[0]), Arrays.asList("127.0.0.1"));
        c.setClipListener(new PhoneKbClient.ClipListener() { public void onClip(String t) { System.out.println("CLIP " + java.util.Base64.getEncoder().encodeToString(t.getBytes(java.nio.charset.StandardCharsets.UTF_8))); System.out.flush(); } });
        c.start();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        String l;
        while ((l = in.readLine()) != null) {
            String[] p = l.split(" ", 2);
            if (p[0].equals("pair")) c.pair(p[1]);
            else if (p[0].equals("text")) System.out.println("SENT " + c.sendText(p[1]));
            else if (p[0].equals("key")) { String[] k = p[1].split(" "); System.out.println("SENT " + c.sendKey(k[0], Arrays.copyOfRange(k, 1, k.length))); }
            else if (p[0].equals("clipb64")) System.out.println("SENT " + c.sendClip(new String(java.util.Base64.getDecoder().decode(p[1]), java.nio.charset.StandardCharsets.UTF_8)));
            else if (p[0].equals("textb64")) System.out.println("SENT " + c.sendText(new String(java.util.Base64.getDecoder().decode(p[1]), java.nio.charset.StandardCharsets.UTF_8)));
            else if (p[0].equals("qr")) System.out.println("QR " + c.pairFromUri(p[1]));
            else if (p[0].equals("quit")) break;
            System.out.flush();
        }
        c.stop();
    }
}
