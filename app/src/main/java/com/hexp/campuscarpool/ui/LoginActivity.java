package com.hexp.campuscarpool.ui;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;

public final class LoginActivity extends BaseActivity {
    private EditText username;
    private EditText password;
    private TextView error;

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (session.active() != null) {
            replaceTask(MainActivity.class);
            return;
        }

        setContentView(R.layout.activity_login);
        Ui.applyInsets(findViewById(R.id.login_root));
        LinearLayout screen = findViewById(R.id.login_content);
        Cards.illustration(screen, R.drawable.art_trip, "校园拼车", "丰台校区  ·  比较路线，约同学一起出发");

        LinearLayout form = Ui.card(this, Ui.SURFACE);
        Ui.heading(form, "登录");
        username = Ui.field(form, R.id.username, "演示账号", "demo_a 或 demo_b",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, 32);
        password = Ui.field(form, R.id.password, "密码", "输入演示密码",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 32);
        password.setImeOptions(EditorInfo.IME_ACTION_GO);
        password.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            signIn();
            return true;
        });
        error = Ui.text(this, "", 14, Ui.ERROR, true);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error.setVisibility(View.GONE);
        Ui.add(form, error, 7);
        Button login = Ui.button(this, "登录", true, view -> signIn());
        login.setId(R.id.login_action);
        Ui.add(form, login, 15);
        Ui.add(screen, form, 15);

        Ui.add(screen, Ui.text(this, "快速填入演示账号", 14, Ui.INK, true), 16);
        LinearLayout choices = Ui.row(this);
        Ui.weight(choices, Ui.button(this, "同学 A", false, view -> fillDemo("demo_a")));
        View gap = new View(this);
        choices.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        Ui.weight(choices, Ui.button(this, "同学 B", false, view -> fillDemo("demo_b")));
        Ui.add(screen, choices, 7);
        Ui.caption(screen, "同一部手机切换两个账号，演示发布和报名。");
        screen.requestFocus();
    }

    private void fillDemo(String user) {
        username.setText(user);
        password.setText(Session.DEMO_PASSWORD);
        error.setVisibility(View.GONE);
        Ui.hideKeyboard(this);
    }

    private void signIn() {
        if (session.signIn(username.getText().toString(), password.getText().toString())) {
            Ui.hideKeyboard(this);
            replaceTask(MainActivity.class);
        } else {
            error.setText(R.string.demo_sign_in_error);
            error.setVisibility(View.VISIBLE);
        }
    }
}
