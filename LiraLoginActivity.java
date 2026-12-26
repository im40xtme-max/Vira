package org.telegram.messenger;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Email sign-in and sign-up for Lira. */
public class LiraLoginActivity extends Activity {
    private boolean signUp;
    private LinearLayout box;
    private EditText email, password, name, username;
    private TextView title, error, toggle;
    private Button submit;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad * 3, pad, pad);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        title = text(24, Color.WHITE);
        name = field("نام", InputType.TYPE_CLASS_TEXT);
        username = field("نام کاربری (انگلیسی، حداقل ۴ حرف)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        email = field("ایمیل", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password = field("رمز (حداقل ۶ حرف)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        error = text(14, 0xFFFF6B6B);
        submit = new Button(this);
        submit.setAllCaps(false);
        box.addView(submit);
        toggle = text(15, 0xFF62B0F0);
        toggle.setPadding(0, pad, 0, 0);
        toggle.setOnClickListener(v -> mode(!signUp));
        submit.setOnClickListener(v -> submit());
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF1C242F);
        scroll.addView(box);
        setContentView(scroll);
        mode(false);
    }

    private TextView text(int size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        return t;
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF7D8B99);
        box.addView(e);
        return e;
    }

    private void mode(boolean up) {
        signUp = up;
        title.setText(up ? "ساخت حساب Lira" : "ورود به Lira");
        name.setVisibility(up ? View.VISIBLE : View.GONE);
        username.setVisibility(up ? View.VISIBLE : View.GONE);
        submit.setText(up ? "ثبت‌نام" : "ورود");
        toggle.setText(up ? "حساب دارم؛ ورود" : "حساب ندارم؛ ثبت‌نام");
        error.setText("");
    }

    private void submit() {
        String mail = email.getText().toString().trim();
        String pass = password.getText().toString();
        String n = name.getText().toString().trim();
        String u = username.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        if (!mail.contains("@") || pass.length() < 6) {
            error.setText("ایمیل و رمز را درست وارد کنید.");
            return;
        }
        if (signUp && (n.isEmpty() || !u.matches("[a-z0-9_]{4,32}"))) {
            error.setText("نام و نام کاربری را درست وارد کنید.");
            return;
        }
        submit.setEnabled(false);
        error.setText("در حال اتصال…");
        LiraOffline.auth(signUp, mail, pass, n, u, problem -> {
            if (problem != null) {
                submit.setEnabled(true);
                error.setText(problem);
                return;
            }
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
        });
    }
}
