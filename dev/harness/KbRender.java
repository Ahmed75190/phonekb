package com.phonekb;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import app.cash.paparazzi.DeviceConfig;
import app.cash.paparazzi.Paparazzi;
import com.android.ide.common.rendering.api.SessionParams;
import com.android.resources.NightMode;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Rule;
import org.junit.Test;

public class KbRender {
    static DeviceConfig d(NightMode n) {
        DeviceConfig c = DeviceConfig.PIXEL_5;
        return c.copy(c.getScreenHeight(), c.getScreenWidth(), c.getXdpi(), c.getYdpi(), c.getOrientation(), c.getUiMode(), n, c.getDensity(), c.getFontScale(), c.getLayoutDirection(), c.getLocale(), c.getRatio(), c.getSize(), c.getKeyboard(), c.getTouchScreen(), c.getKeyboardState(), c.getSoftButtons(), c.getNavigation(), c.getScreenRound());
    }
    @Rule public Paparazzi paparazzi = new Paparazzi(app.cash.paparazzi.EnvironmentKt.detectEnvironment(), d(NightMode.valueOf(System.getProperty("nm", "NIGHT"))), "Theme.PhoneKB", SessionParams.RenderingMode.V_SCROLL, true);

    /** Allocate the IME without running InputMethodService's constructor, which needs a live ActivityThread. */
    static PhoneKbIme raw() throws Exception {
        Class<?> uc = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field uf = uc.getDeclaredField("theUnsafe"); uf.setAccessible(true);
        Object unsafe = uf.get(null);
        Method alloc = uc.getMethod("allocateInstance", Class.class);
        PhoneKbIme ime = (PhoneKbIme) alloc.invoke(unsafe, PhoneKbIme.class);
        // fields the skipped constructor would have initialised
        java.lang.reflect.Field palF = PhoneKbIme.class.getDeclaredField("pal");
        palF.setAccessible(true); palF.set(ime, new java.util.HashMap<Integer, Integer>());
        java.lang.reflect.Field pvF = PhoneKbIme.class.getDeclaredField("pvKeys");
        pvF.setAccessible(true); pvF.set(ime, new java.util.ArrayList<Object>());
        return ime;
    }

    PhoneKbIme ime(int lang, boolean sym) throws Exception {
        PhoneKbIme ime = raw();
        // set the ContextWrapper's base directly: WindowProviderService.attachBaseContext needs a window token
        java.lang.reflect.Field mb = android.content.ContextWrapper.class.getDeclaredField("mBase");
        mb.setAccessible(true); mb.set(ime, paparazzi.getContext());
        Field f = PhoneKbIme.class.getDeclaredField("lang"); f.setAccessible(true); f.setInt(ime, lang);
        Field g = PhoneKbIme.class.getDeclaredField("symbols"); g.setAccessible(true); g.setBoolean(ime, sym);
        return ime;
    }

    void shot(int lang, boolean sym, String name) throws Exception {
        PhoneKbIme ime = ime(lang, sym);
        View v = ime.onCreateInputView();
        paparazzi.snapshot(v, name);
    }

    /** The keyboard with the typing target forced, so both states of the strip cell can be seen. */
    void shotTarget(int lang, int tgt, String name) throws Exception {
        PhoneKbIme ime = ime(lang, false);
        View v = ime.onCreateInputView();
        Field tf = PhoneKbIme.class.getDeclaredField("target"); tf.setAccessible(true); tf.setInt(ime, tgt);
        Method ut = PhoneKbIme.class.getDeclaredMethod("updateTargetKey"); ut.setAccessible(true); ut.invoke(ime);
        paparazzi.snapshot(v, name);
    }

    View findKey(View v, String label) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = findKey(g.getChildAt(i), label);
                if (f != null) return f;
            }
            return null;
        }
        try {
            Field lf = v.getClass().getDeclaredField("label");
            lf.setAccessible(true);
            if (label.equals(lf.get(v))) return v;
        } catch (Exception e) { }
        return null;
    }

    /**
     * The keyboard with the press preview over one key. The circle is the real overlay the keyboard paints at
     * runtime, so this snapshot shows exactly what the phone draws.
     */
    void preview(String name, int lang, boolean sym, String label) throws Exception {
        PhoneKbIme ime = ime(lang, sym);
        View kb = ime.onCreateInputView();
        int w = 1080;
        kb.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                   View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = kb.getMeasuredHeight();
        kb.layout(0, 0, w, h);
        boolean ok = ime.pvDemo(label, 0.5f);
        Field lf = PhoneKbIme.class.getDeclaredField("pvLayer"); lf.setAccessible(true);
        Object lay = lf.get(ime);
        String dump = "ok=" + ok + " layer=" + lay;
        if (lay != null) {
            for (String fn : new String[]{"glyph","cx","cy","r"}) {
                Field ff = lay.getClass().getDeclaredField(fn); ff.setAccessible(true);
                dump += " " + fn + "=" + ff.get(lay);
            }
        }
        View key = findKey(kb, label);
        dump += " keyAlpha=" + (key == null ? "none" : key.getAlpha());
        dump += " kbClass=" + kb.getClass().getName() + " w=" + kb.getWidth() + " h=" + kb.getHeight();
        System.out.println("PREVIEWDBG " + dump);
        paparazzi.snapshot(kb, name);
    }


    /** Any layout state: language, symbols page, shift/caps. */
    void shotState(int lang, boolean sym, int symPage, int shift, String name) throws Exception {
        PhoneKbIme ime = ime(lang, sym);
        Field f1 = PhoneKbIme.class.getDeclaredField("symPage"); f1.setAccessible(true); f1.setInt(ime, symPage);
        Field f2 = PhoneKbIme.class.getDeclaredField("shift"); f2.setAccessible(true); f2.setInt(ime, shift);
        View v = ime.onCreateInputView();
        paparazzi.snapshot(v, name);
    }

    /** The Phone/PC target cell in both states, with the connection dot on and off. */
    void shotTargetDot(int lang, int tgt, boolean connected, String name) throws Exception {
        PhoneKbIme ime = ime(lang, false);
        View v = ime.onCreateInputView();
        Field tf = PhoneKbIme.class.getDeclaredField("target"); tf.setAccessible(true); tf.setInt(ime, tgt);
        Field sf = PhoneKbIme.class.getDeclaredField("lastS"); sf.setAccessible(true);
        sf.set(ime, connected ? PhoneKbClient.State.CONNECTED : PhoneKbClient.State.SEARCHING);
        Method ut = PhoneKbIme.class.getDeclaredMethod("updateTargetKey"); ut.setAccessible(true); ut.invoke(ime);
        paparazzi.snapshot(v, name);
    }

    @Test public void all() throws Exception {
        String t = System.getProperty("nm", "NIGHT");
        shotTarget(1, 0, "target-phone-ar-" + t);
        shotTarget(1, 1, "target-pc-ar-" + t);
        shotTarget(0, 1, "target-pc-en-" + t);
        shot(1, false, "ar-" + t);
        shot(1, true, "ar-num-" + t);
        shot(0, false, "en-" + t);
        preview("preview-ar-row1-" + t, 1, false, "ب");
        preview("preview-ar-row2-" + t, 1, false, "ز");
        preview("preview-ar-row0-" + t, 1, false, "ع");
        preview("preview-en-" + t, 0, false, "g");
        preview("preview-num-" + t, 1, true, "5");
        PhoneKbIme ime = ime(1, false);
        Field w = PhoneKbIme.class.getDeclaredField("W"); w.setAccessible(true); w.setFloat(ime, 1080f);
        paparazzi.snapshot(ime.popupView(new String[]{"أ", "إ", "آ"}, 1), "popup-" + t);
        shotState(1, true, 1, 0, "ar-sym2-" + t);
        shotState(0, false, 0, 1, "en-shift-" + t);
        shotState(0, false, 0, 2, "en-caps-" + t);
        shotState(1, false, 0, 1, "ar-shift-" + t);
        shotTargetDot(1, 0, false, "target-phone-off-" + t);
        shotTargetDot(1, 1, true, "target-pc-on-" + t);
        shotTargetDot(1, 1, false, "target-pc-off-" + t);
    }

    // ================= v6.1 settings =================

    /** Lays the view out at the phone's width first, so the picture is the real screen width, not wrap-content. */
    void snap(View v, String name) {
        int w = 1080;
        v.setMinimumWidth(w);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = v.getMeasuredHeight();
        v.layout(0, 0, w, h);
        paparazzi.snapshot(v, name);
    }

    /** The keyboard with one setting pushed away from its default, so the effect is visible. */
    void shotSetting(String name, String[] keys, String[] values, int lang, boolean sym, String wordBuf) throws Exception {
        for (int i = 0; i < keys.length; i++) Prefs.override(keys[i], values[i]);
        if (wordBuf != null) Prefs.override("words", "hello\t5\nhelp\t3\nhelium\t1");
        try {
            PhoneKbIme ime = raw();
            java.lang.reflect.Field mb = android.content.ContextWrapper.class.getDeclaredField("mBase");
            mb.setAccessible(true); mb.set(ime, paparazzi.getContext());
            java.lang.reflect.Field wf = PhoneKbIme.class.getDeclaredField("words");
            wf.setAccessible(true); wf.set(ime, new Words(paparazzi.getContext()));
            if (wordBuf != null) {
                java.lang.reflect.Field bf = PhoneKbIme.class.getDeclaredField("wordBuf");
                bf.setAccessible(true); bf.set(ime, wordBuf);
            }
            java.lang.reflect.Field lf = PhoneKbIme.class.getDeclaredField("lang"); lf.setAccessible(true); lf.setInt(ime, lang);
            java.lang.reflect.Field sf = PhoneKbIme.class.getDeclaredField("symbols"); sf.setAccessible(true); sf.setBoolean(ime, sym);
            View v = ime.onCreateInputView();
            snap(v, name);
        } finally {
            Prefs.clearOverrides();
        }
    }

    /** The settings screen itself, built by the same builder the app uses. */
    void shotSettings(String name) throws Exception {
        Prefs.override("words", "hello\t5\nhelp\t3\nhelium\t1");
        KbHub hub = KbHub.get(paparazzi.getContext());
        SettingsView sv = new SettingsView(paparazzi.getContext(), hub, null);
        sv.build();
        View col = sv.content();
        ((android.view.ViewGroup) col.getParent()).removeView(col);   // photograph the page, not the scroller
        snap(col, name);
        Prefs.clearOverrides();
    }

    /** Every default must be exactly the v6.0 behaviour; every setting must land in its field. */
    @Test public void settingsDefaultsAndMapping() throws Exception {
        Prefs.clearOverrides();
        PhoneKbIme ime = raw();
        java.lang.reflect.Field mb = android.content.ContextWrapper.class.getDeclaredField("mBase");
        mb.setAccessible(true); mb.set(ime, paparazzi.getContext());
        Method ls = PhoneKbIme.class.getDeclaredMethod("loadSettings"); ls.setAccessible(true);
        String[] f = {"sHeight","sFont","sBoard","sRadius","sPvSize","sAlpha","sLpDelay","sBsSpeed","sHaptic","sTargetOpen",
                      "sNumRow","sPreview","sAutoSpace","sAutoCap","sSpaceLang","sSuggest","sSound","sTheme"};
        ls.invoke(ime);
        String[] want = {"100","100","0","100","100","100","400","55","100","0","false","true","false","false","false","false","false","system"};
        int bad = 0;
        for (int i = 0; i < f.length; i++) {
            java.lang.reflect.Field ff = PhoneKbIme.class.getDeclaredField(f[i]); ff.setAccessible(true);
            String got = String.valueOf(ff.get(ime));
            boolean ok = got.equals(want[i]);
            if (!ok) bad++;
            System.out.println("DEFAULT " + (ok ? "PASS" : "FAIL") + " " + f[i] + " = " + got + " (want " + want[i] + ")");
        }
        System.out.println("DEFAULT total failures = " + bad);

        String[][] probe = {
            {"s_height","130","sHeight","130"}, {"s_font","85","sFont","85"}, {"s_board","4","sBoard","4"},
            {"s_radius","450","sRadius","450"}, {"s_pvsize","80","sPvSize","80"}, {"s_alpha","70","sAlpha","70"},
            {"s_lpdelay","250","sLpDelay","250"}, {"s_bsspeed","120","sBsSpeed","120"}, {"s_haptic","0","sHaptic","0"},
            {"s_target","1","sTargetOpen","1"}, {"s_numrow","1","sNumRow","true"}, {"s_preview","0","sPreview","false"},
            {"s_autospace","1","sAutoSpace","true"}, {"s_autocap","1","sAutoCap","true"}, {"s_spacelang","1","sSpaceLang","true"},
            {"s_suggest","1","sSuggest","true"}, {"s_sound","1","sSound","true"}, {"s_theme","dark","sTheme","dark"},
        };
        int mbad = 0;
        for (String[] p : probe) {
            Prefs.override(p[0], p[1]);
            ls.invoke(ime);
            java.lang.reflect.Field ff = PhoneKbIme.class.getDeclaredField(p[2]); ff.setAccessible(true);
            String got = String.valueOf(ff.get(ime));
            boolean ok = got.equals(p[3]);
            if (!ok) mbad++;
            System.out.println("MAP " + (ok ? "PASS" : "FAIL") + " " + p[0] + "=" + p[1] + " -> " + p[2] + " = " + got + " (want " + p[3] + ")");
        }
        Prefs.clearOverrides();
        System.out.println("MAP total failures = " + mbad);
    }

    @Test public void settingsScreen61() throws Exception {
        String t = System.getProperty("nm", "NIGHT");
        shotSettings("settings-" + t);
        shotSettingsPages("page-" + t);
    }

    @Test public void settings61() throws Exception {
        String t = System.getProperty("nm", "NIGHT");
        shotSetting("set-height130-" + t, new String[]{Prefs.HEIGHT}, new String[]{"130"}, 1, false, null);
        shotSetting("set-font130-" + t, new String[]{Prefs.FONT}, new String[]{"130"}, 1, false, null);
        shotSetting("set-board-blue-" + t, new String[]{Prefs.BOARD}, new String[]{"2"}, 1, false, null);
        shotSetting("set-board-black-" + t, new String[]{Prefs.BOARD}, new String[]{"6"}, 1, false, null);
        shotSetting("set-theme-light-" + t, new String[]{Prefs.THEME}, new String[]{"light"}, 1, false, null);
        shotSetting("set-radius0-" + t, new String[]{Prefs.RADIUS}, new String[]{"0"}, 1, false, null);
        shotSetting("set-radius450-" + t, new String[]{Prefs.RADIUS}, new String[]{"450"}, 1, false, null);
        shotSetting("set-pvsize130-" + t, new String[]{Prefs.PVSIZE}, new String[]{"130"}, 1, false, null);
        shotSetting("set-alpha70-" + t, new String[]{Prefs.ALPHA}, new String[]{"70"}, 1, false, null);
        shotSetting("set-numrow-" + t, new String[]{Prefs.NUMROW}, new String[]{"1"}, 1, false, null);
        shotSetting("set-suggest-" + t, new String[]{Prefs.SUGGEST}, new String[]{"1"}, 0, false, "hel");
        shotSetting("set-autocap-" + t, new String[]{Prefs.AUTOCAP}, new String[]{"1"}, 0, false, null);
        shotSetting("set-targetpc-" + t, new String[]{Prefs.TARGET}, new String[]{"1"}, 1, false, null);
    }

    /** The press preview at a bigger size, and with the preview switched off. */
    @Test public void preview61() throws Exception {
        String t = System.getProperty("nm", "NIGHT");
        Prefs.override(Prefs.PVSIZE, "130");
        try { preview("set-preview130-" + t, 1, false, "\u0628"); } finally { Prefs.clearOverrides(); }
        Prefs.override(Prefs.PREVIEW, "0");
        try { preview("set-preview-off-" + t, 1, false, "\u0628"); } finally { Prefs.clearOverrides(); }
    }



    /** The settings page is taller than the screen, so it is also photographed one screen at a time, full size. */

    android.widget.LinearLayout newPage() {
        android.widget.LinearLayout p = new android.widget.LinearLayout(paparazzi.getContext());
        p.setOrientation(android.widget.LinearLayout.VERTICAL);
        p.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int d = (int) paparazzi.getContext().getResources().getDisplayMetrics().density;
        p.setPadding(20 * d, 8 * d, 20 * d, 28 * d);
        p.setBackgroundColor(com.google.android.material.color.MaterialColors.getColor(paparazzi.getContext(),
            com.google.android.material.R.attr.colorSurface, 0xFF1B1B1B));
        return p;
    }

    void shotSettingsPages(String name) throws Exception {
        SettingsView sv = new SettingsView(paparazzi.getContext(), KbHub.get(paparazzi.getContext()), null);
        sv.build();
        View col = sv.content();
        ((android.view.ViewGroup) col.getParent()).removeView(col);
        int page = 2340;
        col.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int total = col.getMeasuredHeight();
        col.layout(0, 0, 1080, total);
        System.out.println("PAGE total height " + total);
        android.view.ViewGroup src = (android.view.ViewGroup) col;
        int n = src.getChildCount();
        int part = 1, used = 0;
        android.widget.LinearLayout pageCol = newPage();
        java.util.List<View> moved = new java.util.ArrayList<View>();
        for (int k = 0; k < n; k++) {
            View ch = src.getChildAt(0);
            int hgt = ch.getMeasuredHeight();
            if (used + hgt > 2100 && used > 0) {
                snap(pageCol, name + "-" + part++);
                for (int m = 0; m < moved.size(); m++) pageCol.removeView(moved.get(m));
                pageCol = newPage();
                moved.clear();
                used = 0;
            }
            src.removeViewAt(0);
            pageCol.addView(ch);
            moved.add(ch);
            used += hgt;
        }
        if (used > 0) snap(pageCol, name + "-" + part);
    }
}
