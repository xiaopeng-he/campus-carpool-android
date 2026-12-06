package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.Fare;
import com.hexp.campuscarpool.domain.TripRecords.AppliedRide;
import com.hexp.campuscarpool.domain.TripRecords.Plan;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;
import com.hexp.campuscarpool.domain.TripTime;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class MainActivity extends BaseActivity {
    private static final int RIDES = 0;
    private static final int PLACES = 1;
    private static final int MINE = 2;
    private final Button[] navigation = new Button[3];
    private LinearLayout content;
    private ScrollView scroll;
    private int tab = RIDES;
    private int revision;
    private int history = 0;
    private String destination;
    private LocalDate date;
    private String keyword = "";
    private String category;
    private boolean managementBusy;
    private String managementNotice;
    private boolean managementNoticeError;
    private final List<Button> managementButtons = new ArrayList<>();

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        if (previous != null) {
            tab = previous.getInt("tab");
            history = previous.getInt("history");
            destination = previous.getString("destination");
            String savedDate = previous.getString("date");
            date = savedDate == null ? null : LocalDate.parse(savedDate);
            keyword = previous.getString("keyword", "");
            category = previous.getString("category");
        }
        setContentView(R.layout.activity_main);
        Ui.applyInsets(findViewById(R.id.main_root));
        content = findViewById(R.id.main_content);
        scroll = findViewById(R.id.main_scroll);
        setupHeader();
        setupNav();
    }

    @Override protected void onResume() {
        super.onResume();
        if (content != null && requireSession()) render(false);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
        state.putInt("history", history);
        state.putString("destination", destination);
        state.putString("date", date == null ? null : date.toString());
        state.putString("keyword", keyword);
        state.putString("category", category);
    }

    private void setupHeader() {
        LinearLayout header = findViewById(R.id.main_header);
        TextView brand = Ui.text(this, "校园拼车", 23, Ui.INK, true);
        brand.setAccessibilityHeading(true);
        Ui.weight(header, brand);
        String label = Session.displayName(session.active());
        Button account = Ui.button(this, label, false, view -> showAccountSwitch());
        account.setId(R.id.account_action);
        account.setContentDescription(getString(R.string.switch_account_description, label));
        Ui.fit(header, account);
    }

    private void showAccountSwitch() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.switch_account)
                .setMessage(R.string.switch_account_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.switch_account, (dialog, which) -> signOut())
                .show();
    }

    private void signOut() {
        session.signOut();
        replaceTask(LoginActivity.class);
    }

    private void setupNav() {
        LinearLayout bar = findViewById(R.id.main_navigation);
        bar.setBackgroundColor(Ui.SURFACE);
        String[] names = {"找拼车", "发现地点", "我的"};
        int[] ids = {R.id.nav_rides, R.id.nav_places, R.id.nav_account};
        int[] icons = {R.drawable.ic_rides, R.drawable.ic_places, R.drawable.ic_account};
        for (int index = 0; index < names.length; index++) {
            int target = index;
            Button button = Ui.button(this, names[index], false, view -> select(target));
            button.setId(ids[index]);
            button.setTextSize(13);
            button.setMinHeight(Ui.dp(this, 55));
            Drawable icon = getDrawable(icons[index]);
            if (icon != null) {
                button.setCompoundDrawablesWithIntrinsicBounds(null, icon.mutate(), null, null);
                button.setCompoundDrawablePadding(Ui.dp(this, 3));
            }
            Ui.weight(bar, button);
            navigation[index] = button;
        }
    }

    private void select(int target) {
        Ui.hideKeyboard(this);
        if (target != MINE) managementNotice = null;
        tab = target;
        render(true);
    }

    private void render(boolean resetScroll) {
        int ticket = ++revision;
        for (int i = 0; i < navigation.length; i++) {
            Button button = navigation[i];
            boolean active = i == tab;
            button.setSelected(active);
            button.setBackgroundTintList(ColorStateList.valueOf(active ? Ui.SAGE : Ui.SURFACE));
            button.setTextColor(active ? Ui.GREEN : Ui.MUTED);
            button.setCompoundDrawableTintList(ColorStateList.valueOf(active ? Ui.GREEN : Ui.MUTED));
        }
        content.removeAllViews();
        managementButtons.clear();
        switch (tab) {
            case RIDES -> rides(ticket);
            case PLACES -> places();
            case MINE -> mine(ticket);
            default -> throw new IllegalStateException("Unknown tab " + tab);
        }
        if (resetScroll) scroll.scrollTo(0, 0);
    }

    private void rides(int ticket) {
        Ui.add(content, Cards.titleCard(this, "拼车大厅", "从丰台校区出发", "按目的地和日期查找同行。"), 0);
        LinearLayout filters = Ui.card(this, Ui.SURFACE);
        Ui.heading(filters, "筛选拼车");
        LinearLayout row = Ui.row(this);
        Button placeButton = Ui.button(this, destination == null ? "全部目的地" : Catalog.place(destination).name(),
                false, view -> chooseDestination());
        placeButton.setId(R.id.place_filter);
        Ui.weight(row, placeButton);
        View separation = new View(this);
        row.addView(separation, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        Button dateButton = Ui.button(this, date == null ? "任意日期" : Ui.dateLabel(date), false, view ->
                Ui.pickDate(this, date == null ? LocalDate.now(TripTime.ZONE).plusDays(1) : date, selected -> {
                    date = selected;
                    render(false);
                }));
        dateButton.setId(R.id.date_filter);
        Ui.weight(row, dateButton);
        Ui.add(filters, row, 8);
        if (destination != null || date != null) {
            Ui.add(filters, Ui.button(this, "清除筛选", false, view -> {
                destination = null;
                date = null;
                render(false);
            }), 6);
        }
        Ui.block(content, filters);
        LinearLayout result = Ui.column(this);
        result.setId(R.id.ride_list);
        Ui.block(content, result);
        Ui.caption(result, "正在读取拼车…");
        String selectedPlace = destination;
        LocalDate selectedDate = date;
        query(service -> service.searchRides(selectedPlace, selectedDate), list -> {
            if (ticket != revision) return;
            result.removeAllViews();
            Ui.heading(result, "即将出发");
            if (list.isEmpty()) {
                boolean filtered = selectedPlace != null || selectedDate != null;
                Ui.empty(result, filtered ? "没有符合条件的拼车" : "还没有拼车",
                        filtered ? "试试其他目的地或出发日期。" : "选一个地点、保存路线计划，就能发布拼车。");
                if (!filtered) {
                    Ui.block(result, Ui.button(this, "从地点开始", true, view -> select(PLACES)));
                }
            } else {
                for (Ride ride : list) addRide(result, ride, ride.label(System.currentTimeMillis()));
            }
        }, error -> showError(result, ticket, error));
    }

    private void chooseDestination() {
        List<Catalog.Place> places = Catalog.places();
        String[] labels = new String[places.size() + 1];
        labels[0] = "全部目的地";
        for (int i = 0; i < places.size(); i++) labels[i + 1] = places.get(i).name();
        new AlertDialog.Builder(this).setTitle("选择目的地").setItems(labels, (dialog, index) -> {
            destination = index == 0 ? null : places.get(index - 1).id();
            render(false);
        }).setNegativeButton("取消", null).show();
    }

    private void places() {
        Ui.add(content, Cards.titleCard(this, "发现地点", "想去哪儿？", "从丰台校区出发，先看看有哪些路线。"), 0);
        LinearLayout filters = Ui.card(this, Ui.SURFACE);
        EditText search = Ui.field(filters, View.generateViewId(), "地点名称", "搜索地点名称",
                InputType.TYPE_CLASS_TEXT, 40);
        search.setText(keyword);
        Button categoryButton = Ui.button(this, category == null ? "全部类别" : category, false, view ->
                chooseCategory());
        Ui.add(filters, categoryButton, 9);
        Ui.block(content, filters);
        LinearLayout result = Ui.column(this);
        Ui.block(content, result);
        showPlaces(result);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                keyword = value.toString();
                showPlaces(result);
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private void chooseCategory() {
        String[] options = {"全部类别", "交通枢纽", "公园", "文化场馆", "商圈"};
        new AlertDialog.Builder(this).setTitle("地点类别").setItems(options, (dialog, index) -> {
            category = index == 0 ? null : options[index];
            Ui.hideKeyboard(this);
            render(false);
        }).setNegativeButton("取消", null).show();
    }

    private void showPlaces(LinearLayout result) {
        result.removeAllViews();
        List<Catalog.Place> matches = Catalog.findPlaces(keyword, category);
        Ui.heading(result, "地点列表");
        if (matches.isEmpty()) {
            Ui.empty(result, "没有找到地点", "换个关键词或类别试试。");
            return;
        }
        for (Catalog.Place place : matches) {
            LinearLayout card = Cards.listCard(this, place.name(), place.category(), true);
            Ui.caption(card, place.area() + " · " + place.address());
            Ui.clickable(card, view -> openPlace(DetailActivity.PLACE, place.id()));
            Ui.block(result, card);
        }
    }

    private void mine(int ticket) {
        Ui.add(content, Cards.titleCard(this, "个人记录", Session.displayName(session.active()),
                "在这里查看保存的计划、发布和报名。"), 0);
        if (managementNotice != null) {
            TextView notice = Ui.text(this, managementNotice, 14,
                    managementNoticeError ? Ui.ERROR : Ui.GREEN, false);
            notice.setId(R.id.management_notice);
            notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            Ui.block(content, notice);
        }
        LinearLayout tabs = Ui.row(this);
        String[] labels = {"我的计划", "我的发布", "我的申请"};
        for (int i = 0; i < labels.length; i++) {
            int selected = i;
            Button button = Ui.button(this, labels[i], i == history, view -> {
                history = selected;
                render(true);
            });
            button.setSelected(i == history);
            Ui.weight(tabs, button);
        }
        Ui.block(content, tabs);
        LinearLayout result = Ui.column(this);
        Ui.block(content, result);
        Ui.caption(result, "正在读取个人记录…");
        switch (history) {
            case 0 -> {
                result.setId(R.id.plan_list);
                query(service -> service.listMyPlans(), plans -> {
                    if (ticket == revision) showPlans(result, plans);
                }, error -> showError(result, ticket, error));
            }
            case 1 -> {
                result.setId(R.id.my_published_list);
                query(service -> service.listMyRides(), rides -> {
                    if (ticket != revision) return;
                    result.removeAllViews();
                    if (rides.isEmpty()) Ui.empty(result, "还没有发布", "在已保存的计划里发起拼车。");
                    for (Ride ride : rides) addOwnedRide(result, ride);
                }, error -> showError(result, ticket, error));
            }
            case 2 -> {
                result.setId(R.id.application_list);
                query(service -> service.listMyApplications(), applications -> {
                    if (ticket != revision) return;
                    result.removeAllViews();
                    if (applications.isEmpty()) Ui.empty(result, "还没有申请", "去拼车大厅找一个合适的行程。");
                    for (AppliedRide applied : applications) addAppliedRide(result, applied);
                }, error -> showError(result, ticket, error));
            }
            default -> throw new IllegalStateException("Unknown history " + history);
        }
        Button logout = Ui.button(this, "退出登录", false, view -> signOut());
        Ui.block(content, logout);
    }

    private void showPlans(LinearLayout result, List<Plan> plans) {
        result.removeAllViews();
        if (plans.isEmpty()) Ui.empty(result, "还没有计划", "在路线对比页选一条路线并保存。");
        for (Plan plan : plans) {
            LinearLayout card = Cards.listCard(this, Catalog.place(plan.placeId()).name(),
                    plan.rideId() == 0 ? "已保存" : "已发布", true);
            Ui.caption(card, plan.routeName() + " · " + plan.partySize() + " 人 · " + Fare.yuan(plan.quoteCents()) + "/人");
            Ui.caption(card, TripTime.display(plan.departureAt()));
            Ui.clickable(card, view -> openDetail(DetailActivity.PLAN, plan.id()));
            Ui.block(result, card);
        }
    }

    private void addRide(LinearLayout result, Ride ride, String tag) {
        LinearLayout card = Cards.ride(this, ride, tag);
        Ui.clickable(card, view -> openDetail(DetailActivity.RIDE, ride.id()));
        Ui.block(result, card);
    }

    private void addOwnedRide(LinearLayout result, Ride ride) {
        LinearLayout card = Cards.ride(this, ride, ride.label(System.currentTimeMillis()));
        Ui.clickable(card, view -> openDetail(DetailActivity.RIDE, ride.id()));
        if (ride.canCancel(System.currentTimeMillis())) {
            Button cancel = Ui.button(this, "取消拼车", false, null);
            cancel.setId(R.id.cancel_ride_action);
            cancel.setContentDescription("取消前往" + Catalog.place(ride.placeId()).name() + "的拼车");
            cancel.setOnClickListener(view -> {
                if (managementBusy) return;
                new AlertDialog.Builder(this).setTitle("取消这条拼车？")
                        .setMessage("取消后其他同学将无法搜索、申请或确认这条拼车，原报名记录仍会保留。")
                        .setNegativeButton("暂不取消", null)
                        .setPositiveButton("确认取消", (dialog, which) -> manage(cancel, service -> {
                            service.cancelRide(ride.id());
                            return true;
                        }, "拼车已取消，历史记录已保留。"))
                        .show();
            });
            trackManagementButton(cancel);
            Ui.block(card, cancel);
        }
        Ui.block(result, card);
    }

    private void addAppliedRide(LinearLayout result, AppliedRide applied) {
        Ride ride = applied.ride();
        LinearLayout card = Cards.ride(this, ride, ride.applicationLabel(applied.application()));
        Ui.clickable(card, view -> openDetail(DetailActivity.RIDE, ride.id()));
        if (!ride.cancelled() && applied.application().status() == Status.PENDING) {
            Button withdraw = Ui.button(this, "撤回申请", false, null);
            withdraw.setId(R.id.withdraw_application_action);
            withdraw.setContentDescription("撤回前往" + Catalog.place(ride.placeId()).name() + "的待确认申请");
            withdraw.setOnClickListener(view -> {
                if (managementBusy) return;
                new AlertDialog.Builder(this).setTitle("撤回这条申请？")
                        .setMessage("撤回后发布者无法再确认这条申请，剩余座位不变。")
                        .setNegativeButton("暂不撤回", null)
                        .setPositiveButton("确认撤回", (dialog, which) -> manage(withdraw, service -> {
                            service.withdrawApplication(applied.application().id());
                            return true;
                        }, "申请已撤回，剩余座位不变。"))
                        .show();
            });
            trackManagementButton(withdraw);
            Ui.block(card, withdraw);
        }
        Ui.block(result, card);
    }

    private void trackManagementButton(Button button) {
        button.setEnabled(!managementBusy);
        managementButtons.add(button);
    }

    private void manage(Button button, Function<CarpoolService, Boolean> action, String success) {
        if (managementBusy) return;
        managementBusy = true;
        for (Button other : managementButtons) other.setEnabled(false);
        button.setText("处理中…");
        query(action, ignored -> finishManagement(success, false), error -> finishManagement(error, true));
    }

    private void finishManagement(String notice, boolean error) {
        managementBusy = false;
        managementNotice = notice;
        managementNoticeError = error;
        // Always reread authoritative state, including after a stale-state rejection.
        render(false);
    }

    private void showError(LinearLayout result, int ticket, String error) {
        if (ticket != revision) return;
        result.removeAllViews();
        Ui.empty(result, "加载失败", error);
        Ui.block(result, Ui.button(this, "重试", false, view -> render(false)));
    }
}
