package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.Catalog;

import java.util.List;

public final class PublishRideActivity extends BaseActivity {
    private final List<Catalog.Place> places = Catalog.ridePlaces();
    private String originId;
    private String placeId;
    private Button origin;
    private Button destination;
    private EditText date;
    private EditText earliest;
    private EditText latest;
    private EditText meeting;
    private EditText seats;
    private boolean saving;

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        if (previous != null) {
            originId = previous.getString("origin");
            placeId = previous.getString("destination");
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
        origin = placeField(form, "出发地", originId, true);
        destination = placeField(form, "目的地", placeId, false);

        date = Ui.field(form, R.id.publish_date, "出发日期", "yyyy-MM-dd",
                InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE, 20);
        int timeInput = InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME;
        earliest = Ui.field(form, R.id.publish_earliest, "最早出发时间", "HH:mm", timeInput, 12);
        latest = Ui.field(form, R.id.publish_latest, "最晚出发时间", "HH:mm", timeInput, 12);
        Ui.caption(form, "北京时间，24 小时制。两个时间可相同。");
        meeting = Ui.field(form, R.id.meeting_point, "集合点", "填写 1 至 60 字",
                InputType.TYPE_CLASS_TEXT, 256);
        seats = Ui.field(form, R.id.publish_seats, "空位数", "1 至 3 人", InputType.TYPE_CLASS_NUMBER, 10);

        LinearLayout actions = findViewById(R.id.detail_actions);
        actions.setVisibility(View.VISIBLE);
        Ui.add(actions, Ui.button(this, "确认发布", true, view -> submit((Button) view)), 0);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("origin", originId);
        state.putString("destination", placeId);
    }

    private Button placeField(LinearLayout form, String label, String id, boolean isOrigin) {
        Button button = Ui.button(this, placeLabel(label, id), false,
                view -> choosePlace((Button) view, label, isOrigin));
        Ui.add(form, button, isOrigin ? 0 : 8);
        return button;
    }

    private void choosePlace(Button button, String label, boolean isOrigin) {
        Ui.hideKeyboard(this);
        String[] names = new String[places.size()];
        for (int i = 0; i < places.size(); i++) names[i] = places.get(i).name();
        new AlertDialog.Builder(this).setTitle("选择" + label)
                .setItems(names, (dialog, index) -> {
                    String id = places.get(index).id();
                    if (isOrigin) originId = id;
                    else placeId = id;
                    button.setText(placeLabel(label, id));
                    button.setError(null);
                })
                .setNegativeButton("取消", null).show();
    }

    private static String placeLabel(String label, String id) {
        return id == null ? "选择" + label : label + " · " + Catalog.ridePlace(id).name();
    }

    private void submit(Button button) {
        if (saving || !requireSession()) return;
        PublishForm.Values values;
        try {
            values = PublishForm.read(originId, placeId, text(date), text(earliest), text(latest),
                    text(meeting), text(seats), System.currentTimeMillis());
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
            field.requestFocus();
            field.setError(invalid.getMessage());
            if (field instanceof Button) message(invalid.getMessage());
            return;
        }

        Ui.hideKeyboard(this);
        saving = true;
        button.setEnabled(false);
        button.setText("正在发布…");
        query(service -> service.publishRide(values.originId(), values.placeId(), values.departureAt(),
                values.latestDepartureAt(), values.meetingPoint(), values.capacity()), rideId -> {
            setResult(RESULT_OK);
            finish();
        }, error -> {
            saving = false;
            button.setEnabled(true);
            button.setText("确认发布");
            message(error);
        });
    }

    private static String text(EditText input) {
        return input.getText().toString();
    }
}
