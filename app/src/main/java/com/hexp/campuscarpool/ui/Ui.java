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
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.TimePicker;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.TripTime;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.function.Consumer;

final class Ui {
    static final int PAPER = 0xffeff3f9;
    static final int SURFACE = 0xffffffff;
    static final int WHITE = 0xffffffff;
    static final int INK = 0xff1f1f1f;
    static final int MUTED = 0xff444746;
    static final int OUTLINE = 0xffdce3ee;
    static final int ON_CONTAINER = 0xff0842a0;
    static final int PRIMARY = 0xff0b57d0;
    static final int SECONDARY_CONTAINER = 0xffd3e3fd;
    static final int ACCENT_PALE = 0xffc2e7ff;
    static final int WARM = 0xfffff2c6;
    static final int ERROR = 0xffb3261e;

    static final int BAR = 0xffe5ebf5;
    static final int TINT = 0xffedf3fe;
    static final int HERO = 26;
    static final int SECTION = 19;
    static final int CAPTION = 14;
    private static final int PILL = 100;
    static final int CONTROL_RADIUS = 8;
    private static final int BORDER = 0xff9aa0aa;
    private static final int[] SELECTED = {android.R.attr.state_selected};
    private static final int[] DISABLED = {-android.R.attr.state_enabled};

    private Ui() {}

    static int dp(Context context, float points) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, points,
                context.getResources().getDisplayMetrics()));
    }

    static void applyInsets(View root) {
        root.setBackgroundColor(PAPER);
        View nav = root.findViewById(R.id.main_navigation);
        View header = root.findViewById(nav == null ? R.id.detail_header : R.id.main_header);
        android.view.ViewGroup floating = root.findViewById(R.id.inbox_actions);
        View actions = root.findViewById(R.id.detail_actions);
        if (actions != null) actions.setBackgroundColor(PAPER);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            // Keep form actions above the keyboard. Drop only chrome on short viewports.
            boolean typing = insets.isVisible(WindowInsetsCompat.Type.ime());
            int available = view.getRootView().getHeight() - safe.top - safe.bottom;
            boolean compact = typing && available < dp(view.getContext(), 340);
            if (floating != null) floating.setVisibility(typing || floating.getChildCount() == 0 ? View.GONE : View.VISIBLE);
            if (header != null) header.setVisibility(compact && !header.hasFocus() ? View.GONE : View.VISIBLE);
            if (nav != null) nav.setVisibility(compact ? View.GONE : View.VISIBLE);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    static void detailHeader(Activity activity, String title) {
        LinearLayout header = activity.findViewById(R.id.detail_header);
        android.widget.ImageButton back = new android.widget.ImageButton(activity);
        back.setImageResource(R.drawable.ic_form_back);
        back.setBackground(surface(activity, 0, 24, 0));
        back.setContentDescription("返回");
        back.setOnClickListener(v -> {
            if (activity instanceof DraftEditorActivity editor) editor.requestExit();
            else activity.finish();
        });
        int size = dp(activity, 48);
        header.addView(back, new LinearLayout.LayoutParams(size, size));
        TextView text = text(activity, title, 22, INK, false);
        text.setAccessibilityHeading(true);
        pad(text, 10, 0);
        weight(header, text);
    }

    static Button navItem(Context context, String label, int iconId, View.OnClickListener click) {
        Button item = new Button(context);
        item.setText(label);
        item.setAllCaps(false);
        item.setGravity(Gravity.CENTER);
        item.setStateListAnimator(null);
        item.setMinWidth(0);
        item.setMinimumWidth(0);
        item.setMinHeight(dp(context, 64));
        item.setMinimumHeight(dp(context, 64));
        item.setMaxLines(1);
        pad(item, 1, 2);
        // Size the four labels within equal slots, not with ordinary button padding.
        int target = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13,
                context.getResources().getDisplayMetrics()));
        item.setAutoSizeTextTypeUniformWithConfiguration(dp(context, 10),
                Math.max(dp(context, 12), target), 1, TypedValue.COMPLEX_UNIT_PX);
        item.setBackground(surface(context, android.graphics.Color.TRANSPARENT, 16, 0));
        item.setTextColor(new ColorStateList(new int[][]{SELECTED, {}}, new int[]{PRIMARY, MUTED}));
        StateListDrawable indicator = new StateListDrawable();
        indicator.addState(SELECTED, shape(context, ACCENT_PALE, 16, 0));
        indicator.addState(new int[0], shape(context, 0, 16, 0));
        Drawable icon = context.getDrawable(iconId).mutate();
        icon.setTintList(new ColorStateList(new int[][]{SELECTED, {}}, new int[]{ON_CONTAINER, MUTED}));
        LayerDrawable glyph = new LayerDrawable(new Drawable[]{indicator, icon});
        glyph.setLayerSize(1, dp(context, 24), dp(context, 24));
        glyph.setLayerGravity(1, Gravity.CENTER);
        glyph.setBounds(0, 0, dp(context, 62), dp(context, 32));
        item.setCompoundDrawables(null, glyph, null, null);
        item.setCompoundDrawablePadding(dp(context, 4));
        item.setOnClickListener(click);
        return item;
    }

    static TextView text(Context context, CharSequence value, float size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setLetterSpacing(0);
        view.setTextColor(color);
        view.setLineSpacing(dp(context, size >= SECTION ? 2 : 4), 1f);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            view.setLineBreakStyle(android.graphics.text.LineBreakConfig.LINE_BREAK_STYLE_STRICT);
        }
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    static void heading(LinearLayout parent, String value) {
        TextView title = text(parent.getContext(), value, SECTION, INK, true);
        title.setAccessibilityHeading(true);
        add(parent, title, 0);
    }

    static TextView caption(LinearLayout parent, String value) {
        TextView label = text(parent.getContext(), value, CAPTION, MUTED, false);
        // Keep wrapped addresses aligned with the value rather than the field name.
        int separator = value.indexOf("  ");
        if (separator > 0 && separator <= 5 && separator + 2 < value.length()) {
            int indent = Math.round(label.getPaint().measureText(value, 0, separator + 2));
            android.text.SpannableString aligned = new android.text.SpannableString(value);
            aligned.setSpan(new android.text.style.LeadingMarginSpan.Standard(0, indent),
                    0, value.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label.setText(aligned);
        }
        add(parent, label, 4);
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
        row.setBaselineAligned(false);
        return row;
    }

    private static int cardRadius(Context context) {
        // Concentric corners: outer radius = inset + inner control radius.
        float padding = context.getResources().getDimension(R.dimen.card_padding);
        return CONTROL_RADIUS + Math.round(padding / context.getResources().getDisplayMetrics().density);
    }

    static void lift(View view, int height) {
        view.setElevation(dp(view.getContext(), height));
        view.setOutlineAmbientShadowColor(0xff627086);
        view.setOutlineSpotShadowColor(0xff52657d);
    }

    static LinearLayout card(Context context, int fill) {
        LinearLayout view = column(context);
        view.setBackground(shape(context, fill, cardRadius(context), fill == SURFACE ? OUTLINE : 0));
        if (fill == SURFACE) lift(view, 1);
        int inset = context.getResources().getDimensionPixelSize(R.dimen.card_padding);
        view.setPadding(inset, inset, inset, inset);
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

    static RippleDrawable surface(Context context, int color, int radius, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x1a0b57d0),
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
            Button choice = button(activity, options[i], false, view -> {
                dialog.dismiss();
                picked.accept(index);
            });
            boolean active = i == selected;
            choice.setSelected(active);
            choice.setBackground(surface(activity, active ? SECONDARY_CONTAINER : 0, 14, 0));
            choice.setTextColor(active ? ON_CONTAINER : INK);
            choice.setTextSize(16);
            if (active) choice.setCompoundDrawablesRelative(null, null,
                    Inbox.glyph(activity, R.drawable.ic_form_tick, PRIMARY, 20), null);
            choice.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            add(choices, choice, 2);
        }
        scroll.addView(choices);
        int limit = activity.getResources().getDisplayMetrics().heightPixels / 2;
        int estimatedHeight = dp(activity, 54 * options.length);
        add(panel, scroll, 8);
        if (estimatedHeight > limit) {
            scroll.getLayoutParams().height = limit;
        }
        LinearLayout bottom = row(activity);
        bottom.setGravity(Gravity.END);
        fit(bottom, Inbox.action(activity, "取消", 0, view -> dialog.dismiss()));
        add(panel, bottom, 6);
        dialog.setContentView(panel);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.show();
        int width = Math.min(activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 40),
                dp(activity, 460));
        dialog.getWindow().setLayout(width, android.view.WindowManager.LayoutParams.WRAP_CONTENT);
    }

    static void styleButton(Button button, boolean primary) {
        Context context = button.getContext();
        StateListDrawable fills = new StateListDrawable();
        fills.addState(DISABLED, shape(context, OUTLINE, PILL, 0));
        fills.addState(SELECTED, shape(context, primary ? PRIMARY : SECONDARY_CONTAINER, PILL, 0));
        fills.addState(new int[0], shape(context, primary ? PRIMARY : SURFACE,
                PILL, primary ? 0 : BORDER));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(primary ? 0x33ffffff : 0x200b57d0),
                fills, shape(context, WHITE, PILL, 0)));
        button.setTextColor(new ColorStateList(new int[][]{DISABLED, {}},
                new int[]{MUTED, primary ? WHITE : PRIMARY}));
        button.setLetterSpacing(0);
        button.setTypeface(primary ? Typeface.DEFAULT_BOLD : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(context, 48));
        button.setMinimumHeight(dp(context, 48));
        button.setMinWidth(dp(context, 48));
        button.setMinimumWidth(dp(context, 48));
        lift(button, 0);
        button.setGravity(Gravity.CENTER);
        pad(button, 14, 8);
    }

    static Button tonal(Button button) {
        button.setBackground(surface(button.getContext(), SECONDARY_CONTAINER, PILL, 0));
        button.setTextColor(ON_CONTAINER);
        return button;
    }

    static void leading(TextView label, int resource, int size) {
        Context context = label.getContext();
        Drawable icon = context.getDrawable(resource).mutate();
        icon.setBounds(0, 0, dp(context, size), dp(context, size));
        label.setCompoundDrawablesRelative(icon, null, null, null);
        label.setCompoundDrawablePadding(dp(context, 8));
    }

    static void pageTitle(LinearLayout parent, String title) {
        TextView heading = text(parent.getContext(), title, 22, INK, false);
        heading.setAccessibilityHeading(true);
        add(parent, heading, 8);
    }

    static void destructive(Button button) {
        button.setTextColor(new ColorStateList(new int[][]{DISABLED, {}}, new int[]{MUTED, ERROR}));
    }

    static void clickable(View card, View.OnClickListener listener) {
        card.setForeground(new RippleDrawable(ColorStateList.valueOf(0x160b57d0), null,
                shape(card.getContext(), WHITE, cardRadius(card.getContext()), 0)));
        card.setFocusable(true);
        card.setOnClickListener(listener);
    }

    static TextView badge(Context context, String label, int background, int color) {
        TextView badge = text(context, label, 12, color, true);
        pad(badge, 10, 4);
        badge.setBackground(shape(context, background, 20, 0));
        return badge;
    }

    static EditText searchField(Context context, int id, String hint, int limit) {
        EditText field = input(context, id, hint, android.text.InputType.TYPE_CLASS_TEXT, limit);
        field.setBackground(shape(context, WHITE, PILL, 0));
        field.setMinHeight(dp(context, 56));
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        pad(field, 18, 8);
        field.setTextSize(15);
        field.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return field;
    }

    static EditText field(LinearLayout parent, int id, String label, String hint, int inputType, int limit) {
        Context context = parent.getContext();
        TextView fieldLabel = text(context, label, 14, INK, true);
        fieldLabel.setLabelFor(id);
        add(parent, fieldLabel, 12);
        EditText field = input(context, id, hint, inputType, limit);
        Forms.entry(field);
        add(parent, field, 6);
        return field;
    }

    static EditText input(Context context, int id, String hint, int inputType, int limit) {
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
        pad(field, 12, 8);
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
