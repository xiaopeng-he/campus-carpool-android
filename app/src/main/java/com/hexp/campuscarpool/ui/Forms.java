package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.R;

final class Forms {
    private Forms() {}

    static LinearLayout section(LinearLayout parent, String title, int icon) {
        Context c = parent.getContext();
        LinearLayout panel = Inbox.group(parent, parent.getChildCount() == 0 ? 0 : 12);
        int inset = c.getResources().getDimensionPixelSize(R.dimen.card_padding);
        panel.setPadding(inset, inset, inset, inset);
        if (title != null) {
            TextView label = Ui.text(c, title, 18, Ui.INK, true);
            label.setAccessibilityHeading(true);
            if (icon != 0) {
                label.setCompoundDrawablesRelative(Inbox.glyph(c, icon, Ui.PRIMARY, 21), null, null, null);
                label.setCompoundDrawablePadding(Ui.dp(c, 10));
            }
            Ui.add(panel, label, 0);
        }
        return panel;
    }

    static void rule(LinearLayout parent) {
        Context c = parent.getContext();
        View line = new View(c);
        line.setBackgroundColor(0xffe6eaf0);
        parent.addView(line, new LinearLayout.LayoutParams(-1, Ui.dp(c, 1)));
    }

    // Measure in dp with a font-scale allowance; never squeeze the two values into half a row.
    static LinearLayout[] pair(LinearLayout panel) {
        Context c = panel.getContext();
        android.content.res.Configuration config = c.getResources().getConfiguration();
        if (config.screenWidthDp < 304 * config.fontScale) return new LinearLayout[]{panel, panel};
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.TOP);
        LinearLayout left = Ui.column(c);
        LinearLayout right = Ui.column(c);
        Ui.weight(row, left);
        row.addView(new View(c), new LinearLayout.LayoutParams(Ui.dp(c, 12), 1));
        Ui.weight(row, right);
        Ui.add(panel, row, 0);
        return new LinearLayout[]{left, right};
    }

    static void selector(Button b, int icon, boolean filled) {
        Context c = b.getContext();
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setTextColor(Ui.INK);
        b.setHintTextColor(Ui.MUTED);
        b.setBackground(Ui.surface(c, filled ? Ui.PAPER : 0, 12, 0));
        b.setMinHeight(Ui.dp(c, 50));
        b.setCompoundDrawablePadding(Ui.dp(c, 10));
        Drawable start = icon == 0 ? null : c.getDrawable(icon).mutate();
        if (start != null) start.setBounds(0, 0, Ui.dp(c, 22), Ui.dp(c, 22));
        b.setCompoundDrawablesRelative(start, null, Inbox.glyph(c, filled ? R.drawable.ic_form_down
                : R.drawable.ic_inbox_chevron, Ui.MUTED, 19), null);
        Ui.pad(b, filled ? 12 : 4, 8);
    }

    static void entry(EditText field) {
        Context c = field.getContext();
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_focused}, Ui.shape(c, Ui.WHITE, 12, Ui.PRIMARY));
        background.addState(new int[0], Ui.shape(c, Ui.PAPER, 12, 0));
        field.setBackground(background);
        field.setTextSize(15);
        Ui.pad(field, 12, 10);
    }

    static void watch(TextView field, Runnable changed) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) { changed.run(); }
        });
    }

    static int length(CharSequence text) {
        String value = text.toString().trim();
        return value.codePointCount(0, value.length());
    }

    static void counter(LinearLayout parent, EditText input, int max) {
        TextView count = Ui.text(input.getContext(), "", 12, Ui.MUTED, false);
        count.setGravity(Gravity.END);
        Ui.add(parent, count, 4);
        Runnable changed = () -> {
            int n = length(input.getText());
            String value = n + " / " + max;
            count.setText(value);
            count.setTextColor(n > max ? Ui.ERROR : Ui.MUTED);
        };
        watch(input, changed);
        changed.run();
    }

    // One persistent, field-local correction at a time; keep all other inputs intact.
    static final class Feedback {
        private TextView target;
        private TextView error;

        void bind(TextView... fields) {
            for (TextView field : fields) watch(field, () -> {
                if (target == field) clear();
            });
        }

        void clear() {
            if (error != null) ((LinearLayout) error.getParent()).removeView(error);
            target = null;
            error = null;
        }

        void show(TextView field, String message) {
            clear();
            Context c = field.getContext();
            target = field;
            LinearLayout parent = (LinearLayout) field.getParent();
            error = Ui.text(c, message, 14, Ui.ERROR, true);
            error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
            error.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 6));
            parent.addView(error, parent.indexOfChild(field) + 1, new LinearLayout.LayoutParams(-1, -2));
            if (field instanceof EditText) field.requestFocus();
            else if (c instanceof android.app.Activity activity) Ui.hideKeyboard(activity);
            error.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                        int ol, int ot, int or, int ob) {
                    v.removeOnLayoutChangeListener(this);
                    v.post(() -> {
                        if (v.getParent() != null) v.requestRectangleOnScreen(
                                new Rect(0, -field.getHeight() - Ui.dp(c, 28), r - l, b - t + Ui.dp(c, 12)), true);
                    });
                }
            });
        }
    }
}
