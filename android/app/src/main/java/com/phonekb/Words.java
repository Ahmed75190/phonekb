package com.phonekb;

import android.content.Context;

/**
 * The words the keyboard has seen him type, kept on the phone only. It backs two settings: the suggestion strip
 * (which offers completions of the word being typed) and the list he can read and clear.
 *
 * Nothing leaves the phone. Writes are debounced and flushed when the keyboard goes away, so typing never waits
 * on the disk.
 */
public final class Words {
    private static final String KEY = "words";
    private static final int MAX_WORDS = 2000;

    private final Context app;
    private final java.util.HashMap<String, Integer> map = new java.util.HashMap<String, Integer>();
    private boolean dirty = false;
    private long lastSave = 0;
    private java.util.List<String> sorted;   // cache for suggest(), dropped on every change

    public Words(Context c) {
        app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        load();
    }

    private void load() {
        String s = Prefs.getStr(app, KEY);
        if (s == null || s.length() == 0) return;
        for (String line : s.split("\n")) {
            int t = line.lastIndexOf('\t');
            if (t <= 0) continue;
            try {
                int n = Integer.parseInt(line.substring(t + 1).trim());
                if (n > 0) map.put(line.substring(0, t), n);
            } catch (NumberFormatException ignored) {}
        }
        sorted = null;
    }

    /** Records one finished word. Too short, too long, or not made of letters is ignored. */
    public void learn(String w) {
        if (w == null) return;
        w = w.trim();
        if (w.length() < 2 || w.length() > 24) return;
        for (int i = 0; i < w.length(); i++) if (!Character.isLetter(w.charAt(i))) return;
        if (map.size() >= MAX_WORDS && !map.containsKey(w)) return;
        Integer n = map.get(w);
        map.put(w, n == null ? 1 : n + 1);
        sorted = null;
        dirty = true;
        long now = System.currentTimeMillis();
        if (now - lastSave > 5000) save();
    }

    /** Up to {@code max} words that start with {@code prefix}, most used first. */
    public java.util.List<String> suggest(String prefix, int max) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        if (prefix == null || prefix.length() == 0) return out;
        String p = prefix.toLowerCase(java.util.Locale.ROOT);
        java.util.List<String> all = all();
        for (int i = 0; i < all.size() && out.size() < max; i++) {
            String w = all.get(i);
            if (w.length() > p.length() && w.toLowerCase(java.util.Locale.ROOT).startsWith(p)) out.add(w);
        }
        return out;
    }

    /** Every saved word, most used first. */
    public java.util.List<String> all() {
        if (sorted == null) {
            java.util.List<String> l = new java.util.ArrayList<String>(map.keySet());
            java.util.Collections.sort(l, new java.util.Comparator<String>() {
                public int compare(String a, String b) {
                    int ca = n(map.get(a)), cb = n(map.get(b));
                    if (ca != cb) return cb - ca;
                    return a.compareTo(b);
                }
            });
            sorted = l;
        }
        return sorted;
    }

    private static int n(Integer i) { return i == null ? 0 : i; }

    public int count() { return map.size(); }

    public void clear() { map.clear(); sorted = null; dirty = true; save(); }

    /** Writes the list to the phone if anything changed. Cheap enough to call when the keyboard hides. */
    public void flush() { if (dirty) save(); }

    private void save() {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : map.entrySet()) {
            if (b.length() > 0) b.append('\n');
            b.append(e.getKey()).append('\t').append(e.getValue());
        }
        Prefs.setStr(app, KEY, b.toString());
        dirty = false;
        lastSave = System.currentTimeMillis();
    }
}
