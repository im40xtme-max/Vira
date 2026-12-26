package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Lira sign-in: email, then the emailed code, then the profile for new users. */
public class LiraLoginActivity extends Activity {
    private static final int BLUE = 0xFF2EA6FF;
    private LinearLayout box;
    private TextView error, next;
    private String mail;
    private boolean busy;
    private int step;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(28), dp(70), dp(28), dp(28));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF1C242F);
        scroll.addView(box);
        setContentView(scroll);
        emailStep();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int size, int color, int top) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(top), 0, 0);
        box.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(2), stroke);
        return d;
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF7D8B99);
        e.setBackground(shape(0, BLUE, 10));
        e.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(20);
        box.addView(e, p);
        return e;
    }

    private void start(int newStep, String emoji, String title, String about) {
        step = newStep;
        busy = false;
        box.removeAllViews();
        text(emoji, 56, Color.WHITE, 0);
        text(title, 21, Color.WHITE, 18);
        text(about, 14, 0xFF8B98A5, 10);
    }

    private void end(View.OnClickListener action) {
        error = text("", 14, 0xFFFF6B6B, 14);
        next = new TextView(this);
        next.setText("→");
        next.setTextSize(28);
        next.setTextColor(Color.WHITE);
        next.setGravity(Gravity.CENTER);
        next.setBackground(shape(BLUE, 0, 30));
        next.setOnClickListener(action);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(60), dp(60));
        p.topMargin = dp(20);
        p.gravity = Gravity.END;
        box.addView(next, p);
    }

    private boolean wait(String message) {
        if (busy) return false;
        busy = true;
        error.setText(message);
        return true;
    }

    private void fail(String problem) {
        busy = false;
        error.setText(problem);
    }

    private void emailStep() {
        start(0, "✉️", "ایمیل ورود را وارد کنید", "کد ورود Lira به‌جای پیامک، به ایمیل شما فرستاده می‌شود.");
        EditText email = field("ایمیل", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        if (mail != null) email.setText(mail);
        end(v -> {
            mail = email.getText().toString().trim();
            if (!mail.contains("@")) {
                error.setText("ایمیل را درست وارد کنید.");
                return;
            }
            if (!wait("در حال ارسال کد…")) return;
            LiraOffline.sendCode(mail, problem -> {
                if (problem == null) codeStep();
                else fail(problem);
            });
        });
    }

    private void codeStep() {
        start(1, "📩", "ایمیل خود را ببینید", "کد ۶ رقمی فرستاده‌شده به " + mail + " را وارد کنید.");
        TextView[] cells = new TextView[6];
        LinearLayout row = new LinearLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for (int i = 0; i < 6; i++) {
            TextView c = new TextView(this);
            c.setTextSize(22);
            c.setTextColor(Color.WHITE);
            c.setGravity(Gravity.CENTER);
            c.setBackground(shape(0, i == 0 ? BLUE : 0xFF3A4654, 8));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(42), dp(50));
            p.setMargins(dp(4), 0, dp(4), 0);
            row.addView(c, p);
            cells[i] = c;
        }
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        input.setCursorVisible(false);
        input.setTextColor(0);
        input.setBackground(null);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(row, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        frame.addView(input, new FrameLayout.LayoutParams(-1, dp(50)));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = dp(24);
        box.addView(frame, fp);
        end(v -> check(input.getText().toString()));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                for (int i = 0; i < 6; i++) {
                    cells[i].setText(i < s.length() ? String.valueOf(s.charAt(i)) : "");
                    cells[i].setBackground(shape(0, i <= s.length() ? BLUE : 0xFF3A4654, 8));
                }
                if (s.length() == 6) check(s.toString());
            }
        });
        input.requestFocus();
        input.postDelayed(() -> ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(input, 0), 300);
    }

    private void check(String code) {
        if (code.length() != 6 || !wait("در حال بررسی…")) return;
        LiraOffline.verify(mail, code, result -> {
            if (result == null) enter();
            else if (LiraOffline.NEW.equals(result)) profileStep();
            else fail(result);
        });
    }

    private void profileStep() {
        start(2, "👤", "اطلاعات پروفایل", "نام و نام کاربری خود را وارد کنید.");
        EditText name = field("نام (الزامی)", InputType.TYPE_CLASS_TEXT);
        EditText last = field("نام خانوادگی (اختیاری)", InputType.TYPE_CLASS_TEXT);
        EditText user = field("نام کاربری (انگلیسی، حداقل ۴ حرف)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        end(v -> {
            String n = (name.getText().toString().trim() + " " + last.getText().toString().trim()).trim();
            String u = user.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            if (n.isEmpty() || !u.matches("[a-z0-9_]{4,32}")) {
                error.setText("نام و نام کاربری را درست وارد کنید.");
                return;
            }
            if (!wait("در حال ذخیره…")) return;
            LiraOffline.setProfile(n, u, problem -> {
                if (problem == null) enter();
                else fail(problem);
            });
        });
    }

    @Override
    public void onBackPressed() {
        if (step == 1) emailStep();
        else super.onBackPressed();
    }

    private void enter() {
        UserConfig config = UserConfig.getInstance(0);
        config.setCurrentUser(LiraOffline.me());
        config.saveConfig(true);
        // restart so the whole app loads with this account
        Intent start = getPackageManager().getLaunchIntentForPackage(getPackageName());
        start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        AndroidUtilities.runOnUIThread(() -> {
            startActivity(start);
            Runtime.getRuntime().exit(0);
        }, 800);
    }
}
