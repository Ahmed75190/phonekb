package com.phonekb;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Every keyboard setting in one place. Each default is exactly how the keyboard behaved in v6.0, so installing
 * this version changes nothing until a setting is touched.
 */
public final class Prefs {
    private Prefs() {}

    public static final String HEIGHT = "s_height";     // keyboard height, percent of v6.0 (80..130)
    public static final String THEME = "s_theme";       // system | light | dark
    public static final String FONT = "s_font";         // key label size, percent (85..130)
    public static final String BOARD = "s_board";       // 0 = the phone's own colours, 1..6 presets
    public static final String RADIUS = "s_radius";     // key corner roundness (0..500, 100 = v6.0)
    public static final String PVSIZE = "s_pvsize";     // preview bubble size, percent (80..130)
    public static final String ALPHA = "s_alpha";       // board opacity, percent (70..100)
    public static final String NUMROW = "s_numrow";     // a digit row above the letters
    public static final String PREVIEW = "s_preview";   // the magnified press preview
    public static final String LPDELAY = "s_lpdelay";   // long-press delay, ms (250..800)
    public static final String BSSPEED = "s_bsspeed";   // backspace repeat, ms (30..120)
    public static final String AUTOSPACE = "s_autospace";
    public static final String AUTOCAP = "s_autocap";
    public static final String SPACELANG = "s_spacelang";
    public static final String SUGGEST = "s_suggest";
    public static final String HAPTIC = "s_haptic";     // vibration, 0..100 (0 = off)
    public static final String SOUND = "s_sound";
    public static final String TARGET = "s_target";     // 0 phone, 1 PC, when the keyboard opens
    public static final String CLIPSYNC = "clipsync";   // clipboard sharing, also read by the connection hub
    public static final String PREF_HOST = "prefHost";  // the PC he picked, null = the first one found
    public static final String PREF_PORT = "prefPort";

    /** Keys written by export and read by import, in the order they appear in the file. */
    public static final String[] EXPORT_KEYS = {
        HEIGHT, THEME, FONT, BOARD, RADIUS, PVSIZE, ALPHA, NUMROW, PREVIEW, LPDELAY, BSSPEED,
        AUTOSPACE, AUTOCAP, SPACELANG, SUGGEST, HAPTIC, SOUND, TARGET, CLIPSYNC
    };

    /** Range of each numeric setting: {min, max}. */
    public static int[] range(String k) {
        if (k.equals(HEIGHT)) return new int[]{80, 130};
        if (k.equals(FONT)) return new int[]{85, 130};
        if (k.equals(RADIUS)) return new int[]{0, 500};
        if (k.equals(PVSIZE)) return new int[]{80, 130};
        if (k.equals(ALPHA)) return new int[]{70, 100};
        if (k.equals(LPDELAY)) return new int[]{250, 800};
        if (k.equals(BSSPEED)) return new int[]{30, 120};
        if (k.equals(HAPTIC)) return new int[]{0, 100};
        if (k.equals(BOARD)) return new int[]{0, 6};
        if (k.equals(TARGET)) return new int[]{0, 1};
        return null;
    }

    // ---- board colour presets: {bg, key, keyText, special, accent, accentText}, light and dark variant ----
    // index 0 is the phone's own colours (Material You), so it has no fixed values.
    public static final int[][][] BOARD_COLORS = {
        {{0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 0}},
        {{0xFFECE6F0, 0xFFFFFFFF, 0xFF1D1B20, 0xFFD9CFEA, 0xFF6750A4, 0xFFFFFFFF},
         {0xFF1D1B20, 0xFF36343B, 0xFFE6E0E9, 0xFF4A4458, 0xFFD0BCFF, 0xFF381E72}},
        {{0xFFE3EDF9, 0xFFFFFFFF, 0xFF10161C, 0xFFCFE0F5, 0xFF1D5FA8, 0xFFFFFFFF},
         {0xFF101418, 0xFF2B323A, 0xFFE2E8EF, 0xFF3C4A5A, 0xFF9CCBFF, 0xFF00325A}},
        {{0xFFE6F0E4, 0xFFFFFFFF, 0xFF131D12, 0xFFD3E6CF, 0xFF2E6B34, 0xFFFFFFFF},
         {0xFF101510, 0xFF2C352B, 0xFFE3EAE1, 0xFF3E4C3B, 0xFFA6D8A0, 0xFF10320F}},
        {{0xFFF7E6EC, 0xFFFFFFFF, 0xFF1F1216, 0xFFF0D2DE, 0xFFA83B63, 0xFFFFFFFF},
         {0xFF191013, 0xFF342A2E, 0xFFEDE0E4, 0xFF4C3A42, 0xFFFFB0C9, 0xFF4A0E24}},
        {{0xFFECECEC, 0xFFFFFFFF, 0xFF1B1B1B, 0xFFDCDCDC, 0xFF4A4A4A, 0xFFFFFFFF},
         {0xFF141414, 0xFF2E2E2E, 0xFFE8E8E8, 0xFF3E3E3E, 0xFFCFCFCF, 0xFF202020}},
        {{0xFF000000, 0xFF171717, 0xFFF2F2F2, 0xFF2A2A2A, 0xFFFFFFFF, 0xFF000000},
         {0xFF000000, 0xFF171717, 0xFFF2F2F2, 0xFF2A2A2A, 0xFFFFFFFF, 0xFF000000}},
    };

    // ---- storage ----
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("phonekb", Context.MODE_PRIVATE); }

    /**
     * Values forced by the offline render harness, so a picture can be taken of any setting without touching the
     * phone. Always empty on a real device.
     */
    private static final java.util.HashMap<String, String> OVER = new java.util.HashMap<String, String>();

    public static void override(String k, String v) {
        synchronized (OVER) { if (v == null) OVER.remove(k); else OVER.put(k, v); }
    }

    public static void clearOverrides() { synchronized (OVER) { OVER.clear(); } }

    private static String raw(Context c, String k) {
        synchronized (OVER) { String o = OVER.get(k); if (o != null) return o; }
        try { return sp(c).getString(k, null); } catch (RuntimeException e) { return null; }
    }

    public static int getInt(Context c, String k) {
        int def = defInt(k);
        String v = raw(c, k);
        if (v == null) return def;
        int n;
        try { n = Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return def; }
        int[] r = range(k);
        if (r != null) n = Math.max(r[0], Math.min(r[1], n));
        return n;
    }

    public static boolean getBool(Context c, String k) {
        String v = raw(c, k);
        if (v == null) return defBool(k);
        return "1".equals(v) || "true".equals(v);
    }

    public static String getStr(Context c, String k) {
        String v = raw(c, k);
        if (v == null) return defStr(k);
        return v;
    }

    /** Writes one value. Tolerates a stubbed preferences layer, which the offline render uses. */
    private static void put(Context c, String k, String v) {
        try {
            SharedPreferences.Editor e = sp(c).edit();
            if (e == null) return;
            if (v == null) { e.remove(k); return; }
            SharedPreferences.Editor e2 = e.putString(k, v);
            if (e2 != null) e2.apply();
        } catch (RuntimeException ignored) {}
    }

    public static void setInt(Context c, String k, int n) {
        int[] r = range(k);
        if (r != null) n = Math.max(r[0], Math.min(r[1], n));
        put(c, k, String.valueOf(n));
    }

    public static void setBool(Context c, String k, boolean b) { put(c, k, b ? "1" : "0"); }

    public static void setStr(Context c, String k, String v) { put(c, k, v); }

    /** Reads one exported value without clamping it to a default; used by import. */
    public static void applyExported(Context c, String k, String v) {
        if (k == null || v == null) return;
        boolean known = false;
        for (String e : EXPORT_KEYS) if (e.equals(k)) known = true;
        if (!known) return;
        int[] r = range(k);
        if (r != null) {
            int n;
            try { n = Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return; }
            setInt(c, k, n);
        } else if (k.equals(THEME)) {
            if (v.equals("system") || v.equals("light") || v.equals("dark")) setStr(c, k, v);
        } else {
            setBool(c, k, "1".equals(v) || "true".equals(v));
        }
    }

    public static String exportValue(Context c, String k) {
        int[] r = range(k);
        if (r != null) return String.valueOf(getInt(c, k));
        if (k.equals(THEME)) return getStr(c, k);
        return getBool(c, k) ? "1" : "0";
    }

    // ---- defaults: exactly the v6.0 behaviour ----
    public static int defInt(String k) {
        if (k.equals(HEIGHT) || k.equals(FONT) || k.equals(RADIUS) || k.equals(PVSIZE) || k.equals(ALPHA) || k.equals(HAPTIC)) return 100;
        if (k.equals(LPDELAY)) return 400;
        if (k.equals(BSSPEED)) return 55;
        return 0;
    }

    public static boolean defBool(String k) {
        if (k.equals(PREVIEW)) return true;
        if (k.equals(CLIPSYNC)) return true;
        return false;
    }

    public static String defStr(String k) { return k.equals(THEME) ? "system" : ""; }
}
