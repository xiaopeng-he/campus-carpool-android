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

public final class PublishRideActivity extends BaseActivity {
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

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        if (previous != null) {
            preferencesOpen = previous.getBoolean("preferencesOpen");
            publishRequestId = previous.getString("publishRequestId", publishRequestId);
            originId = previous.getString("origin");
            placeId = previous.getString("destination");
            window = Window.valueOf(previous.getString("window", Window.DISCUSS.name()));
            air = Air.valueOf(previous.getString("air", Air.DISCUSS.name()));
            luggage = Luggage.valueOf(previous.getString("luggage", Luggage.DISCUSS.name()));
        } else {
            RideRouteLink link = RideRouteLink.fromSelection(
                    getIntent().getStringExtra(PhaseTwoNavigation.ORIGIN_ID),
                    getIntent().getStringExtra(PhaseTwoNavigation.PLACE_ID));
            if (link != null) {
                originId = link.originId();
                placeId = link.placeId();
            }
        }
        setContentView(R.layout.activity_detail);
        Ui.applyInsets(findViewById(R.id.detail_root));

        LinearLayout header = findViewById(R.id.detail_header);
        Ui.fit(header, Ui.button(this, "返回", false, view -> finish()));
        TextView title = Ui.text(this, "发布拼车", 23, Ui.INK, true);
        Ui.pad(title, 12, 0);
        title.setAccessibilityHeading(true);
        Ui.weight(header, title);

        LinearLayout content = findViewById(R.id.detail_content);
        LinearLayout form = Ui.card(this, Ui.SURFACE);
        Ui.add(content, form, 0);
        Ui.heading(form, "行程信息");
        origin = placeField(form, "出发地", originId, true);
        destination = placeField(form, "目的地", placeId, false);

        date = pickerField(form, R.id.publish_date, "出发日期", "选择日期", this::chooseDate);
        earliest = pickerField(form, R.id.publish_earliest, "最早出发时间", "选择时间",
                field -> chooseTime(field, LocalTime.of(14, 0)));
        latest = pickerField(form, R.id.publish_latest, "最晚出发时间", "选择时间",
                field -> chooseTime(field, text(earliest).isEmpty() ? LocalTime.of(15, 0)
                        : LocalTime.parse(text(earliest))));
        Ui.caption(form, "北京时间，24 小时制。两个时间可相同。");
        meeting = Ui.field(form, R.id.meeting_point, "集合点", "填写 1 至 60 字",
                InputType.TYPE_CLASS_TEXT, 256);
        people = pickerField(form, R.id.publish_people, "同行人数（含自己）", "选择人数",
                field -> chooseCount(field, "同行人数", SEAT_OPTIONS));
        seats = pickerField(form, R.id.publish_seats, "需要占座", "选择座位数",
                field -> chooseCount(field, "需要占座", new String[]{"1 座", "2 座", "3 座"}));
        Ui.caption(form, "按 4 个乘客座位计算。若行李需要额外占座，请一并计入。");

        LinearLayout preferences = Ui.card(this, Ui.SURFACE);
        LinearLayout preferenceFields = Ui.column(this);
        boolean hasChoice = window != Window.DISCUSS || air != Air.DISCUSS || luggage != Luggage.DISCUSS;
        preferencesOpen |= hasChoice;
        preferenceFields.setVisibility(preferencesOpen ? View.VISIBLE : View.GONE);
        Ui.add(preferences, Ui.button(this, preferencesOpen ? "收起同行偏好" : "添加同行偏好（选填）",
                false, view -> {
                    preferencesOpen = !preferencesOpen;
                    preferenceFields.setVisibility(preferencesOpen ? View.VISIBLE : View.GONE);
                    ((Button) view).setText(preferencesOpen ? "收起同行偏好" : "添加同行偏好（选填）");
                }), 0);
        preferenceField(preferenceFields, "车窗", Window.values(), window, value -> window = value);
        preferenceField(preferenceFields, "空调", Air.values(), air, value -> air = value);
        preferenceField(preferenceFields, "我的行李", Luggage.values(), luggage, value -> luggage = value);
        note = Ui.field(preferenceFields, R.id.publish_ride_note, "同行备注", "例如：赶火车，希望准时出发",
                InputType.TYPE_CLASS_TEXT, 256);
        Ui.add(preferences, preferenceFields, 0);
        Ui.block(content, preferences);

        LinearLayout actions = findViewById(R.id.detail_actions);
        actions.setVisibility(View.VISIBLE);
        Ui.add(actions, Ui.button(this, "确认发布", true, view -> submit((Button) view)), 0);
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
        TextView caption = Ui.text(this, label, 14, Ui.INK, true);
        caption.setLabelFor(id);
        Ui.add(form, caption, 12);

        Button field = Ui.button(this, "", false, view -> {
            Ui.hideKeyboard(this);
            choose.accept((Button) view);
        });
        field.setId(id);
        field.setHint(hint + "  ›");
        field.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        field.setHintTextColor(Ui.MUTED);
        field.setFreezesText(true);
        Ui.add(form, field, 4);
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
        Ui.add(form, button, isOrigin ? 0 : 8);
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
        if (group == 0 || occupied == 0 || occupied < group) {
            message(group == 0 ? "请选择同行人数。" : occupied == 0 ? "请选择需要占座数。"
                    : "占座数不能少于同行人数。");
            return;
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
            if (field == meeting) {
                field.requestFocus();
                field.setError(invalid.getMessage());
            } else {
                message(invalid.getMessage());
            }
            return;
        }

        RidePreferences preferences;
        try {
            preferences = new RidePreferences(window, air, luggage, text(note));
        } catch (RuleViolation invalid) {
            message(invalid.getMessage());
            return;
        }

        Ui.hideKeyboard(this);
        saving = true;
        button.setEnabled(false);
        button.setText("正在发布…");
        query(service -> service.publishGroupRide(values.originId(), values.placeId(), values.departureAt(),
                values.latestDepartureAt(), values.meetingPoint(), group, occupied, preferences, publishRequestId), rideId -> {
            setResult(RESULT_OK);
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
