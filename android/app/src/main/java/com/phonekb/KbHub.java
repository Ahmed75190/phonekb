package com.phonekb;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** One shared connection for the app screen and the keyboard service. Runs only while one of them is visible. */
public final class KbHub {
    public interface StateListener { void onState(PhoneKbClient.State s, String detail); }

    private static KbHub inst;

    public static synchronized KbHub get(Context c) {
        if (inst == null) inst = new KbHub(c.getApplicationContext());
        return inst;
    }

    public final PhoneKbClient client;
    /** The words he has typed, kept on the phone. Shared by the keyboard and the settings screen. */
    public final Words words;
    private final Context app;
    private final SharedPreferences sp;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<StateListener> listeners = new CopyOnWriteArrayList<StateListener>();
    private final ClipboardManager cm;
    private PhoneKbClient.State state = PhoneKbClient.State.SEARCHING;
    private String detail = "";
    private int users = 0;
    private boolean started = false;
    private String lastClip = "";

    private final ClipboardManager.OnPrimaryClipChangedListener clipChanged = new ClipboardManager.OnPrimaryClipChangedListener() {
        @Override public void onPrimaryClipChanged() {
            if (!clipSync()) return;
            try {
                ClipData d = cm.getPrimaryClip();
                if (d == null || d.getItemCount() == 0) return;
                CharSequence t = d.getItemAt(0).coerceToText(app);
                if (t == null) return;
                String s = t.toString();
                if (s.length() == 0 || s.equals(lastClip)) return;
                lastClip = s;
                client.sendClip(s);
            } catch (SecurityException ignored) { /* not focused: Android blocks the read */ }
        }
    };

    private final Runnable stopTask = new Runnable() {
        @Override public void run() {
            if (users <= 0 && started) {
                client.stop();
                cm.removePrimaryClipChangedListener(clipChanged);
                started = false;
            }
        }
    };

    private KbHub(Context c) {
        app = c;
        sp = c.getSharedPreferences("phonekb", Context.MODE_PRIVATE);
        cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        words = new Words(app);
        // v6.0 kept this as a real boolean; carry it into the settings store so the switch keeps its position
        try {
            Object old = sp.getAll().get("clipsync");
            if (old instanceof Boolean) { Prefs.setBool(app, Prefs.CLIPSYNC, (Boolean) old); sp.edit().remove("clipsync").apply(); }
        } catch (RuntimeException ignored) {}
        String id = sp.getString("deviceId", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            try { sp.edit().putString("deviceId", id).apply(); } catch (RuntimeException ignored) {}
        }
        PhoneKbClient.Store store = new PhoneKbClient.Store() {
            public String get(String k) { return sp.getString(k, null); }
            public void put(String k, String v) { sp.edit().putString(k, v).commit(); }
            public void remove(String k) { sp.edit().remove(k).commit(); }
        };
        client = new PhoneKbClient(store, new PhoneKbClient.Listener() {
            public void onState(final PhoneKbClient.State s, final String d) {
                main.post(new Runnable() { public void run() {
                    state = s; detail = d;
                    for (StateListener l : listeners) l.onState(s, d);
                } });
            }
        }, id, Build.MODEL, 48221, null);
        client.setClipListener(new PhoneKbClient.ClipListener() {
            public void onClip(final String text) {
                main.post(new Runnable() { public void run() {
                    if (!clipSync() || text.equals(lastClip)) return;
                    lastClip = text;
                    try { cm.setPrimaryClip(ClipData.newPlainText("PC clipboard", text)); } catch (RuntimeException ignored) {}
                } });
            }
        });
    }

    public boolean clipSync() { return Prefs.getBool(app, Prefs.CLIPSYNC); }
    public void setClipSync(boolean on) { Prefs.setBool(app, Prefs.CLIPSYNC, on); }

    /** Receivers heard on the network: {host, name, port}. */
    public java.util.List<String[]> devices() { return client.devices(); }

    /** Listens for every receiver on the network. Blocks, so call it off the main thread. */
    public java.util.List<String[]> scanNow() { return client.scan(1200); }

    public String pickedHost() { return sp.getString("prefHost", null); }
    public String pickedPort() { return sp.getString("prefPort", null); }

    /** Remembers which PC to use, or goes back to the first one found when host is null. */
    public void pickPc(String host, int port) {
        if (host == null) sp.edit().remove("prefHost").remove("prefPort").apply();
        else sp.edit().putString("prefHost", host).putString("prefPort", String.valueOf(port)).apply();
        client.poke();
    }

    /** Disconnects and forgets the PC: the next connection needs a fresh pairing code. */
    public void forgetPc() { client.forget(); client.poke(); }

    public void addListener(StateListener l) { listeners.add(l); l.onState(state, detail); }
    public void removeListener(StateListener l) { listeners.remove(l); }

    /** Call when a screen or the keyboard becomes visible. */
    public void acquire() {
        users++;
        main.removeCallbacks(stopTask);
        if (!started) {
            started = true;
            client.start();
            cm.addPrimaryClipChangedListener(clipChanged);
        }
    }

    /** Call when it is hidden again. The connection stays up 20 s more to avoid flapping. */
    public void release() {
        if (users > 0) users--;
        if (users <= 0) main.postDelayed(stopTask, 20000);
    }
}
