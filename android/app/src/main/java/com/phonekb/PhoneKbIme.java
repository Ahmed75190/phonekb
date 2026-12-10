package com.phonekb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * System keyboard. Everything typed here goes to the paired PC, nothing is typed into the phone app.
 * Geometry is a set of fractions of the screen's short side (measured from a Gboard screenshot), so it looks the
 * same on any phone: toolbar 0.0972, row height 0.1144, row gap 0.0287, bottom row gap 0.0324, side margin and
 * key gap 0.0111. The toolbar strip holds the PC keys.
 */
public class PhoneKbIme extends InputMethodService implements KbHub.StateListener {
    private static final String[] EN = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] AR = {"ض ص ث ق ف غ ع ه خ ح ج", "ش س ي ب ل ا ت ن م ك ط", "ذ ء ؤ ر ى ة و ز ظ د"};
    /** Long-press alternatives for Arabic letters that are not on the layout (first one is highlighted). */
    private static final java.util.HashMap<String, String[]> VAR = new java.util.HashMap<String, String[]>();
    static {
        VAR.put("ي", new String[]{"ئ"});
        VAR.put("ا", new String[]{"أ", "إ", "آ"});
        VAR.put("و", new String[]{"ؤ"});
        VAR.put("ل", new String[]{"لا"});
    }
    private static final String[] SYM = {"1234567890", "@#$%&-+()/", "*\"':;!?"};
    private static final String[] SYM2 = {"[]{}<>=\\|~", "^`€£¥°©®™_", "،؛؟٪·§¶"};
    // toolbar: icon name, key, modifier ("" none)
    private static final String[][] PC = {
        {"copy", "c", "ctrl"}, {"paste", "v", "ctrl"}, {"cut", "x", "ctrl"}, {"undo", "z", "ctrl"},
        {"left", "left", ""}, {"right", "right", ""}, {"up", "up", ""}, {"down", "down", ""},
        {"tab", "tab", ""}, {"esc", "esc", ""}, {"enter", "enter", ""}, {"del", "delete", ""},
        {"home", "home", ""}, {"end", "end", ""}};

    private KbHub hub;
    private LinearLayout root, keys;
    private KeyView globe, targetKey;
    private int target = 0;                 // 0 phone's own field, 1 the PC; Phone is the default
    private final Handler h = new Handler(Looper.getMainLooper());

    // ---- settings, read when the keyboard is built; every default is exactly the v6.0 behaviour ----
    private int sHeight = 100, sFont = 100, sBoard = 0, sRadius = 100, sPvSize = 100, sAlpha = 100;
    private int sLpDelay = 400, sBsSpeed = 55, sHaptic = 100, sTargetOpen = 0;
    private boolean sNumRow = false, sPreview = true, sAutoSpace = false, sAutoCap = false;
    private boolean sSpaceLang = false, sSuggest = false, sSound = false;
    private String sTheme = "system";
    private Words words;
    private LinearLayout sugRow;
    private String sugShown = "";
    private String wordBuf = "";
    private char lastChar = 0;
    private boolean sentenceStart = true;
    private android.os.Vibrator vib;

    private void loadSettings() {
        sHeight = Prefs.getInt(this, Prefs.HEIGHT);
        sFont = Prefs.getInt(this, Prefs.FONT);
        sBoard = Prefs.getInt(this, Prefs.BOARD);
        sRadius = Prefs.getInt(this, Prefs.RADIUS);
        sPvSize = Prefs.getInt(this, Prefs.PVSIZE);
        sAlpha = Prefs.getInt(this, Prefs.ALPHA);
        sLpDelay = Prefs.getInt(this, Prefs.LPDELAY);
        sBsSpeed = Prefs.getInt(this, Prefs.BSSPEED);
        sHaptic = Prefs.getInt(this, Prefs.HAPTIC);
        sTargetOpen = Prefs.getInt(this, Prefs.TARGET);
        sTheme = Prefs.getStr(this, Prefs.THEME);
        sNumRow = Prefs.getBool(this, Prefs.NUMROW);
        sPreview = Prefs.getBool(this, Prefs.PREVIEW);
        sAutoSpace = Prefs.getBool(this, Prefs.AUTOSPACE);
        sAutoCap = Prefs.getBool(this, Prefs.AUTOCAP);
        sSpaceLang = Prefs.getBool(this, Prefs.SPACELANG);
        sSuggest = Prefs.getBool(this, Prefs.SUGGEST);
        sSound = Prefs.getBool(this, Prefs.SOUND);
    }

    /** A key tick, at the strength he set, plus the key click when the sound is on. 0 turns the vibration off. */
    private void tap(View v) {
        if (sHaptic > 0 && v != null) {
            if (sHaptic >= 100) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            else {
                try {
                    if (vib == null) vib = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
                    if (vib != null && vib.hasVibrator()) {
                        if (android.os.Build.VERSION.SDK_INT >= 26)
                            vib.vibrate(android.os.VibrationEffect.createOneShot(18, Math.max(1, Math.round(255 * sHaptic / 100f))));
                        else vib.vibrate(18);
                    }
                } catch (RuntimeException ignored) {}
            }
        }
        if (sSound) {
            try {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.playSoundEffect(android.media.AudioManager.FX_KEYPRESS_STANDARD);
            } catch (RuntimeException ignored) {}
        }
    }
    private boolean acquired = false;

    private boolean ownField = false;
    private PhoneKbClient.State lastS = PhoneKbClient.State.SEARCHING;
    private long lastToast = 0;

    private void toast(String msg) {
        long now = System.currentTimeMillis();
        if (now - lastToast < 2500) return;
        lastToast = now;
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void flash() { toast("Not connected: NOT sent to the PC"); }

    /** Commits text into the phone's own text field. False when there is no field to type into. */
    private boolean localText(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return false;
        ic.commitText(text, 1);
        return true;
    }

    /** Runs a non-character key in the phone's own text field. False when there is no field. */
    private boolean localKey(String k) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return false;
        int code = -1;
        if (k.equals("backspace")) code = KeyEvent.KEYCODE_DEL;
        else if (k.equals("delete")) code = KeyEvent.KEYCODE_FORWARD_DEL;
        else if (k.equals("left")) code = KeyEvent.KEYCODE_DPAD_LEFT;
        else if (k.equals("right")) code = KeyEvent.KEYCODE_DPAD_RIGHT;
        else if (k.equals("up")) code = KeyEvent.KEYCODE_DPAD_UP;
        else if (k.equals("down")) code = KeyEvent.KEYCODE_DPAD_DOWN;
        else if (k.equals("home")) code = KeyEvent.KEYCODE_MOVE_HOME;
        else if (k.equals("end")) code = KeyEvent.KEYCODE_MOVE_END;
        if (code >= 0) { ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code)); ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code)); return true; }
        if (k.equals("space")) { ic.commitText(" ", 1); return true; }
        if (k.equals("enter")) { ic.commitText("\n", 1); return true; }
        if (k.equals("tab")) { ic.commitText("\t", 1); return true; }
        return false;
    }

    /**
     * A character from the keyboard body. Phone mode writes it into the phone's own field; PC mode sends it to the
     * PC, and when the PC is not connected it types on the phone instead, so a keystroke is never lost.
     */
    private void st(String text) {
        if (text == null || text.length() == 0) return;
        // "مسافة تلقائية بعد النقطة": one space before the next character, never after a space already typed
        if (sAutoSpace && text.length() == 1 && endsSentence(lastChar)) {
            char c = text.charAt(0);
            if (c != ' ' && c != '\n' && c != '\t') text = " " + text;
        }
        track(text);
        if (ownField && localText(text)) return;
        if (target == 0) { localText(text); return; }
        if (!hub.client.sendText(text)) { toast("Not connected: typed on the phone"); localText(text); }
    }

    /** True for the characters a following space belongs after. */
    private static boolean endsSentence(char c) { return c == '.' || c == '!' || c == '?' || c == '\u061F'; }

    /** Follows what was typed, for the word list, the suggestion strip and the capital-letter rule. */
    private void track(String text) {
        boolean wasStart = sentenceStart;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetter(c)) { wordBuf += c; sentenceStart = false; }
            else { commitWord(); if (endsSentence(c) || c == '\n') sentenceStart = true; }
            lastChar = c;
        }
        if (sAutoCap && !symbols && lang == 0 && wasStart != sentenceStart) h.post(renderLater);
        updateSuggest();
    }

    private final Runnable renderLater = new Runnable() { public void run() { render(); } };

    private void commitWord() {
        if (wordBuf.length() >= 2 && words != null) words.learn(wordBuf);
        wordBuf = "";
    }

    /** A non-character body key (space, enter, backspace): same rule as {@link #st}. */
    private void sk(String k, String... mods) {
        if (k.equals("backspace")) { if (wordBuf.length() > 0) wordBuf = wordBuf.substring(0, wordBuf.length() - 1); lastChar = 0; updateSuggest(); }
        else if (k.equals("space")) { commitWord(); lastChar = ' '; updateSuggest(); }
        else if (k.equals("enter")) { commitWord(); sentenceStart = true; lastChar = '\n'; updateSuggest(); }
        if (ownField && mods.length == 0 && localKey(k)) return;
        if (target == 0) { localKey(k); return; }
        if (!hub.client.sendKey(k, mods)) { toast("Not connected: typed on the phone"); localKey(k); }
    }

    /** Rebuilds the suggestion strip, but only when what it would show actually changed. */
    private void updateSuggest() {
        if (sugRow == null) return;
        if (!sSuggest) { sugRow.setVisibility(View.GONE); return; }
        java.util.List<String> cand = words == null ? new java.util.ArrayList<String>() : words.suggest(wordBuf, 3);
        StringBuilder key = new StringBuilder(wordBuf);
        for (String c : cand) key.append('|').append(c);
        if (key.toString().equals(sugShown)) return;
        sugShown = key.toString();
        sugRow.removeAllViews();
        if (cand.isEmpty()) { sugRow.setVisibility(View.GONE); return; }
        int kk = col(R.color.kb_key), tx = col(R.color.kb_key_text);
        for (int i = 0; i < cand.size(); i++) {
            final String w = cand.get(i);
            KeyView kv = keyV(w, null, kk, tx, new Runnable() { public void run() { accept(w); } }, null, null, false, W * 0.0426f, false, true);
            fit(kv, w, W * 0.0426f, false);
            sugRow.addView(kv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        }
        sugRow.setVisibility(View.VISIBLE);
    }

    /** Tapping a suggestion: erase the part of the word already typed, then type the whole word. */
    private void accept(String w) {
        int n = wordBuf.length();
        for (int i = 0; i < n; i++) sk("backspace");
        wordBuf = "";
        st(w);
        lastChar = 0;
        updateSuggest();
    }

    /** A strip key. The strip belongs to the PC in both modes, so it always goes there. */
    private void pcKey(String k, String... mods) {
        if (!hub.client.sendKey(k, mods)) flash();
    }

    private Runnable pcAct(final String k, final String... mods) { return new Runnable() { public void run() { pcKey(k, mods); } }; }
    private int lang = 0;          // 0 English, 1 Arabic
    private boolean symbols = false;
    private int symPage = 0;       // 0 numbers, 1 more symbols
    private int shift = 0;         // 0 off, 1 once, 2 caps lock
    private long lastShiftTap = 0;

    @Override public void onCreate() { super.onCreate(); hub = KbHub.get(this); words = hub.words; }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    // ---- palette: wallpaper colours (Material You) on Android 12+, purple theme below; light/dark follows the system ----
    private final java.util.HashMap<Integer, Integer> pal = new java.util.HashMap<Integer, Integer>();
    private boolean night() {
        if ("dark".equals(sTheme)) return true;
        if ("light".equals(sTheme)) return false;
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
    private int attr(Context c, int a) { return com.google.android.material.color.MaterialColors.getColor(c, a, 0xFFFF00FF); }
    private void buildPalette() {
        Context tc = com.google.android.material.color.DynamicColors.wrapContextIfAvailable(new android.view.ContextThemeWrapper(this, R.style.Theme_PhoneKB));
        pal.clear();
        pal.put(R.color.kb_bg, attr(tc, com.google.android.material.R.attr.colorSurfaceContainer));
        pal.put(R.color.kb_key, attr(tc, night() ? com.google.android.material.R.attr.colorSurfaceContainerHighest : com.google.android.material.R.attr.colorSurfaceContainerLowest));
        pal.put(R.color.kb_key_text, attr(tc, com.google.android.material.R.attr.colorOnSurface));
        pal.put(R.color.kb_special, attr(tc, com.google.android.material.R.attr.colorSecondaryContainer));
        pal.put(R.color.kb_accent, attr(tc, com.google.android.material.R.attr.colorPrimary));
        pal.put(R.color.kb_accent_text, attr(tc, com.google.android.material.R.attr.colorOnPrimary));
        // a chosen board colour replaces all six; index 0 keeps the phone's own colours
        if (sBoard > 0 && sBoard < Prefs.BOARD_COLORS.length) {
            int[] c = Prefs.BOARD_COLORS[sBoard][night() ? 1 : 0];
            pal.put(R.color.kb_bg, c[0]); pal.put(R.color.kb_key, c[1]); pal.put(R.color.kb_key_text, c[2]);
            pal.put(R.color.kb_special, c[3]); pal.put(R.color.kb_accent, c[4]); pal.put(R.color.kb_accent_text, c[5]);
        }
    }
    private int col(int id) { Integer v = pal.get(id); return v != null ? v : getResources().getColor(id); }

    @Override public void onConfigurationChanged(android.content.res.Configuration nc) {
        super.onConfigurationChanged(nc);
        if (root != null) { setInputView(onCreateInputView()); onState(lastS, ""); }
    }

    // ---- geometry (all from the screen's short side, in px) ----
    private float W;                       // short side of the screen, px
    private int px(float frac) { return Math.round(frac * W); }
    /** A vertical size: rows and gaps follow the keyboard-height setting, key widths never do. */
    private int hp(float frac) { return Math.round(frac * W * (sHeight / 100f)); }

    private float curR;                    // current key corner radius, px

    // ---- key-press preview: the pressed key's character, magnified, in a circle drawn on top of the keys ----
    private final java.util.ArrayList<KeyView> pvKeys = new java.util.ArrayList<KeyView>();
    private PreviewLayer pvLayer;
    private KeyView pvCur;
    private float pvRootX, pvRootY;        // where the keyboard view sits on screen, so the drawing lines up with the keys

    private void setBg(View v, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(curR);
        v.setBackground(g);
    }

    /**
     * The press preview: the pressed key's character, enlarged, in a filled circle that sits over the key and rises
     * above its top edge. The keyboard's own root view paints it after the keys, so it is drawn in the same window,
     * on top of everything, with no second window, no window token or focus flags, nothing the host app can clip,
     * and no height added, so the keys never shift.
     */
    private class PreviewLayer {
        String glyph;
        float cx, cy, r;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        void draw(Canvas cv) {
            if (glyph == null || glyph.length() == 0 || r <= 0) return;
            p.setStyle(Paint.Style.FILL);
            p.setColor(mix(col(R.color.kb_key), col(R.color.kb_key_text), 0.22f));
            cv.drawCircle(cx, cy, r, p);
            p.setColor(col(R.color.kb_key_text));
            p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(r * 1.80f);
            Paint.FontMetrics fm = p.getFontMetrics();
            cv.drawText(glyph, cx, cy - (fm.ascent + fm.descent) / 2f, p);
        }
    }

    /** The keyboard's root: an ordinary vertical LinearLayout that paints the press preview over its keys. */
    private class KbRoot extends LinearLayout {
        KbRoot(Context c) { super(c); }
        @Override protected void dispatchDraw(Canvas cv) {
            super.dispatchDraw(cv);
            if (pvLayer != null) pvLayer.draw(cv);
        }
    }

    /** Blends two colours; the preview bubble sits a touch lighter than a key so it reads as a layer above. */
    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    /** Marks a key as one that shows the press preview; {@code act} is what it types. */
    private void prev(KeyView kv, String glyph, Runnable act) {
        kv.preview = glyph; kv.act = act; pvKeys.add(kv);
    }

    /** Touch down on a preview key: remember where the keys are and show the circle over this one. */
    private void pvBegin(KeyView k, MotionEvent e) {
        if (!sPreview) return;
        pvFillRects();
        pvCur = k;
        pvShow(k);
    }

    /**
     * Caches every preview key's rectangle in the keyboard view's own coordinates, plus where that view starts on
     * screen, so a touch point (which arrives in screen px) can be mapped onto the keys.
     */
    private void pvFillRects() {
        if (root == null) return;
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        pvRootX = loc[0]; pvRootY = loc[1];
        for (int i = 0; i < pvKeys.size(); i++) {
            KeyView v = pvKeys.get(i);
            if (v.getParent() == null) continue;
            int x = 0, y = 0;
            for (View c = v; c != null && c != root; c = (View) c.getParent()) { x += c.getLeft(); y += c.getTop(); }
            v.scr.set(x, y, x + v.getWidth(), y + v.getHeight());
        }
    }

    /**
     * Draws the circle over {@code k}. It is pinned to that key's centre, not to the finger: the circle only moves
     * when the finger crosses onto another key, the way the one in his Gboard behaves.
     */
    private void pvShow(KeyView k) {
        if (k == null || k.preview == null || root == null) return;
        if (pvLayer == null) pvLayer = new PreviewLayer();
        float r = px(0.0590f) * (sPvSize / 100f);  // 1.5x a key's width at 100%, 128 px across at 1080
        float w = root.getWidth() > 0 ? root.getWidth() : px(1f);
        float cx = Math.max(r + px(0.0040f), Math.min(w - r - px(0.0040f), k.scr.centerX()));
        // centred on the key itself: it covers the key and pokes out a little above and below, as his Gboard does
        float cy = Math.max(r, k.scr.top + k.scr.height() / 2f);
        pvLayer.glyph = k.preview; pvLayer.cx = cx; pvLayer.cy = cy; pvLayer.r = r;
        root.invalidate();
    }

    /** Shows the circle over the key that types {@code glyph}, for the offline render harness. */
    boolean pvDemo(String glyph, float frac) {
        if (root == null || !sPreview) return false;
        if (pvLayer == null) pvLayer = new PreviewLayer();
        pvFillRects();
        for (int i = 0; i < pvKeys.size(); i++) {
            KeyView k = pvKeys.get(i);
            if (glyph.equals(k.preview) && k.getWidth() > 0) {
                pvShow(k);
                k.setAlpha(0.55f);
                return true;
            }
        }
        return false;
    }

    /**
     * Finger moved: nothing happens while it stays on the same key, so the circle does not glide. When it crosses
     * onto another key the circle jumps to that key's centre in one step, with a tick.
     */
    private void pvMove(MotionEvent e) {
        if (!sPreview) return;
        KeyView under = pvKeyAt(e.getRawX(), e.getRawY());
        if (under == null || under == pvCur) return;
        if (pvCur != null) pvCur.setAlpha(1f);
        pvCur = under;
        under.setAlpha(0.6f);
        tap(under);
        pvShow(under);
    }

    private KeyView pvKeyAt(float rawX, float rawY) {
        int x = Math.round(rawX - pvRootX), y = Math.round(rawY - pvRootY);
        for (int i = 0; i < pvKeys.size(); i++) {
            KeyView v = pvKeys.get(i);
            if (v.getParent() != null && v.scr.contains(x, y)) return v;
        }
        return null;
    }

    /** Hides the circle; a long-press popup is taking over. */
    private void pvHide() {
        if (pvLayer != null) { pvLayer.glyph = null; if (root != null) root.invalidate(); }
    }

    /** Release: hide the bubble and clear the key highlight. */
    private void pvEnd() {
        pvHide();
        for (int i = 0; i < pvKeys.size(); i++) pvKeys.get(i).setAlpha(1f);
        pvCur = null;
    }

    /** A key: text label or drawn icon, optional small hint (top right) and connection dot. */
    private class KeyView extends View {
        String label, icon, hint;
        int fg, fillBg;
        float textPx;
        boolean bold;
        int dot = 0;
        String preview;                                                // character for the press preview, null if none
        Runnable act;                                                  // what the key types (preview keys act on release)
        final android.graphics.Rect scr = new android.graphics.Rect();  // screen bounds, cached for the slide
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        KeyView(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), hgt = getHeight();
            if (icon != null) {
                cv.save(); cv.translate(w / 2, hgt / 2); float k = W / 1080f; cv.scale(k, k);
                Icons.draw(cv, icon, fg, fillBg, p);
                cv.restore();
            } else if (label != null) {
                p.setStyle(Paint.Style.FILL); p.setColor(fg); p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT); p.setTextSize(textPx * (sFont / 100f));
                Paint.FontMetrics fm = p.getFontMetrics();
                cv.drawText(label, w / 2, hgt / 2 - (fm.ascent + fm.descent) / 2, p);
            }
            if (hint != null) {
                p.setStyle(Paint.Style.FILL); p.setColor((fg & 0x00FFFFFF) | 0x8C000000); p.setTextAlign(Paint.Align.RIGHT);
                p.setTypeface(Typeface.DEFAULT); p.setTextSize(W * 0.0259f * (sFont / 100f));
                cv.drawText(hint, w - W * 0.0102f, W * 0.0259f + W * 0.0083f, p);
            }
            if (dot != 0) {
                p.setStyle(Paint.Style.FILL); p.setColor(dot);
                cv.drawCircle(w - W * 0.0148f, W * 0.0148f, W * 0.0083f, p);
            }
        }
    }

    /** Icon drawing in a 1080 px design space centred on (0,0). Shared by the keys and the toolbar. */
    private static class Icons {
        static void draw(Canvas c, String n, int col, int bg, Paint p) {
            float s = 24;
            p.setColor(col); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            if (n.equals("copy")) {
                c.drawRoundRect(new RectF(-s * .2f, -s * .95f, s * .85f, s * .35f), 6, 6, p);
                p.setStyle(Paint.Style.FILL); p.setColor(bg);
                c.drawRoundRect(new RectF(-s * .85f, -s * .35f, s * .2f, s * .95f), 6, 6, p);
                p.setStyle(Paint.Style.STROKE); p.setColor(col);
                c.drawRoundRect(new RectF(-s * .85f, -s * .35f, s * .2f, s * .95f), 6, 6, p);
            } else if (n.equals("paste")) {
                c.drawRoundRect(new RectF(-s * .8f, -s * .8f, s * .8f, s * .95f), 6, 6, p);
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(new RectF(-s * .4f, -s * 1.05f, s * .4f, -s * .5f), 5, 5, p);
            } else if (n.equals("cut")) {
                c.drawOval(new RectF(-s * .95f, s * .2f, -s * .2f, s * .95f), p);
                c.drawOval(new RectF(s * .2f, s * .2f, s * .95f, s * .95f), p);
                line(c, p, -s * .5f, s * .2f, s * .6f, -s * 1.0f); line(c, p, s * .5f, s * .2f, -s * .6f, -s * 1.0f);
            } else if (n.equals("undo")) {
                c.drawArc(new RectF(-s * .9f, -s * .7f, s * .9f, s * .95f), 200, 190, false, p);
                poly(c, p, -s * .95f, -s * .65f, -s * .95f, -s * .05f, -s * .35f, -s * .05f);
            } else if (n.equals("left") || n.equals("right") || n.equals("up") || n.equals("down")) {
                float dx = n.equals("left") ? -1 : n.equals("right") ? 1 : 0, dy = n.equals("up") ? -1 : n.equals("down") ? 1 : 0;
                float px = -dy, py = dx;
                line(c, p, -dx * s, -dy * s, dx * s, dy * s);
                poly(c, p, dx * s * .35f + px * s * .6f, dy * s * .35f + py * s * .6f, dx * s, dy * s, dx * s * .35f - px * s * .6f, dy * s * .35f - py * s * .6f);
            } else if (n.equals("tab")) {
                line(c, p, -s, 0, s * .6f, 0); poly(c, p, s * .05f, -s * .55f, s * .65f, 0, s * .05f, s * .55f); line(c, p, s, -s * .7f, s, s * .7f);
            } else if (n.equals("enter")) {
                poly(c, p, s * .9f, -s * .7f, s * .9f, s * .2f, -s * .8f, s * .2f); poly(c, p, -s * .2f, -s * .4f, -s * .8f, s * .2f, -s * .2f, s * .8f);
            } else if (n.equals("enterkey")) {
                p.setStrokeWidth(6);
                poly(c, p, 22, -18, 22, 6, -24, 6); poly(c, p, -6, -12, -24, 6, -6, 24);
            } else if (n.equals("del")) {
                p.setStrokeWidth(4);
                poly(c, p, s, 0, s * .4f, -s * .75f, -s * .9f, -s * .75f, -s * .9f, s * .75f, s * .4f, s * .75f, s, 0);
                line(c, p, -s * .5f, -s * .3f, s * .15f, s * .3f); line(c, p, s * .15f, -s * .3f, -s * .5f, s * .3f);
            } else if (n.equals("back")) {
                p.setStrokeWidth(4);
                poly(c, p, -34, 0, -12, -26, 32, -26, 32, 26, -12, 26, -34, 0); line(c, p, -2, -11, 20, 11); line(c, p, 20, -11, -2, 11);
            } else if (n.equals("shift") || n.equals("shiftOn") || n.equals("caps")) {
                p.setStrokeWidth(4);
                if (!n.equals("shift")) { p.setStyle(Paint.Style.FILL); }
                Path q = new Path(); q.moveTo(0, -24); q.lineTo(-26, 2); q.lineTo(-11, 2); q.lineTo(-11, 24); q.lineTo(11, 24); q.lineTo(11, 2); q.lineTo(26, 2); q.close();
                c.drawPath(q, p);
                if (n.equals("caps")) { p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawRect(-9, 30, 9, 34, p); }
            } else if (n.equals("gear")) {
                // three sliders, the clearest "settings" mark at this size (a cog reads as a sun when it is this small)
                p.setStrokeWidth(4);
                float[] ys = {-16, 0, 16};
                float[] xs = {-8, 10, -2};
                for (int i = 0; i < 3; i++) {
                    line(c, p, -24, ys[i], 24, ys[i]);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(xs[i], ys[i], 6, p);
                    p.setStyle(Paint.Style.STROKE);
                }
            } else if (n.equals("globe")) {
                p.setStrokeWidth(4);
                c.drawCircle(0, 0, 28, p); c.drawOval(new RectF(-12, -28, 12, 28), p); p.setStrokeWidth(3); line(c, p, -28, 0, 28, 0);
            } else if (n.equals("esc") || n.equals("home") || n.equals("end")) {
                p.setStyle(Paint.Style.FILL); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(n.equals("esc") ? 30 : n.equals("home") ? 26 : 28);
                Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText(n.equals("esc") ? "Esc" : n.equals("home") ? "Home" : "End", 0, -(fm.ascent + fm.descent) / 2, p);
            }
        }
        static void line(Canvas c, Paint p, float x0, float y0, float x1, float y1) { c.drawLine(x0, y0, x1, y1, p); }
        static void poly(Canvas c, Paint p, float... v) {
            Path q = new Path(); q.moveTo(v[0], v[1]);
            for (int i = 2; i < v.length; i += 2) q.lineTo(v[i], v[i + 1]);
            c.drawPath(q, p);
        }
    }

    /**
     * Builds a key. Plain keys act on touch down (repeating while held if asked). A key with a long-press action
     * acts on release, or runs the long action once if held for 400 ms. {@code onUp} keys (toolbar) fire on release
     * so a scroll gesture never presses them; they still repeat while held.
     */
    private KeyView keyV(String label, String icon, int bg, int fg, Runnable action, Runnable longAct, String hint,
                         boolean repeat, float textPx, boolean bold, boolean onUp) {
        return keyVV(label, icon, bg, fg, action, longAct, hint, repeat, textPx, bold, onUp, null);
    }

    // ---- long-press variants bubble ----
    View popupView(String[] vars, int sel) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        int pad = px(0.0102f);
        ll.setPadding(pad, pad, pad, pad);
        GradientDrawable g = new GradientDrawable();
        g.setColor(col(R.color.kb_key));
        g.setCornerRadius(px(0.0741f));
        ll.setBackground(g);
        ll.setElevation(px(0.0074f));
        for (int i = 0; i < vars.length; i++) {
            android.widget.TextView tv = new android.widget.TextView(this);
            tv.setText(vars[i]);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, W * 0.0648f);
            boolean on = i == sel;
            tv.setTextColor(on ? col(R.color.kb_accent_text) : col(R.color.kb_key_text));
            GradientDrawable cg = new GradientDrawable();
            cg.setShape(GradientDrawable.OVAL);
            cg.setColor(on ? col(R.color.kb_accent) : 0);
            tv.setBackground(cg);
            ll.addView(tv, new LinearLayout.LayoutParams(px(0.1204f), px(0.1204f)));
        }
        return ll;
    }

    private KeyView keyVV(String label, String icon, int bg, int fg, final Runnable action, Runnable longAct0, String hint,
                          final boolean repeat, float textPx, boolean bold, final boolean onUp, final String[] vars) {
        final Runnable longAct = longAct0;
        final KeyView t = new KeyView(this);
        t.label = label; t.icon = icon; t.hint = hint; t.fg = fg; t.fillBg = bg; t.textPx = textPx; t.bold = bold;
        if (bg != 0) setBg(t, bg);
        final float[] down = new float[2];
        final boolean[] fired = {false};
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        final Runnable rep = new Runnable() { public void run() { fired[0] = true; action.run(); h.postDelayed(this, sBsSpeed); } };
        final android.widget.PopupWindow[] pw = {null};
        final int[] sel = {0}; final int[] popX = {0};
        final Runnable lng = new Runnable() { public void run() {
            fired[0] = true; if (sHaptic > 0) t.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            pvHide();
            if (vars != null) {
                View pv = popupView(vars, 0);
                pv.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
                int[] loc = new int[2]; t.getLocationOnScreen(loc);
                int sw = getResources().getDisplayMetrics().widthPixels;
                int x = Math.max(0, Math.min(sw - pv.getMeasuredWidth(), loc[0] + t.getWidth() / 2 - pv.getMeasuredWidth() / 2));
                int y = loc[1] - pv.getMeasuredHeight() - px(0.0102f);
                android.widget.PopupWindow w = new android.widget.PopupWindow(pv, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, false);
                w.setTouchable(false); w.setClippingEnabled(false);
                try { w.showAtLocation(t, Gravity.NO_GRAVITY, x, y); pw[0] = w; popX[0] = x; sel[0] = 0; } catch (RuntimeException ex) { pw[0] = null; }
            } else longAct.run();
        } };
        t.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        t.setAlpha(0.6f);
                        tap(t);
                        fired[0] = false; down[0] = e.getX(); down[1] = e.getY();
                        if (t.preview != null) {
                            // preview keys act on release, so the key under the finger when it lifts is the one typed
                            pvBegin(t, e);
                            if (longAct != null || vars != null) h.postDelayed(lng, sLpDelay);
                        } else if (longAct != null || vars != null) h.postDelayed(lng, sLpDelay);
                        else if (onUp) { if (repeat) h.postDelayed(rep, 380); }
                        else { action.run(); if (repeat) h.postDelayed(rep, 380); }
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (pw[0] != null) {
                            int cell = px(0.1204f), pad = px(0.0102f);
                            int idx = (int) Math.floor((e.getRawX() - popX[0] - pad) / (float) cell);
                            idx = Math.max(0, Math.min(vars.length - 1, idx));
                            if (idx != sel[0]) {
                                sel[0] = idx;
                                pw[0].setContentView(popupView(vars, idx));
                                tap(t);
                            }
                            return true;
                        }
                        if (t.preview != null) { pvMove(e); return true; }
                        if (onUp && (Math.abs(e.getX() - down[0]) > slop)) { h.removeCallbacks(rep); h.removeCallbacks(lng); fired[0] = true; t.setAlpha(1f); }
                        return true;
                    case MotionEvent.ACTION_UP:
                        t.setAlpha(1f);
                        h.removeCallbacks(rep); h.removeCallbacks(lng);
                        if (pw[0] != null) { pw[0].dismiss(); pw[0] = null; pvEnd(); st(vars[sel[0]]); return true; }
                        if (t.preview != null) {
                            KeyView target = pvCur != null ? pvCur : t;
                            pvEnd();
                            if (!fired[0] && target.act != null) target.act.run();
                            return true;
                        }
                        if ((longAct != null || vars != null || onUp) && !fired[0]) action.run();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        t.setAlpha(1f);
                        h.removeCallbacks(rep); h.removeCallbacks(lng);
                        if (pw[0] != null) { pw[0].dismiss(); pw[0] = null; }
                        if (t.preview != null) pvEnd();
                        return true;
                }
                return true;
            }
        });
        return t;
    }

    private KeyView key(String label, int bg, int fg, Runnable action, float textPx, boolean bold) {
        final KeyView k = keyV(label, null, bg, fg, action, null, null, false, textPx, bold, false);
        fit(k, label, textPx, bold);
        return k;
    }
    private KeyView iconKey(String icon, int bg, int fg, Runnable action, Runnable longAct, boolean repeat) {
        return keyV(null, icon, bg, fg, action, longAct, null, repeat, 0, false, false);
    }
    /** Shrinks a multi-character label until it measurably fits the key (never clipped). */
    private void fit(final KeyView t, final String label, final float px, final boolean bold) {
        if (label.length() <= 1) return;
        t.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int tp, int r, int bt, int ol, int ot, int or, int ob) {
                if (r - l == or - ol || r - l <= 0) return;
                float avail = (r - l) * 0.9f;
                android.text.TextPaint pt = new android.text.TextPaint();
                pt.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                float sz = px;
                do { pt.setTextSize(sz); sz -= 1f; } while (pt.measureText(label) > avail && sz > px * 0.4f);
                t.textPx = sz + 1f; t.invalidate();
            }
        });
    }

    private LinearLayout row(int topMargin, int heightPx) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx);
        lp.topMargin = topMargin;
        keys.addView(r, lp);
        return r;
    }

    /** A key cell of the given weight; the drawn key is inset by half a key gap on every side. */
    private void add(LinearLayout r, View k, float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight);
        int g = px(0.0111f) / 2;
        lp.setMargins(g, 0, g, 0);
        r.addView(k, lp);
    }
    private void gap(LinearLayout r, float weight) {
        r.addView(new View(this), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight));
    }

    private static String[] tokens(String row) {
        if (row.indexOf(' ') >= 0) return row.split(" ");
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        for (int i = 0; i < row.length(); ) { int cp = row.codePointAt(i); i += Character.charCount(cp); out.add(new String(Character.toChars(cp))); }
        return out.toArray(new String[0]);
    }

    private Runnable keyAct(final String k, final String... mods) { return new Runnable() { public void run() { sk(k, mods); } }; }
    private void picker() { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker(); }

    /** Opens the settings screen from the gear in the top strip. */
    private void settings() {
        try {
            android.content.Intent i = new android.content.Intent(this, SettingsActivity.class);
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (RuntimeException e) { toast("Settings: " + e); }
    }

    @Override public View onCreateInputView() {
        loadSettings();
        buildPalette();
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        W = Math.min(dm.widthPixels, dm.heightPixels);
        pvLayer = null; pvCur = null;
        target = sTargetOpen;          // which field the keys type into when the keyboard opens
        root = new KbRoot(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        int bgc = col(R.color.kb_bg);
        root.setBackgroundColor(sAlpha >= 100 ? bgc : (bgc & 0x00FFFFFF) | (Math.round(255 * sAlpha / 100f) << 24));
        if (sAlpha < 100 && getWindow() != null && getWindow().getWindow() != null) {
            // let the app behind the keyboard show through the board
            try { getWindow().getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0)); } catch (RuntimeException ignored) {}
        }
        int sp = px(0.0111f) - px(0.0111f) / 2;      // side margin minus the half gap each key already has
        root.setPadding(sp, 0, sp, 0);

        // top strip: PC keys, scrollable
        HorizontalScrollView sv = new HorizontalScrollView(this);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        // first cell: where the body keys type. Tap toggles Phone / PC; nothing else changes it.
        targetKey = keyV(targetLabel(), null, col(R.color.kb_bg), col(R.color.kb_key_text), new Runnable() { public void run() { toggleTarget(); } }, null, null, false, W * 0.0300f, true, true);
        strip.addView(targetKey, new LinearLayout.LayoutParams(px(0.1296f), hp(0.0972f)));
        for (String[] it : PC) {
            final String k = it[1]; final String m = it[2];
            boolean rep = k.equals("left") || k.equals("right") || k.equals("up") || k.equals("down") || k.equals("delete");
            KeyView kv = keyV(null, it[0], col(R.color.kb_bg), col(R.color.kb_key_text), m.isEmpty() ? pcAct(k) : pcAct(k, m), null, null, rep, 0, false, true);
            strip.addView(kv, new LinearLayout.LayoutParams(px(0.1296f), hp(0.0972f)));
        }
        sv.addView(strip);
        // the settings gear sits at the end of the strip and never scrolls out of reach
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.addView(sv, new LinearLayout.LayoutParams(0, hp(0.0972f), 1f));
        KeyView gear = keyV(null, "gear", col(R.color.kb_bg), col(R.color.kb_key_text), new Runnable() { public void run() { settings(); } }, null, null, false, 0, false, true);
        bar.addView(gear, new LinearLayout.LayoutParams(px(0.0972f), hp(0.0972f)));
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, hp(0.0972f)));

        // suggestion strip: hidden unless the setting is on and there is something to suggest
        sugRow = new LinearLayout(this);
        sugRow.setOrientation(LinearLayout.HORIZONTAL);
        sugRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        sugRow.setVisibility(View.GONE);
        sugShown = "";
        root.addView(sugRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, hp(0.0900f)));

        keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.VERTICAL);
        root.addView(keys, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        render();
        updateSuggest();
        onState(lastS, "");
        return root;
    }

    private void render() {
        if (keys == null) return;
        keys.removeAllViews();
        pvKeys.clear();
        curR = W * 0.000125f * sRadius;        // 100 = the v6.0 corners, 0 = square
        int kk = col(R.color.kb_key), tx = col(R.color.kb_key_text), sp = col(R.color.kb_special);
        int rh = hp(0.1144f), rowGap = hp(0.0287f);
        boolean latin = !symbols && lang == 0;
        boolean cap = latin && (shift > 0 || (sAutoCap && sentenceStart));
        String[] rows = symbols ? (symPage == 1 ? SYM2 : SYM) : (lang == 0 ? EN : AR);
        if (sNumRow && !symbols) {
            LinearLayout nr = row(hp(0.0194f), hp(0.0850f));
            final String digs = "1234567890";
            for (int i = 0; i < digs.length(); i++) {
                final String d = String.valueOf(digs.charAt(i));
                add(nr, key(d, kk, tx, new Runnable() { public void run() { st(d); } }, W * 0.0500f, false), 1);
            }
        }
        for (int ri = 0; ri < 3; ri++) {
            LinearLayout r = row(ri == 0 ? (sNumRow && !symbols ? rowGap : hp(0.0194f)) : rowGap, rh);
            String[] toks = tokens(rows[ri]);
            boolean last = ri == 2;
            if (ri == 1 && latin) gap(r, 0.5f);
            if (last && latin) {
                add(r, iconKey(shift == 2 ? "caps" : shift == 1 ? "shiftOn" : "shift", shift > 0 ? col(R.color.kb_accent) : sp, shift > 0 ? col(R.color.kb_accent_text) : tx, new Runnable() { public void run() { tapShift(); } }, null, false), 1.5f);
            } else if (last && symbols) {
                final String lab = symPage == 0 ? "=\\<" : "?123";
                add(r, key(lab, sp, tx, new Runnable() { public void run() { symPage = symPage == 0 ? 1 : 0; render(); } }, W * 0.0352f, true), 1.5f);
            }
            for (int i = 0; i < toks.length; i++) {
                final String ch = toks[i];
                final String shown = cap ? ch.toUpperCase(java.util.Locale.ROOT) : ch;
                final boolean lat = latin;
                final Runnable act = new Runnable() { public void run() { typeChar(shown); } };
                float tp = W * (symbols ? 0.0556f : 0.0593f);
                if (ri == 0 && !symbols && i < 10) {
                    final String dig = String.valueOf((i + 1) % 10);
                    KeyView kv = keyV(shown, null, kk, tx, act, new Runnable() { public void run() { st(dig); } }, dig, false, tp, false, false);
                    prev(kv, shown, act);
                    add(r, kv, 1);
                } else if (!symbols && lang == 1 && VAR.containsKey(ch)) {
                    KeyView kv = keyVV(shown, null, kk, tx, act, null, null, false, tp, false, false, VAR.get(ch));
                    prev(kv, shown, act);
                    add(r, kv, 1);
                } else {
                    KeyView kv = key(shown, kk, tx, act, tp, false);
                    prev(kv, shown, act);
                    add(r, kv, 1);
                }
            }
            if (ri == 1 && latin) gap(r, 0.5f);
            if (last) {
                add(r, iconKey("back", sp, tx, keyAct("backspace"), null, true), (!symbols && lang == 1) ? 1f : 1.5f);
            }
        }
        // bottom row: weights from the measured x ranges
        LinearLayout b = row(hp(0.0324f), hp(0.1102f));
        add(b, key(symbols ? "abc" : "?123", sp, tx, new Runnable() { public void run() { symbols = !symbols; symPage = 0; render(); } }, W * 0.0370f, true), 1.45f);
        final String comma = lang == 0 ? "," : "\u060C";
        final Runnable commaAct = new Runnable() { public void run() { st(comma); } };
        KeyView commaK = key(comma, kk, tx, commaAct, W * 0.0593f, false);
        prev(commaK, comma, commaAct);
        add(b, commaK, 1f);
        globe = iconKey("globe", sp, tx, new Runnable() { public void run() { lang = 1 - lang; shift = 0; render(); } }, new Runnable() { public void run() { picker(); } }, false);
        add(b, globe, 1f);
        int bh = hp(0.1102f);
        float save = curR;
        KeyView space = keyV(lang == 0 ? "English" : "\u0627\u0644\u0639\u0631\u0628\u064A\u0629", null, kk, tx, keyAct("space"), new Runnable() { public void run() { if (sSpaceLang) { lang = 1 - lang; shift = 0; render(); } else picker(); } }, null, false, W * 0.0352f, true, false);
        fit(space, lang == 0 ? "English" : "\u0627\u0644\u0639\u0631\u0628\u064A\u0629", W * 0.0352f, true);
        add(b, space, 4f);
        final Runnable dotAct = new Runnable() { public void run() { st("."); } };
        KeyView dotK = key(".", kk, tx, dotAct, W * 0.0593f, false);
        prev(dotK, ".", dotAct);
        add(b, dotK, 1f);
        curR = bh / 2f;
        add(b, iconKey("enterkey", col(R.color.kb_accent), col(R.color.kb_accent_text), keyAct("enter"), null, false), 1.45f);
        curR = save;
        applyDot();
        updateTargetKey();
    }

    private void tapShift() {
        long now = System.currentTimeMillis();
        if (shift == 2) shift = 0;
        else if (shift == 1 && now - lastShiftTap < 400) shift = 2;
        else shift = shift == 1 ? 0 : 1;
        lastShiftTap = now;
        render();
    }

    private void typeChar(String s) {
        st(s);
        if (shift == 1) { shift = 0; render(); }
    }

    // ---- lifecycle: connect only while the keyboard is on screen ----
    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        ownField = info != null && getPackageName().equals(info.packageName);
        reloadIfChanged();
        if (!acquired) { acquired = true; hub.acquire(); hub.addListener(this); }
    }

    /** Picks up a settings change made while the keyboard was already in memory. */
    private void reloadIfChanged() {
        int h0 = sHeight, f0 = sFont, b0 = sBoard, r0 = sRadius, p0 = sPvSize, a0 = sAlpha, n0 = sNumRow ? 1 : 0;
        boolean s0 = sSuggest;
        String th0 = sTheme;
        loadSettings();
        boolean rebuild = h0 != sHeight || f0 != sFont || b0 != sBoard || r0 != sRadius || p0 != sPvSize || a0 != sAlpha
            || n0 != (sNumRow ? 1 : 0) || s0 != sSuggest || !th0.equals(sTheme);
        if (rebuild && root != null) { setInputView(onCreateInputView()); onState(lastS, ""); }
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        if (words != null) words.flush();
        release();
    }

    @Override public void onWindowShown() {
        super.onWindowShown();
        if (!acquired) { acquired = true; hub.acquire(); hub.addListener(this); }
    }

    @Override public void onWindowHidden() { super.onWindowHidden(); release(); }

    @Override public void onDestroy() { release(); super.onDestroy(); }

    private void release() {
        if (acquired) { acquired = false; hub.removeListener(this); hub.release(); }
    }

    private void applyDot() {
        int d = lastS == PhoneKbClient.State.CONNECTED ? col(R.color.kb_ok) : col(R.color.kb_bad);
        if (globe != null) { globe.dot = d; globe.invalidate(); }
        if (targetKey != null) { targetKey.dot = d; targetKey.invalidate(); }
    }

    // ---- typing target: the phone's own field, or the PC ----
    private String targetLabel() {
        if (target == 1) return "PC";
        return lang == 1 ? "\u0627\u0644\u0647\u0627\u062a\u0641" : "Phone";
    }

    /** Shows which field the body keys type into: the word plus the connection dot, accent coloured for the PC. */
    private void updateTargetKey() {
        if (targetKey == null) return;
        targetKey.label = targetLabel();
        targetKey.fg = col(target == 1 ? R.color.kb_accent : R.color.kb_key_text);
        targetKey.invalidate();
        applyDot();
    }

    private void toggleTarget() {
        target = 1 - target;
        tap(targetKey);
        updateTargetKey();
    }

    @Override public void onState(PhoneKbClient.State s, String d) {
        lastS = s;
        applyDot();
    }
}
