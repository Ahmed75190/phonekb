package com.phonekb;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** The settings screen: reachable from the gear in the keyboard's top strip and from the app itself. */
public class SettingsActivity extends AppCompatActivity implements SettingsView.Cb {
    private SettingsView sv;
    private KbHub hub;
    private final Handler h = new Handler(Looper.getMainLooper());
    private ActivityResultLauncher<String> saveFile;
    private ActivityResultLauncher<String[]> openFile;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        hub = KbHub.get(this);
        sv = new SettingsView(this, hub, this);
        setContentView(sv.build());
        saveFile = registerForActivityResult(new ActivityResultContracts.CreateDocument("text/plain"), new ActivityResultCallback<Uri>() {
            @Override public void onActivityResult(Uri uri) { if (uri != null) write(uri); }
        });
        openFile = registerForActivityResult(new ActivityResultContracts.OpenDocument(), new ActivityResultCallback<Uri>() {
            @Override public void onActivityResult(Uri uri) { if (uri != null) read(uri); }
        });
    }

    @Override protected void onStart() { super.onStart(); hub.acquire(); sv.refresh(); scan(); }

    @Override protected void onStop() { super.onStop(); hub.release(); }

    @Override public void changed(String key) { /* every control writes its own value */ }

    @Override public void action(String id) {
        if (id.equals("forget")) { hub.forgetPc(); sv.refresh(); toast(getString(R.string.msg_forgot)); }
        else if (id.equals("clearwords")) { hub.words.clear(); sv.refresh(); toast(getString(R.string.msg_words_cleared)); }
        else if (id.equals("export")) saveFile.launch("phonekb-settings.txt");
        else if (id.equals("import")) openFile.launch(new String[]{"text/plain", "application/octet-stream", "*/*"});
        else if (id.equals("scan")) scan();
        else if (id.equals("auto")) { hub.pickPc(null, 0); sv.refresh(); }
        else if (id.startsWith("pick:")) {
            String[] p = id.substring(5).split(":");
            if (p.length == 2) {
                try { hub.pickPc(p[0], Integer.parseInt(p[1])); } catch (NumberFormatException ignored) {}
                sv.refresh();
            }
        }
    }

    /** Listens for every receiver on the network, off the main thread. */
    private void scan() {
        new Thread(new Runnable() { public void run() {
            try { hub.scanNow(); } catch (RuntimeException ignored) {}
            h.post(new Runnable() { public void run() { if (sv != null) sv.refresh(); } });
        } }, "phonekb-scan").start();
    }

    private void write(Uri uri) {
        StringBuilder b = new StringBuilder("# PhoneKB settings v1\n");
        for (int i = 0; i < Prefs.EXPORT_KEYS.length; i++) {
            String k = Prefs.EXPORT_KEYS[i];
            b.append(k).append('=').append(Prefs.exportValue(this, k)).append('\n');
        }
        OutputStream o = null;
        try {
            o = getContentResolver().openOutputStream(uri, "wt");
            if (o == null) throw new java.io.IOException("no stream");
            o.write(b.toString().getBytes(StandardCharsets.UTF_8));
            o.flush();
            toast(getString(R.string.msg_exported));
        } catch (Exception e) {
            toast(String.valueOf(e.getMessage()));
        } finally {
            if (o != null) try { o.close(); } catch (Exception ignored) {}
        }
    }

    private void read(Uri uri) {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) throw new java.io.IOException("no stream");
            byte[] buf = new byte[8192];
            StringBuilder b = new StringBuilder();
            int n;
            while ((n = in.read(buf)) > 0) b.append(new String(buf, 0, n, StandardCharsets.UTF_8));
            int applied = 0;
            for (String line : b.toString().split("\n")) {
                line = line.trim();
                if (line.length() == 0 || line.startsWith("#")) continue;
                int e = line.indexOf('=');
                if (e <= 0) continue;
                Prefs.applyExported(this, line.substring(0, e).trim(), line.substring(e + 1).trim());
                applied++;
            }
            sv.refresh();
            toast(applied > 0 ? getString(R.string.msg_imported) : getString(R.string.msg_import_fail));
        } catch (Exception e) {
            toast(getString(R.string.msg_import_fail));
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
