package com.hexp.campuscarpool.ui;

import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.RidePreferences;
import com.hexp.campuscarpool.domain.RideRouteLink;
import com.hexp.campuscarpool.domain.RidePreferences.Air;
import com.hexp.campuscarpool.domain.RidePreferences.Luggage;
import com.hexp.campuscarpool.domain.RidePreferences.Window;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripTime;
import com.hexp.campuscarpool.domain.TripRecords.Ride;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

public final class PublishRideActivity extends DraftEditorActivity {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final String[] SEAT_OPTIONS = {"1 人", "2 人", "3 人"};

    private final List<Catalog.Place> places = Catalog.ridePlaces();
    private String originId;
    private String placeId;
    private Button origin;
    private Button destination;
    private Button date;
    private Button earliest;
    private Button latest;
    private EditText meeting;
    private Button seats;
    private Button people;
    private boolean preferencesOpen;
    private EditText note;
    private Window window = Window.DISCUSS;
    private Air air = Air.DISCUSS;
    private Luggage luggage = Luggage.DISCUSS;
    private boolean saving;
    private String publishRequestId = UUID.randomUUID().toString();
    private RideRouteLink prefill;
    private final Forms.Feedback feedback = new Forms.Feedback();
    private TextView capacity;
    private Button toggle;

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        prefill = RideRouteLink.fromSelection(
                getIntent().getStringExtra(PhaseTwoNavigation.ORIGIN_ID),
                getIntent().getStringExtra(PhaseTwoNavigation.PLACE_ID));
        // A route shortcut must never silently replace its endpoints with an unrelated draft.
        String kind = prefill == null ? "ride" : "ride_" + prefill.originId() + "_" + prefill.placeId();
        prepareDraft(kind, R.id.meeting_point, R.id.publish_date, R.id.publish_earliest,
                R.id.publish_latest, R.id.publish_people, R.id.publish_seats, R.id.publish_ride_note);
        Bundle state = initialChoices(previous);
        if (state != null) {
            publishRequestId = state.getString("publishRequestId", publishRequestId);
            preferencesOpen = previous != null ? previous.getBoolean("preferencesOpen")
                    : !state.getString("publish_ride_note", "").isEmpty();
            originId = state.getString("origin");
            placeId = state.getString("destination");
            window = Window.valueOf(state.getString("window", Window.DISCUSS.name()));
            air = Air.valueOf(state.getString("air", Air.DISCUSS.name()));
            luggage = Luggage.valueOf(state.getString("luggage", Luggage.DISCUSS.name()));
        } else if (prefill != null) {
            originId = prefill.originId();
            placeId = prefill.placeId();
        }
        setContentView(R.layout.activity_detail);
        Ui.applyInsets(findViewById(R.id.detail_root));

        Ui.detailHeader(this, "发布拼车");
        LinearLayout content = findViewById(R.id.detail_content);
        LinearLayout route = Forms.section(content, null, 0);
        Ui.pad(route, 16, 8);
        origin = placeField(route, "出发地", originId, true);
        Forms.rule(route);
        destination = placeField(route, "目的地", placeId, false);
        Forms.rule(route);
        meeting = Ui.input(this, R.id.meeting_point, "集合点，例如校区东门",
                InputType.TYPE_CLASS_TEXT, 256);
        meeting.setContentDescription("集合点，1 至 60 字");
        meeting.setTextSize(15);
        meeting.setCompoundDrawablesRelative(Inbox.glyph(this, R.drawable.ic_form_flag, Ui.MUTED, 22), null, null, null);
        meeting.setCompoundDrawablePadding(Ui.dp(this, 10));
        meeting.setBackground(Ui.surface(this, 0, 10, 0));
        Ui.pad(meeting, 4, 8);
        Ui.add(route, meeting, 0);

        LinearLayout schedule = Forms.section(content, "出发时间", R.drawable.ic_form_calendar);
        date = pickerField(schedule, R.id.publish_date, null, "选择日期", this::chooseDate);
        date.setContentDescription("选择出发日期");
        LinearLayout[] times = Forms.pair(schedule);
        earliest = pickerField(times[0], R.id.publish_earliest, "最早出发", "选择时间",
                field -> chooseTime(field, LocalTime.of(14, 0)));
        latest = pickerField(times[1], R.id.publish_latest, "最晚出发", "选择时间",
                field -> chooseTime(field, text(earliest).isEmpty() ? LocalTime.of(15, 0)
                        : LocalTime.parse(text(earliest))));
        Ui.caption(schedule, "北京时间 · 固定出发时刻可选相同时间");

        LinearLayout party = Forms.section(content, "人数与座位", R.drawable.ic_form_people);
        LinearLayout[] counts = Forms.pair(party);
        people = pickerField(counts[0], R.id.publish_people, "同行人数", "选择人数",
                field -> chooseCount(field, "同行人数", SEAT_OPTIONS));
        seats = pickerField(counts[1], R.id.publish_seats, "需要占座", "选择座位数",
                field -> chooseCount(field, "需要占座", new String[]{"1 座", "2 座", "3 座"}));
        Ui.caption(party, "人数含自己，行李占座也要计入座位数。");
        capacity = Ui.text(this, "", 14, Ui.ON_CONTAINER, true);
        Ui.add(party, capacity, 8);
        Forms.watch(people, this::refreshSeats);
        Forms.watch(seats, this::refreshSeats);
        refreshSeats();

        LinearLayout preferences = Forms.section(content, null, 0);
        Ui.pad(preferences, 16, 6);
        LinearLayout preferenceFields = Ui.column(this);
        boolean hasChoice = window != Window.DISCUSS || air != Air.DISCUSS || luggage != Luggage.DISCUSS;
        preferencesOpen |= hasChoice;
        preferenceFields.setVisibility(preferencesOpen ? View.VISIBLE : View.GONE);
        toggle = Inbox.action(this, preferencesOpen ? "收起同行偏好" : "添加同行偏好（选填）",
                R.drawable.ic_md_tune, view -> {
                    preferencesOpen = !preferencesOpen;
                    preferenceFields.setVisibility(preferencesOpen ? View.VISIBLE : View.GONE);
                    ((Button) view).setText(preferencesOpen ? "收起同行偏好" : "添加同行偏好（选填）");
                    toggleIcon((Button) view);
                });
        toggle.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        Ui.pad(toggle, 4, 8);
        toggleIcon(toggle);
        Ui.add(preferences, toggle, 0);
        preferenceField(preferenceFields, "车窗", Window.values(), window, value -> window = value);
        preferenceField(preferenceFields, "空调", Air.values(), air, value -> air = value);
        preferenceField(preferenceFields, "我的行李", Luggage.values(), luggage, value -> luggage = value);
        note = Ui.field(preferenceFields, R.id.publish_ride_note, "同行备注", "例如：希望准时出发",
                InputType.TYPE_CLASS_TEXT, 256);
        Ui.add(preferences, preferenceFields, 0);
        Forms.counter(preferenceFields, note, 80);
        feedback.bind(origin, destination, date, earliest, latest, meeting, seats, people, note);

        LinearLayout actions = findViewById(R.id.detail_actions);
        actions.setVisibility(View.VISIBLE);
        Ui.add(actions, Ui.button(this, "确认发布", true, view -> submit((Button) view)), 0);
        restoreFields(previous);
    }

    @Override protected boolean choicesChanged() {
        return !java.util.Objects.equals(originId, prefill == null ? null : prefill.originId())
                || !java.util.Objects.equals(placeId, prefill == null ? null : prefill.placeId())
                || window != Window.DISCUSS || air != Air.DISCUSS || luggage != Luggage.DISCUSS;
    }

    @Override protected void writeChoices(android.content.SharedPreferences.Editor editor) {
        editor.putString("publishRequestId", publishRequestId)
                .putString("origin", originId).putString("destination", placeId)
                .putString("window", window.name()).putString("air", air.name())
                .putString("luggage", luggage.name());
    }

    private void toggleIcon(Button toggle) {
        toggle.setCompoundDrawablesRelative(toggle.getCompoundDrawablesRelative()[0], null,
                Inbox.glyph(this, preferencesOpen ? R.drawable.ic_form_up : R.drawable.ic_form_down,
                        Ui.PRIMARY, 20), null);
    }

    private void refreshSeats() {
        int total = Ride.PASSENGER_SEATS;
        int group = count(people);
        int occupied = count(seats);
        boolean invalid = occupied > 0 && occupied < group;
        capacity.setTextColor(invalid ? Ui.ERROR : Ui.ON_CONTAINER);
        String summary = invalid ? "占座数不能少于同行人数" : occupied == 0
                ? "全车共 " + total + " 个乘客座位"
                : "还可邀请 " + (total - occupied) + " 位同学同行";
        capacity.setText(summary);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("publishRequestId", publishRequestId);
        state.putBoolean("preferencesOpen", preferencesOpen);
        state.putString("origin", originId);
        state.putString("destination", placeId);
        state.putString("window", window.name());
        state.putString("air", air.name());
        state.putString("luggage", luggage.name());
    }

    private <T extends Enum<T> & RidePreferences.Choice> void preferenceField(
            LinearLayout form, String label, T[] options, T selected, Consumer<T> update) {
        String[] labels = new String[options.length];
        for (T choice : options) labels[choice.ordinal()] = choice.label();
        Button field = pickerField(form, View.generateViewId(), label, "选择" + label, button -> {
            int checked = java.util.Arrays.asList(labels).indexOf(text(button));
            Ui.choose(this, label, labels, checked, index -> {
                update.accept(options[index]);
                button.setText(index == 0 ? "" : labels[index]);
            });
        });
        field.setSaveEnabled(false);
        if (selected.ordinal() != 0) field.setText(selected.label());
    }

    private Button pickerField(LinearLayout form, int id, String label, String hint,
                               Consumer<Button> choose) {
        if (label != null) {
            TextView caption = Ui.text(this, label, 14, Ui.MUTED, false);
            caption.setLabelFor(id);
            Ui.add(form, caption, 10);
        }

        Button field = Ui.button(this, "", false, view -> {
            Ui.hideKeyboard(this);
            choose.accept((Button) view);
        });
        field.setId(id);
        field.setHint(hint);
        field.setFreezesText(true);
        Forms.selector(field, 0, true);
        Ui.add(form, field, label == null ? 12 : 6);
        return field;
    }

    private void chooseDate(Button field) {
        LocalDate initial = text(field).isEmpty() ? LocalDate.now(TripTime.ZONE) : LocalDate.parse(text(field));
        Ui.pickDate(this, initial, selected -> field.setText(selected.toString()));
    }

    private void chooseTime(Button field, LocalTime fallback) {
        LocalTime initial = text(field).isEmpty() ? fallback : LocalTime.parse(text(field));
        new TimePickerDialog(this, (view, hour, minute) ->
                field.setText(LocalTime.of(hour, minute).format(TIME)),
                initial.getHour(), initial.getMinute(), true).show();
    }

    private void chooseCount(Button field, String title, String[] options) {
        Ui.choose(this, title, options, count(field) - 1, index -> field.setText(Integer.toString(index + 1)));
    }

    private static int count(Button field) {
        return text(field).isEmpty() ? 0 : Integer.parseInt(text(field));
    }

    private Button placeField(LinearLayout form, String label, String id, boolean isOrigin) {
        Button button = Ui.button(this, placeLabel(label, id), false,
                view -> choosePlace((Button) view, label, isOrigin));
        button.setId(isOrigin ? R.id.publish_origin : R.id.publish_destination);
        Forms.selector(button, isOrigin ? R.drawable.ic_md_origin : R.drawable.ic_md_pin, false);
        Ui.add(form, button, 0);
        return button;
    }

    private void choosePlace(Button button, String label, boolean isOrigin) {
        Ui.hideKeyboard(this);
        String[] names = new String[places.size()];
        for (int i = 0; i < places.size(); i++) names[i] = places.get(i).name();
        int checked = -1;
        String selected = isOrigin ? originId : placeId;
        for (int i = 0; i < places.size(); i++) {
            if (places.get(i).id().equals(selected)) checked = i;
        }
        Ui.choose(this, "选择" + label, names, checked, index -> {
            String id = places.get(index).id();
            if (isOrigin) originId = id;
            else placeId = id;
            button.setText(placeLabel(label, id));
        });
    }

    private static String placeLabel(String label, String id) {
        return id == null ? "选择" + label : label + " · " + Catalog.ridePlace(id).name();
    }

    private void submit(Button button) {
        if (saving || !requireSession()) return;
        int group = count(people);
        int occupied = count(seats);
        feedback.clear();
        if (originId == null) {
            feedback.show(origin, "请选择出发地。");
            return;
        }
        if (placeId == null || originId.equals(placeId)) {
            feedback.show(destination, placeId == null ? "请选择目的地。" : "目的地不能和出发地相同。");
            return;
        }
        if (Forms.length(text(meeting)) == 0 || Forms.length(text(meeting)) > 60) {
            feedback.show(meeting, "请填写集合点，限 1 至 60 字。");
            return;
        }
        for (Button picker : new Button[]{date, earliest, latest}) {
            if (text(picker).isEmpty()) {
                feedback.show(picker, picker == date ? "请选择日期。" : picker == earliest
                        ? "请选择最早出发时间。" : "请选择最晚出发时间。");
                return;
            }
        }
        PublishForm.Values values;
        try {
            values = PublishForm.read(originId, placeId, text(date), text(earliest), text(latest),
                    text(meeting), Integer.toString(Ride.PASSENGER_SEATS - occupied), System.currentTimeMillis());
        } catch (PublishForm.Invalid invalid) {
            TextView field = switch (invalid.field) {
                case ORIGIN -> origin;
                case DESTINATION -> destination;
                case DATE -> date;
                case EARLIEST -> earliest;
                case LATEST -> latest;
                case MEETING -> meeting;
                case SEATS -> seats;
            };
            if (invalid.field == PublishForm.Field.SEATS) {
                if (group == 0) feedback.show(people, "请选择同行人数。");
                else feedback.show(seats, "请选择需要占座数。");
            } else feedback.show(field, invalid.getMessage());
            return;
        }

        if (group == 0 || occupied < group) {
            feedback.show(group == 0 ? people : seats, group == 0
                    ? "请选择同行人数。" : "请增加占座数，或调整同行人数。");
            return;
        }
        RidePreferences preferences;
        try {
            preferences = new RidePreferences(window, air, luggage, text(note));
        } catch (RuleViolation invalid) {
            if (!preferencesOpen) toggle.performClick();
            feedback.show(note, invalid.getMessage());
            return;
        }

        Ui.hideKeyboard(this);
        saving = true;
        button.setEnabled(false);
        button.setText("正在发布…");
        query(service -> service.publishGroupRide(values.originId(), values.placeId(), values.departureAt(),
                values.latestDepartureAt(), values.meetingPoint(), group, occupied, preferences, publishRequestId), rideId -> {
            clearDraft();
            setResult(RESULT_OK);
            android.widget.Toast.makeText(this, "拼车已发布", android.widget.Toast.LENGTH_SHORT).show();
            openDetail(DetailActivity.RIDE, rideId);
            finish();
        }, error -> {
            saving = false;
            button.setEnabled(true);
            button.setText("确认发布");
            message(error);
        });
    }

    private static String text(TextView input) {
        return input.getText().toString();
    }
}
