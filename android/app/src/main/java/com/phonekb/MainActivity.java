package com.phonekb;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanIntentResult;
import com.journeyapps.barcodescanner.ScanOptions;

public class MainActivity extends AppCompatActivity implements KbHub.StateListener {
    private KbHub hub;
    private PhoneKbClient client;
    private TextView title, detail, note;
    private View dot, scanBtn;
    private EditText typeInput;
    private String prev = "";
    private boolean muting = false;
    private PhoneKbClient.State lastState = PhoneKbClient.State.SEARCHING;
    private ActivityResultLauncher<ScanOptions> scanner;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        hub = KbHub.get(this);
        client = hub.client;
        title = findViewById(R.id.statusTitle);
        detail = findViewById(R.id.statusDetail);
        note = findViewById(R.id.typeNote);
        dot = findViewById(R.id.statusDot);
        scanBtn = findViewById(R.id.scanBtn);
        typeInput = findViewById(R.id.typeInput);

        // Edge-to-edge (Android 15 ignores adjustResize): keep the type box above the status bar, nav bar and keyboard.
        final View root = findViewById(R.id.root);
        final int padL = root.getPaddingLeft(), padR = root.getPaddingRight();
        ViewCompat.setOnApplyWindowInsetsListener(root, new androidx.core.view.OnApplyWindowInsetsListener() {
            @Override public WindowInsetsCompat onApplyWindowInsets(View v, WindowInsetsCompat w) {
                Insets sb = w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                Insets ime = w.getInsets(WindowInsetsCompat.Type.ime());
                v.setPadding(padL + sb.left, sb.top, padR + sb.right, Math.max(sb.bottom, ime.bottom));
                return WindowInsetsCompat.CONSUMED;
            }
        });

        scanner = registerForActivityResult(new ScanContract(), new ActivityResultCallback<ScanIntentResult>() {
            @Override public void onActivityResult(ScanIntentResult r) {
                String c = r.getContents();
                if (c == null) { if (lastState == PhoneKbClient.State.NEED_PAIR) codeDialog(); return; }
                if (client.pairFromUri(c)) { title.setText(R.string.st_pairing); }
                else Toast.makeText(MainActivity.this, R.string.bad_qr, Toast.LENGTH_LONG).show();
            }
        });
        scanBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { scan(); } });
        findViewById(R.id.setBtn).setOnClickListener(new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(MainActivity.this, SettingsActivity.class)); } });
        findViewById(R.id.menuBtn).setOnClickListener(new View.OnClickListener() { public void onClick(View v) { menu(v); } });

        MaterialSwitch sw = findViewById(R.id.clipSwitch);
        sw.setChecked(hub.clipSync());
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton v, boolean on) { hub.setClipSync(on); }
        });

        typeInput.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable e) {
                if (muting) return;
                String now = e.toString();
                int p = 0, max = Math.min(prev.length(), now.length());
                while (p < max && prev.charAt(p) == now.charAt(p)) p++;
                int removed = prev.length() - p;
                for (int i = 0; i < removed; i++) client.sendKey("backspace");
                if (now.length() > p) client.sendText(now.substring(p));
                prev = now;
                if (prev.length() > 500) { muting = true; e.clear(); muting = false; prev = ""; }
            }
        });

        SharedPreferences sp = getSharedPreferences("phonekb", Context.MODE_PRIVATE);
        if (!sp.getBoolean("first_run_done", false)) {
            sp.edit().putBoolean("first_run_done", true).apply();   // shown once, never again
            firstRunSheet();
        }
        onState(PhoneKbClient.State.SEARCHING, "");
    }

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void scan() {
        ScanOptions o = new ScanOptions();
        o.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
        o.setPrompt(getString(R.string.scan_prompt));
        o.setBeepEnabled(false);
        o.setOrientationLocked(false);
        scanner.launch(o);
    }

    private void codeDialog() {
        final EditText in = new EditText(this);
        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        in.setHint(R.string.code_hint);
        in.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        new AlertDialog.Builder(this).setTitle(R.string.code_title).setView(in)
            .setPositiveButton(R.string.code_ok, new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) { String c = in.getText().toString().trim(); if (c.length() >= 6) { client.pair(c); title.setText(R.string.st_pairing); } }
            }).setNegativeButton(R.string.cancel, null).show();
    }

    private void menu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor, Gravity.START);
        m.getMenu().add(0, 1, 0, R.string.menu_repair);
        m.getMenu().add(0, 2, 1, R.string.menu_forget);
        m.getMenu().add(0, 3, 2, R.string.menu_pick);
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) {
                if (it.getItemId() == 1) scan();
                else if (it.getItemId() == 2) client.forget();
                else pickKeyboard();
                return true;
            }
        });
        m.show();
    }

    private void pickKeyboard() {
        InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        boolean on = false;
        for (InputMethodInfo i : m.getEnabledInputMethodList()) if (getPackageName().equals(i.getPackageName())) on = true;
        if (!on) startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
        else m.showInputMethodPicker();
    }

    private void firstRunSheet() {
        BottomSheetDialog d = new BottomSheetDialog(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        l.setPadding(dp(24), dp(24), dp(24), dp(24));
        TextView t = new TextView(this);
        t.setText(R.string.fr_title); t.setTextSize(20); t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setTextColor(MaterialColors.getColor(l, com.google.android.material.R.attr.colorOnSurface));
        l.addView(t);
        int[] ids = {R.string.fr_1, R.string.fr_2, R.string.fr_3};
        for (int i = 0; i < 3; i++) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.topMargin = dp(18); r.setLayoutParams(rp);
            TextView n = new TextView(this);
            n.setText(String.valueOf(i + 1)); n.setGravity(Gravity.CENTER); n.setTextSize(15); n.setTypeface(null, android.graphics.Typeface.BOLD);
            n.setTextColor(MaterialColors.getColor(l, com.google.android.material.R.attr.colorOnSecondaryContainer));
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
            g.setColor(MaterialColors.getColor(l, com.google.android.material.R.attr.colorSecondaryContainer)); n.setBackground(g);
            r.addView(n, new LinearLayout.LayoutParams(dp(32), dp(32)));
            TextView s = new TextView(this);
            s.setText(ids[i]); s.setTextSize(16);
            s.setTextColor(MaterialColors.getColor(l, com.google.android.material.R.attr.colorOnSurface));
            LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(-2, -2); sp2.setMarginStart(dp(12));
            r.addView(s, sp2);
            l.addView(r);
        }
        MaterialButton ok = new MaterialButton(this);
        ok.setText(R.string.fr_ok); ok.setTextSize(18); ok.setCornerRadius(dp(28));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(56)); bp.topMargin = dp(28);
        final BottomSheetDialog dd = d;
        ok.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dd.dismiss(); } });
        l.addView(ok, bp);
        d.setContentView(l);
        d.show();
    }

    @Override protected void onStart() { super.onStart(); hub.acquire(); hub.addListener(this); }

    @Override protected void onStop() { super.onStop(); hub.removeListener(this); hub.release(); }

    private void setDot(int color) {
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color);
        dot.setBackground(g);
        GradientDrawable g2 = new GradientDrawable(); g2.setShape(GradientDrawable.OVAL); g2.setColor(color); g2.setSize(dp(8), dp(8));
        note.setCompoundDrawablesRelativeWithIntrinsicBounds(g2, null, null, null);
    }

    @Override public void onState(PhoneKbClient.State s, String d) {
        lastState = s;
        boolean ok = s == PhoneKbClient.State.CONNECTED;
        boolean nt = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int green = Color.parseColor(nt ? "#7FD99A" : "#1B7F3B"), red = Color.parseColor(nt ? "#F2B8B5" : "#B3261E"), amber = Color.parseColor(nt ? "#FFD479" : "#8A5A00");
        String det = "";
        switch (s) {
            case CONNECTED: title.setText(R.string.st_connected); det = d == null ? "" : d; break;
            case SEARCHING: title.setText(R.string.st_searching); break;
            case CONNECTING: title.setText(R.string.st_connecting); break;
            case RECONNECTING: title.setText(R.string.st_reconnecting); break;
            default:
                title.setText(R.string.st_need_pair);
                det = "bad_code".equals(d) ? getString(R.string.d_bad_code) : "unauthorized".equals(d) ? getString(R.string.d_unauthorized)
                    : "pairing_closed".equals(d) ? getString(R.string.d_closed) : "locked".equals(d) ? getString(R.string.d_locked) : "";
        }
        detail.setText(det);
        detail.setVisibility(det.length() > 0 ? View.VISIBLE : View.GONE);
        scanBtn.setVisibility(s == PhoneKbClient.State.NEED_PAIR ? View.VISIBLE : View.GONE);
        setDot(ok ? green : (s == PhoneKbClient.State.NEED_PAIR || s == PhoneKbClient.State.SEARCHING) ? red : amber);
        note.setText(ok ? R.string.note_ok : R.string.note_off);
    }
}
