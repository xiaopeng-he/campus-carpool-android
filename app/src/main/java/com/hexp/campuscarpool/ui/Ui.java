package com.hexp.campuscarpool.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;

import com.hexp.campuscarpool.domain.TripTime;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.function.Consumer;

final class Ui {
    static final int PAPER = 0xfff5f6f1;
    static final int SURFACE = 0xfffcfdf8;
    static final int WHITE = 0xffffffff;
    static final int INK = 0xff172820;
    static final int MUTED = 0xff536459;
    static final int OUTLINE = 0xffdfe7dc;
    static final int FOREST = 0xff104b3a;
    static final int GREEN = 0xff14634e;
    static final int SAGE = 0xffe7f1e5;
    static final int LIME = 0xffd3eb83;
    static final int CREAM = 0xfff7f0d9;
    static final int ERROR = 0xffa43832;

    private Ui() {}

    static int dp(Context context, float points) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, points,
                context.getResources().getDisplayMetrics()));
    }

    static void applyInsets(View root) {
        root.setBackgroundColor(PAPER);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
                view.setPadding(safe.left, safe.top, safe.right, Math.max(safe.bottom, keyboard));
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        root.requestApplyInsets();
    }

    static TextView text(Context context, CharSequence value, float size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(dp(context, 2), 1f);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    static void heading(LinearLayout parent, String value) {
        TextView title = text(parent.getContext(), value, 19, INK, true);
        title.setAccessibilityHeading(true);
        add(parent, title, 0);
    }

    static TextView caption(LinearLayout parent, String value) {
        TextView label = text(parent.getContext(), value, 14, MUTED, false);
        add(parent, label, 5);
        return label;
    }

    static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    static LinearLayout card(Context context, int fill) {
        LinearLayout view = column(context);
        view.setBackground(shape(context, fill, 20, fill == SURFACE ? OUTLINE : 0));
        pad(view, 16, 15);
        return view;
    }

    static void block(LinearLayout parent, View child) {
        add(parent, child, 12);
    }

    static void add(LinearLayout parent, View child, int marginTop) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(parent.getContext(), marginTop);
        parent.addView(child, layout);
    }

    static void fit(LinearLayout parent, View child) {
        parent.addView(child, new LinearLayout.LayoutParams(-2, -2));
    }

    static void weight(LinearLayout row, View child) {
        row.addView(child, new LinearLayout.LayoutParams(0, -2, 1));
    }

    static void space(LinearLayout column, int height) {
        View blank = new View(column.getContext());
        column.addView(blank, new LinearLayout.LayoutParams(1, dp(column.getContext(), height)));
    }

    static void pad(View view, int horizontal, int vertical) {
        int x = dp(view.getContext(), horizontal);
        int y = dp(view.getContext(), vertical);
        view.setPadding(x, y, x, y);
    }

    static GradientDrawable shape(Context context, int color, int radius, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radius));
        if (stroke != 0) background.setStroke(dp(context, 1), stroke);
        return background;
    }

    private static RippleDrawable surface(Context context, int color, int radius, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x1a14634e),
                shape(context, color, radius, stroke), null);
    }

    static Button button(Context context, String label, boolean primary, View.OnClickListener click) {
        Button button = new Button(context);
        styleButton(button, primary);
        button.setText(label);
        button.setOnClickListener(click);
        return button;
    }

    static void choose(Activity activity, String title, String[] options, int selected,
                       java.util.function.IntConsumer picked) {
        android.app.Dialog dialog = new android.app.Dialog(activity);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel = card(activity, SURFACE);
        heading(panel, title);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        LinearLayout choices = column(activity);
        for (int i = 0; i < options.length; i++) {
            int index = i;
            Button choice = button(activity, options[i], i == selected, view -> {
                dialog.dismiss();
                picked.accept(index);
            });
            choice.setSelected(i == selected);
            choice.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            add(choices, choice, 6);
        }
        scroll.addView(choices);
        int limit = activity.getResources().getDisplayMetrics().heightPixels / 2;
        int estimatedHeight = dp(activity, 54 * options.length);
        add(panel, scroll, 8);
        if (estimatedHeight > limit) {
            scroll.getLayoutParams().height = limit;
        }
        add(panel, button(activity, "取消", false, view -> dialog.dismiss()), 10);
        dialog.setContentView(panel);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.show();
        int width = Math.min(activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 40),
                dp(activity, 460));
        dialog.getWindow().setLayout(width, android.view.WindowManager.LayoutParams.WRAP_CONTENT);
    }

    static void styleButton(Button button, boolean primary) {
        Context context = button.getContext();
        button.setBackground(surface(context, primary ? GREEN : SURFACE, 14, primary ? 0 : OUTLINE));
        button.setTextColor(primary ? WHITE : GREEN);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(context, 48));
        button.setMinimumHeight(dp(context, 48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setGravity(Gravity.CENTER);
        pad(button, 12, 8);
    }

    static void clickable(View card, View.OnClickListener listener) {
        card.setForeground(new RippleDrawable(ColorStateList.valueOf(0x1614634e), null,
                shape(card.getContext(), WHITE, 20, 0)));
        card.setFocusable(true);
        card.setOnClickListener(listener);
    }

    static TextView badge(Context context, String label, int background, int color) {
        TextView badge = text(context, label, 12, color, true);
        pad(badge, 10, 4);
        badge.setBackground(shape(context, background, 20, 0));
        return badge;
    }

    static EditText field(LinearLayout parent, int id, String label, String hint, int inputType, int limit) {
        Context context = parent.getContext();
        TextView fieldLabel = text(context, label, 14, INK, true);
        fieldLabel.setLabelFor(id);
        add(parent, fieldLabel, 12);
        EditText field = new EditText(context);
        field.setId(id);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setTextSize(16);
        field.setSingleLine(true);
        field.setInputType(inputType);
        field.setHint(hint);
        field.setMinHeight(dp(context, 50));
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setBackground(shape(context, WHITE, 12, OUTLINE));
        pad(field, 12, 8);
        add(parent, field, 4);
        return field;
    }

    static void empty(LinearLayout parent, String title, String message) {
        LinearLayout panel = card(parent.getContext(), SURFACE);
        heading(panel, title);
        caption(panel, message);
        block(parent, panel);
    }

    static String dateLabel(LocalDate date) {
        return date.getMonthValue() + "月" + date.getDayOfMonth() + "日";
    }

    static void pickDate(Activity activity, LocalDate initial, Consumer<LocalDate> chosen) {
        DatePickerDialog dialog = new DatePickerDialog(activity, (view, year, month, day) ->
                chosen.accept(LocalDate.of(year, month + 1, day)),
                initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        dialog.show();
    }

    static void pickDateTime(Activity activity, long initial, Consumer<Long> chosen) {
        LocalDateTime startingTime = TripTime.local(initial);
        pickDate(activity, startingTime.toLocalDate(), date -> {
            TimePickerDialog dialog = new TimePickerDialog(activity, (view, hour, minute) ->
                    chosen.accept(TripTime.instant(date.atTime(hour, minute))),
                    startingTime.getHour(), startingTime.getMinute(), true);
            dialog.show();
        });
    }

    static void pickTime(Activity activity, String title, LocalTime initial, Consumer<LocalTime> chosen) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        TimePicker picker = new TimePicker(builder.getContext());
        picker.setIs24HourView(true);
        picker.setHour(initial.getHour());
        picker.setMinute(initial.getMinute());
        AlertDialog dialog = builder.setTitle(title).setView(picker)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            if (!picker.validateInput()) return;
            picker.clearFocus();
            LocalTime selected = LocalTime.of(picker.getHour(), picker.getMinute());
            dialog.dismiss();
            chosen.accept(selected);
        });
    }

    static long defaultTime() {
        return TripTime.instant(LocalDate.now(TripTime.ZONE).plusDays(1).atTime(14, 0));
    }

    static void hideKeyboard(Activity owner) {
        View current = owner.getCurrentFocus();
        if (current != null) {
            owner.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(current.getWindowToken(), 0);
            current.clearFocus();
        }
    }
}
