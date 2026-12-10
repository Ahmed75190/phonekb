package com.phonekb;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * The settings screen, built in code so the same builder draws the real screen and the offline render.
 * Every control writes straight to {@link Prefs}; nothing here needs a save button.
 */
public final class SettingsView {
    public interface Cb { void changed(String key); void action(String id); }

    private interface Fmt { String format(int v); }

    private final Context c;
    private final KbHub hub;          // null in the offline render
    private final Cb cb;
    private final LinearLayout col;
    private final java.util.List<Runnable> refreshers = new java.util.ArrayList<Runnable>();
    private LinearLayout pcBox, wordBox;
    private TextView wordCount;

    public SettingsView(Context c, KbHub hub, Cb cb) {
        this.c = c; this.hub = hub; this.cb = cb;
        col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(dp(20), dp(8), dp(20), dp(28));
    }

    // ---- small helpers ----
    private int dp(int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    private int attr(int a) { return MaterialColors.getColor(c, a, 0xFF000000); }
    private int onSurface() { return attr(com.google.android.material.R.attr.colorOnSurface); }
    private int onVariant() { return attr(com.google.android.material.R.attr.colorOnSurfaceVariant); }
    private int accent() { return attr(com.google.android.material.R.attr.colorPrimary); }
    private int surface() { return attr(com.google.android.material.R.attr.colorSurface); }

    private LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    private TextView text(CharSequence s, float size, boolean bold, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setTextColor(color);
        return t;
    }

    private void header(int res) {
        TextView t = text(c.getString(res), 14f, true, accent());
        col.addView(t, lp(-1, -2, 0, dp(26), 0, dp(6)));
    }

    private MaterialButton btn(int res, final String id) {
        MaterialButton b = new MaterialButton(c);
        b.setText(c.getString(res));
        b.setTextSize(15f);
        b.setCornerRadius(dp(20));
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(attr(com.google.android.material.R.attr.colorSecondaryContainer)));
        b.setTextColor(attr(com.google.android.material.R.attr.colorOnSecondaryContainer));
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (cb != null) cb.action(id); } });
        return b;
    }

    /** A flat button that shows its own selected state, used for the two- and three-way choices. */
    private MaterialButton choiceBtn(int res, String tag) {
        MaterialButton b = new MaterialButton(c);
        b.setText(c.getString(res));
        b.setTextSize(14f);
        b.setTag(tag);
        b.setCornerRadius(dp(18));
        int[][] st = {{android.R.attr.state_checked}, {}};
        b.setBackgroundTintList(new android.content.res.ColorStateList(st,
            new int[]{attr(com.google.android.material.R.attr.colorPrimary), attr(com.google.android.material.R.attr.colorSurfaceVariant)}));
        b.setTextColor(new android.content.res.ColorStateList(st,
            new int[]{attr(com.google.android.material.R.attr.colorOnPrimary), onSurface()}));
        return b;
    }

    /** A label with a switch on the other side. */
    private void sw(final String key, int labelRes) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(52));
        TextView t = text(c.getString(labelRes), 16f, false, onSurface());
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final MaterialSwitch s = new MaterialSwitch(c);
        s.setChecked(Prefs.getBool(c, key));
        s.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
                Prefs.setBool(c, key, on);
                if (cb != null) cb.changed(key);
            }
        });
        r.addView(s);
        col.addView(r);
        refreshers.add(new Runnable() { public void run() { s.setChecked(Prefs.getBool(c, key)); } });
    }

    /** A label, its current value, and a slider under them. */
    private void slider(final String key, int labelRes, final int step, final Fmt f) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text(c.getString(labelRes), 16f, false, onSurface()), new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView val = text("", 15f, true, accent());
        head.addView(val);
        final SeekBar sb = new SeekBar(c);
        final int[] rg = Prefs.range(key);
        sb.setMax((rg[1] - rg[0]) / step);
        final Runnable show = new Runnable() { public void run() {
            int v = Prefs.getInt(c, key);
            sb.setProgress((v - rg[0]) / step);
            val.setText(f.format(v));
        } };
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int v = rg[0] + p * step;
                val.setText(f.format(v));
                if (!fromUser) return;
                Prefs.setInt(c, key, v);
                if (cb != null) cb.changed(key);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(head);
        box.addView(sb, lp(-1, -2, 0, dp(2), 0, 0));
        col.addView(box, lp(-1, -2, 0, dp(10), 0, 0));
        refreshers.add(show);
    }

    /** Three-way (or two-way) choice as a row of buttons. */
    private MaterialButtonToggleGroup choice(final String key, int[] labels, final String[] values) {
        final MaterialButtonToggleGroup g = new MaterialButtonToggleGroup(c);
        g.setSingleSelection(true);
        g.setSelectionRequired(true);
        g.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final java.util.List<MaterialButton> bs = new java.util.ArrayList<MaterialButton>();
        for (int i = 0; i < labels.length; i++) {
            MaterialButton b = choiceBtn(labels[i], values[i]);
            g.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
            bs.add(b);
        }
        g.addOnButtonCheckedListener(new MaterialButtonToggleGroup.OnButtonCheckedListener() {
            public void onButtonChecked(MaterialButtonToggleGroup grp, int id, boolean checked) {
                if (!checked) return;
                Object tag = grp.findViewById(id).getTag();
                Prefs.setStr(c, key, String.valueOf(tag));
                if (cb != null) cb.changed(key);
            }
        });
        refreshers.add(new Runnable() { public void run() {
            String v = Prefs.getStr(c, key);
            for (int i = 0; i < bs.size(); i++) if (values[i].equals(v)) { bs.get(i).setChecked(true); return; }
        } });
        return g;
    }

    private void labelRow(int res) {
        col.addView(text(c.getString(res), 16f, false, onSurface()), lp(-1, -2, 0, dp(14), 0, dp(4)));
    }

    // ---- board colours ----
    private void boardRow() {
        labelRow(R.string.s_board);
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        r.setGravity(Gravity.CENTER_VERTICAL);
        final java.util.List<View> dots = new java.util.ArrayList<View>();
        for (int i = 0; i < Prefs.BOARD_COLORS.length; i++) {
            final int idx = i;
            View v = new View(c);
            int fill = i == 0 ? attr(com.google.android.material.R.attr.colorSecondaryContainer) : Prefs.BOARD_COLORS[i][0][4];
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(fill);
            g.setStroke(dp(2), attr(com.google.android.material.R.attr.colorOutline));
            v.setBackground(g);
            v.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) {
                    Prefs.setInt(c, Prefs.BOARD, idx);
                    if (cb != null) cb.changed(Prefs.BOARD);
                    refresh();
                }
            });
            r.addView(v, lp(dp(36), dp(36), 0, 0, dp(10), 0));
            dots.add(v);
        }
        col.addView(r, lp(-1, -2, 0, dp(2), 0, dp(4)));
        refreshers.add(new Runnable() { public void run() {
            int sel = Prefs.getInt(c, Prefs.BOARD);
            for (int i = 0; i < dots.size(); i++) {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(i == 0 ? attr(com.google.android.material.R.attr.colorSecondaryContainer) : Prefs.BOARD_COLORS[i][0][4]);
                g.setStroke(dp(i == sel ? 4 : 2), i == sel ? accent() : attr(com.google.android.material.R.attr.colorOutline));
                dots.get(i).setBackground(g);
            }
        } });
    }

    // ---- connection ----
    private void pcPicker() {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text(c.getString(R.string.s_pc), 16f, false, onSurface()), new LinearLayout.LayoutParams(0, -2, 1f));
        MaterialButton scan = new MaterialButton(c);
        scan.setText(c.getString(R.string.s_pc_scan));
        scan.setTextSize(13f);
        scan.setCornerRadius(dp(18));
        scan.setBackgroundTintList(android.content.res.ColorStateList.valueOf(attr(com.google.android.material.R.attr.colorSurfaceVariant)));
        scan.setTextColor(onSurface());
        scan.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (cb != null) cb.action("scan"); } });
        head.addView(scan);
        box.addView(head, lp(-1, -2, 0, dp(16), 0, dp(4)));
        pcBox = new LinearLayout(c);
        pcBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(pcBox);
        col.addView(box);
        refreshers.add(new Runnable() { public void run() { fillPc(); } });
    }

    private void fillPc() {
        if (pcBox == null) return;
        pcBox.removeAllViews();
        java.util.List<String[]> devs = hub == null ? new java.util.ArrayList<String[]>() : hub.devices();
        String ph = hub == null ? null : hub.pickedHost();
        pcBox.addView(pickRow(c.getString(R.string.s_pc_auto), ph == null, "auto"));
        for (int i = 0; i < devs.size(); i++) {
            String[] d = devs.get(i);
            String name = d[1] == null || d[1].length() == 0 ? d[0] : d[1];
            pcBox.addView(pickRow(name + "  ·  " + d[0], d[0].equals(ph), "pick:" + d[0] + ":" + d[2]));
        }
        if (devs.isEmpty()) {
            TextView t = text(c.getString(R.string.s_pc_none), 14f, false, onVariant());
            pcBox.addView(t, lp(-1, -2, dp(4), dp(6), 0, 0));
        }
    }

    private View pickRow(String label, boolean on, final String id) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(44));
        TextView t = text((on ? "✓  " : "") + label, 15f, on, on ? accent() : onSurface());
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (cb != null) cb.action(id); }
        });
        return r;
    }

    // ---- privacy: the words the keyboard learned ----
    private void wordsBox() {
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text(c.getString(R.string.s_words), 16f, false, onSurface()), new LinearLayout.LayoutParams(0, -2, 1f));
        wordCount = text("", 14f, false, onVariant());
        head.addView(wordCount);
        col.addView(head, lp(-1, -2, 0, dp(18), 0, dp(4)));
        wordBox = new LinearLayout(c);
        wordBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(wordBox);
        refreshers.add(new Runnable() { public void run() { fillWords(); } });
    }

    private void fillWords() {
        if (wordBox == null) return;
        wordBox.removeAllViews();
        java.util.List<String> all = hub == null ? new java.util.ArrayList<String>() : hub.words.all();
        if (wordCount != null) wordCount.setText(c.getString(R.string.u_words, all.size()));
        if (all.isEmpty()) {
            wordBox.addView(text(c.getString(R.string.s_words_none), 14f, false, onVariant()), lp(0, -2, dp(4), dp(4), 0, 0));
            return;
        }
        StringBuilder b = new StringBuilder();
        int n = Math.min(all.size(), 60);
        for (int i = 0; i < n; i++) { if (i > 0) b.append(" · "); b.append(all.get(i)); }
        if (all.size() > n) b.append(" …");
        wordBox.addView(text(b.toString(), 15f, false, onVariant()), lp(-1, -2, dp(4), dp(4), 0, dp(8)));
    }

    // ---- the whole screen ----
    public View build() {
        col.removeAllViews();
        refreshers.clear();
        col.setBackgroundColor(surface());
        TextView t = text(c.getString(R.string.set_title), 22f, true, onSurface());
        col.addView(t, lp(-1, -2, 0, dp(8), 0, dp(4)));

        header(R.string.g_look);
        slider(Prefs.HEIGHT, R.string.s_height, 5, new Fmt() { public String format(int v) { return c.getString(R.string.u_pct, v); } });
        labelRow(R.string.s_theme);
        col.addView(choice(Prefs.THEME, new int[]{R.string.s_theme_light, R.string.s_theme_dark, R.string.s_theme_system},
                new String[]{"light", "dark", "system"}));
        slider(Prefs.FONT, R.string.s_font, 5, new Fmt() { public String format(int v) { return c.getString(R.string.u_pct, v); } });
        boardRow();
        slider(Prefs.RADIUS, R.string.s_radius, 25, new Fmt() { public String format(int v) {
            if (v == 0) return c.getString(R.string.s_radius_sq);
            if (v >= 450) return c.getString(R.string.s_radius_round);
            return c.getString(R.string.u_pct, v);
        } });
        slider(Prefs.PVSIZE, R.string.s_pvsize, 5, new Fmt() { public String format(int v) { return c.getString(R.string.u_pct, v); } });
        slider(Prefs.ALPHA, R.string.s_alpha, 5, new Fmt() { public String format(int v) { return c.getString(R.string.u_pct, v); } });

        header(R.string.g_type);
        sw(Prefs.NUMROW, R.string.s_numrow);
        sw(Prefs.PREVIEW, R.string.s_preview);
        slider(Prefs.LPDELAY, R.string.s_lpdelay, 25, new Fmt() { public String format(int v) { return c.getString(R.string.u_ms, v); } });
        slider(Prefs.BSSPEED, R.string.s_bsspeed, 5, new Fmt() { public String format(int v) { return c.getString(R.string.u_ms, v); } });
        sw(Prefs.AUTOSPACE, R.string.s_autospace);
        sw(Prefs.AUTOCAP, R.string.s_autocap);
        sw(Prefs.SPACELANG, R.string.s_spacelang);
        sw(Prefs.SUGGEST, R.string.s_suggest);

        header(R.string.g_touch);
        slider(Prefs.HAPTIC, R.string.s_haptic, 10, new Fmt() { public String format(int v) {
            return v == 0 ? c.getString(R.string.u_off) : c.getString(R.string.u_pct, v);
        } });
        sw(Prefs.SOUND, R.string.s_sound);

        header(R.string.g_conn);
        labelRow(R.string.s_target);
        col.addView(choice(Prefs.TARGET, new int[]{R.string.s_target_phone, R.string.s_target_pc}, new String[]{"0", "1"}));
        sw(Prefs.CLIPSYNC, R.string.s_clipsync);
        pcPicker();
        col.addView(btn(R.string.s_forget, "forget"), lp(-1, -2, 0, dp(14), 0, 0));

        header(R.string.g_priv);
        wordsBox();
        col.addView(btn(R.string.s_words_clear, "clearwords"), lp(-1, -2, 0, dp(12), 0, 0));
        LinearLayout io = new LinearLayout(c);
        io.setOrientation(LinearLayout.HORIZONTAL);
        io.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        io.addView(btn(R.string.s_export, "export"), lp(0, -2, 0, 0, dp(8), 0));
        io.addView(btn(R.string.s_import, "import"), lp(0, -2, 0, 0, 0, 0));
        col.addView(io, lp(-1, -2, 0, dp(12), 0, 0));

        ScrollView sv = new ScrollView(c);
        sv.setBackgroundColor(surface());
        sv.addView(col, new LinearLayout.LayoutParams(-1, -2));
        refresh();
        return sv;
    }

    /** The scrolling content itself, exposed so the offline render can photograph the whole page. */
    public View content() { return col; }

    /** Re-reads every value from storage; called when the screen comes back and after an import. */
    public void refresh() {
        for (int i = 0; i < refreshers.size(); i++) refreshers.get(i).run();
    }
}
