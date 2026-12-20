package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.CampusMap;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.Catalog.Place;
import com.hexp.campuscarpool.domain.Catalog.Route;
import com.hexp.campuscarpool.domain.Catalog.Segment;
import com.hexp.campuscarpool.domain.CommunityService;
import com.hexp.campuscarpool.domain.Fare;
import com.hexp.campuscarpool.domain.RideRouteLink;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.Plan;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;
import com.hexp.campuscarpool.domain.TripTime;

import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

public final class DetailActivity extends BaseActivity {
    static final String PLACE = "place";
    static final String ROUTES = "routes";
    static final String PLAN = "plan";
    static final String PUBLISH = "publish";
    static final String RIDE = "ride";

    private String kind;
    private String placeId;
    private long recordId;
    private LinearLayout content;
    private LinearLayout actions;
    private int people = 1;
    private int capacity = 1;
    private long departure;
    private String chosenRoute;
    private String meeting = "";
    private EditText meetingField;
    private LinearLayout routeCards;
    private CampusMapView routeComparisonMap;
    private LinearLayout groupChoices;
    private LinearLayout capacityChoices;

    static Intent request(Context context, String screen, long id, String placeId) {
        return new Intent(context, DetailActivity.class).putExtra("screen", screen)
                .putExtra("id", id).putExtra("placeId", placeId);
    }

    static Intent routeComparison(Context context, String originId, String placeId) {
        return request(context, ROUTES, 0, placeId).putExtra(PhaseTwoNavigation.ORIGIN_ID, originId);
    }

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        kind = getIntent().getStringExtra("screen");
        if (kind == null) {
            finish();
            return;
        }
        recordId = getIntent().getLongExtra("id", 0);
        placeId = getIntent().getStringExtra("placeId");
        if (previous != null) {
            people = previous.getInt("people", 1);
            capacity = previous.getInt("capacity", 1);
            departure = previous.getLong("departure");
            chosenRoute = previous.getString("chosenRoute");
            meeting = previous.getString("meeting", "");
        }

        setContentView(R.layout.activity_detail);
        Ui.applyInsets(findViewById(R.id.detail_root));
        content = findViewById(R.id.detail_content);
        actions = findViewById(R.id.detail_actions);
        setupHeader();
        switch (kind) {
            case PLACE -> staticPage(this::showPlace);
            case ROUTES -> staticPage(this::showRoutes);
            case PUBLISH -> loadPublish();
            case PLAN, RIDE -> { }
            default -> finish();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (content == null || !requireSession()) return;
        if (PLAN.equals(kind)) loadPlan();
        if (RIDE.equals(kind)) loadRide();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("people", people);
        state.putInt("capacity", capacity);
        state.putLong("departure", departure);
        state.putString("chosenRoute", chosenRoute);
        state.putString("meeting", meetingField == null ? meeting : meetingField.getText().toString());
    }

    private void setupHeader() {
        String title = switch (kind) {
            case PLACE -> "地点详情";
            case ROUTES -> "路线对比";
            case PLAN -> "计划详情";
            case PUBLISH -> "发布拼车";
            case RIDE -> "拼车详情";
            default -> "校园拼车";
        };
        Ui.detailHeader(this, title);
        if (sharedDemo() && RIDE.equals(kind)) {
            LinearLayout header = findViewById(R.id.detail_header);
            Ui.fit(header, Inbox.action(this, "刷新", 0, view -> loadRide()));
        }
    }

    private void staticPage(Runnable page) {
        try {
            page.run();
        } catch (RuleViolation failure) {
            pageError(failure.getMessage(), null);
        }
    }

    private void reset() {
        content.removeAllViews();
        actions.removeAllViews();
        actions.setVisibility(View.GONE);
    }

    private void loading() {
        reset();
        Ui.caption(content, "正在读取记录…");
    }

    private void pageError(String message, Runnable retry) {
        reset();
        Ui.empty(content, "无法打开页面", message);
        if (retry != null) footer("重试", view -> retry.run());
    }

    private Button footer(String label, View.OnClickListener action) {
        actions.setVisibility(View.VISIBLE);
        actions.removeAllViews();
        Button button = Ui.button(this, label, true, action);
        button.setId(R.id.detail_action);
        Ui.add(actions, button, 0);
        return button;
    }

    private void showPlace() {
        Place place = Catalog.place(placeId);
        Ui.add(content, Cards.titleCard(this, place.category(), place.name(), place.area()), 0);
        LinearLayout details = Ui.card(this, Ui.SURFACE);
        Ui.heading(details, "地址");
        Ui.caption(details, place.address());
        Ui.space(details, 13);
        Ui.heading(details, "推荐理由");
        Ui.caption(details, place.description());
        Ui.block(content, details);

        CampusMapView placeMap = new CampusMapView(this);
        List<CampusMap.MapLeg> direct = CampusMap.directRideLegs(Catalog.CAMPUS_ID, place.id());
        placeMap.showRoute(Catalog.CAMPUS_ID, place.id(), direct, true);
        Ui.block(content, MapDialogs.createRouteMapCard(
                this, "位置地图", "丰台校区 → " + place.name(), placeMap, 190,
                () -> MapDialogs.showRouteDialog(this, place.name() + " · 位置地图",
                        Catalog.CAMPUS_ID, place.id(), direct, null, null),
                CampusMap.coordinateOf(place.id()), place.name()));

        footer("比较交通方案", view -> openPlace(ROUTES, place.id()));
    }

    private void showRoutes() {
        String originId = getIntent().getStringExtra(PhaseTwoNavigation.ORIGIN_ID);
        if (originId == null) originId = Catalog.CAMPUS_ID;
        List<Route> options = Catalog.getRoutes(originId, placeId);
        if (options.isEmpty()) {
            Ui.empty(content, "暂无参考方案", "请返回路线规划重新选择起终点。");
            return;
        }
        Place place = Catalog.ridePlace(placeId);
        if (options.stream().noneMatch(route -> route.id().equals(chosenRoute))) {
            chosenRoute = options.get(0).id();
        }
        if (departure == 0) departure = Ui.defaultTime();
        Ui.add(content, Cards.titleCard(this, "演示费用", place.name(),
                Catalog.ridePlace(originId).name() + "出发 · 选一条路线保存计划"), 0);

        LinearLayout controls = Ui.card(this, Ui.SURFACE);
        Ui.heading(controls, "出行人数");
        groupChoices = Ui.row(this);
        groupChoices.setId(R.id.party_count);
        Ui.add(controls, groupChoices, 8);
        refreshGroupChoices(options);
        Ui.space(controls, 10);
        dateField(controls);
        Ui.block(content, controls);

        routeComparisonMap = new CampusMapView(this);
        String finalOriginId = originId;
        Ui.block(content, MapDialogs.createRouteMapCard(
                this, "路线地图预览", "点击下方不同方案可实时切换打车/公交高亮段", routeComparisonMap, 195,
                () -> {
                    Route selected = Catalog.route(chosenRoute);
                    MapDialogs.showRouteDialog(this, selected.name() + " · 路线地图",
                            finalOriginId, placeId, CampusMap.routeLegs(selected), null, null);
                },
                CampusMap.coordinateOf(placeId), place.name()));

        routeCards = Ui.column(this);
        Ui.add(content, routeCards, 14);
        drawRoutes(options);
        Ui.caption(content, "票价、费用与耗时为演示参考。打车段按同车人数分摊。");
        routeActions();
    }

    private void refreshGroupChoices(List<Route> routes) {
        options(groupChoices, 4, people, selected -> {
            people = selected;
            refreshGroupChoices(routes);
            drawRoutes(routes);
        });
    }

    private void options(LinearLayout row, int count, int selected, IntConsumer choose) {
        row.removeAllViews();
        for (int value = 1; value <= count; value++) {
            int chosen = value;
            Button option = Ui.button(this, value + " 人", value == selected, view -> choose.accept(chosen));
            option.setSelected(value == selected);
            option.setBackground(Ui.surface(this, value == selected ? Ui.SECONDARY_CONTAINER : Ui.PAPER, 12, 0));
            option.setTextColor(value == selected ? Ui.ON_CONTAINER : Ui.INK);
            Ui.pad(option, 1, 8);
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -2, 1);
            if (value > 1) slot.setMarginStart(Ui.dp(this, 4));
            row.addView(option, slot);
        }
    }

    private void dateField(LinearLayout parent) {
        Ui.add(parent, Ui.text(this, "出发时间 · 北京时间", 14, Ui.INK, true), 0);
        Button date = Ui.button(this, TripTime.display(departure), false, null);
        Forms.selector(date, R.drawable.ic_form_calendar, true);
        date.setId(R.id.date_field);
        date.setOnClickListener(view -> {
            Ui.hideKeyboard(this);
            Ui.pickDateTime(this, departure, selected -> {
                departure = selected;
                date.setText(TripTime.display(departure));
            });
        });
        Ui.add(parent, date, 5);
    }

    private void drawRoutes(List<Route> routes) {
        if (routeComparisonMap != null && chosenRoute != null) {
            Route selectedRoute = Catalog.route(chosenRoute);
            routeComparisonMap.showRoute(selectedRoute.originId(), selectedRoute.placeId(),
                    CampusMap.routeLegs(selectedRoute), true);
        }
        routeCards.removeAllViews();
        Ui.heading(routeCards, "路线方案");
        for (Route route : routes) {
            boolean selected = route.id().equals(chosenRoute);
            LinearLayout card = Cards.listCard(this, route.name(),
                    selected ? "已选路线" : route.minutes() + " 分钟", selected);
            Ui.add(card, Ui.text(this, Fare.yuan(route.quote(people)) + "/人", Ui.HERO, Ui.PRIMARY, true), 7);
            if (selected) {
                card.setBackground(Ui.shape(this, Ui.WHITE, 22, Ui.PRIMARY));
                Ui.caption(card, "预计 " + route.minutes() + " 分钟");
            }
            for (Segment segment : route.segments()) {
                LinearLayout line = Ui.row(this);
                LinearLayout label = Ui.column(this);
                Ui.add(label, Ui.text(this, segment.mode() + " · " + segment.minutes() + " 分钟",
                        14, Ui.INK, true), 0);
                Ui.caption(label, segment.description());
                Ui.weight(line, label);
                Ui.fit(line, Ui.text(this, Fare.yuan(segment.perPerson(people)) + "/人", 14, Ui.INK, false));
                Ui.add(card, line, 9);
            }
            if (!selected) {
                Ui.block(card, Inbox.action(this, "选此路线", R.drawable.ic_form_tick, view -> {
                    chosenRoute = route.id();
                    drawRoutes(routes);
                    routeActions();
                }));
            }
            Ui.block(routeCards, card);
        }
    }

    private void routeActions() {
        Button save = footer("保存计划", view -> save((Button) view));
        RideRouteLink link = Catalog.route(chosenRoute).carpoolLink();
        if (link == null) return;
        Button carpool = Ui.tonal(Ui.button(this, "去拼车", false, view -> startActivity(
                PhaseTwoNavigation.rideSearch(this, link.originId(), link.placeId()))));
        actions.removeView(save);
        LinearLayout row = Ui.row(this);
        Ui.weight(row, carpool);
        row.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 10), 1));
        Ui.weight(row, save);
        Ui.add(actions, row, 0);
    }

    private void save(Button button) {
        button.setEnabled(false);
        String route = chosenRoute;
        int travelCount = people;
        long time = departure;
        query(service -> service.savePlan(route, travelCount, time), plan -> {
            openDetail(PLAN, plan);
            finish();
        }, failure -> restore(button, failure));
    }

    private void loadPlan() {
        loading();
        query(service -> service.getMyPlan(recordId), this::showPlan, error -> pageError(error, this::loadPlan));
    }

    private void showPlan(Plan plan) {
        reset();
        Route route = Catalog.route(plan.routeId());
        Ui.add(content, Cards.titleCard(this, "我的计划", Catalog.ridePlace(plan.placeId()).name(),
                Catalog.ridePlace(route.originId()).name() + "出发 · " + plan.routeName()), 0);
        LinearLayout details = Ui.card(this, Ui.SURFACE);
        Ui.heading(details, "行程安排");
        Ui.caption(details, "出发时间  " + TripTime.display(plan.departureAt()));
        Ui.caption(details, "出行人数  " + plan.partySize() + " 人");
        Ui.caption(details, "预计耗时  " + plan.durationMinutes() + " 分钟");
        Ui.add(details, Ui.text(this, Fare.yuan(plan.quoteCents()) + "/人", Ui.HERO, Ui.PRIMARY, true), 12);
        Ui.caption(details, plan.quoteDetails());
        Ui.caption(details, "保存时的参考费用");
        Ui.block(content, details);
        if (plan.rideId() > 0) {
            footer("查看已发布的拼车", view -> openDetail(RIDE, plan.rideId()));
        } else {
            RideRouteLink link = route.carpoolLink();
            if (link != null) {
                footer("去拼车", view -> startActivity(
                        PhaseTwoNavigation.rideSearch(this, link.originId(), link.placeId())));
            }
        }
    }

    private void loadPublish() {
        loading();
        query(service -> service.getMyPlan(recordId), plan -> {
            if (plan.rideId() > 0) {
                openDetail(RIDE, plan.rideId());
                finish();
            } else {
                showPublish(plan);
            }
        }, error -> pageError(error, this::loadPublish));
    }

    private void showPublish(Plan plan) {
        RideRouteLink link = Catalog.route(plan.routeId()).carpoolLink();
        if (link == null) {
            openDetail(PLAN, recordId);
            finish();
            return;
        }
        if (sharedDemo()) {
            startActivity(PhaseTwoNavigation.publish(this, link.originId(), link.placeId()));
            finish();
            return;
        }
        reset();
        if (departure == 0) departure = plan.departureAt();
        String originName = Catalog.ridePlace(link.originId()).name();
        Ui.add(content, Cards.titleCard(this, "从计划发布", Catalog.ridePlace(link.placeId()).name(),
                originName + "出发"), 0);
        LinearLayout form = Ui.card(this, Ui.SURFACE);
        dateField(form);
        meetingField = Ui.field(form, R.id.meeting_point, "集合点", "例如 " + originName + "的约定上车点",
                InputType.TYPE_CLASS_TEXT, 60);
        meetingField.setText(meeting);
        Ui.add(form, Ui.text(this, "招募人数", 14, Ui.INK, true), 12);
        capacityChoices = Ui.row(this);
        Ui.add(form, capacityChoices, 7);
        refreshCapacity();
        Ui.caption(form, "填写发起人之外，还能加入几位同学。");
        Ui.block(content, form);
        footer("发布拼车", view -> publish((Button) view));
    }

    private void refreshCapacity() {
        options(capacityChoices, 3, capacity, selected -> {
            capacity = selected;
            refreshCapacity();
        });
    }

    private void publish(Button button) {
        button.setEnabled(false);
        meeting = meetingField.getText().toString();
        String location = meeting;
        int seats = capacity;
        long time = departure;
        Ui.hideKeyboard(this);
        query(service -> service.publishRide(recordId, time, location, seats), ride -> {
            openDetail(RIDE, ride);
            finish();
        }, failure -> restore(button, failure));
    }

    private void loadRide() {
        loading();
        String account = session.active();
        query(service -> {
            Ride ride = service.getRide(recordId);
            boolean own = ride.ownerId().equals(account);
            return new RidePage(ride, own, own ? null : service.getMyApplication(ride.id()),
                    own ? service.listRideApplications(ride.id()) : Collections.emptyList());
        }, this::showRide, error -> pageError(error, this::loadRide));
    }

    private void showRide(RidePage page) {
        reset();
        Ride ride = page.ride();
        long now = System.currentTimeMillis();
        boolean upcoming = ride.canCancel(now);
        Ui.add(content, Cards.titleCard(this, ride.label(now), Catalog.ridePlace(ride.placeId()).name(),
                Catalog.ridePlace(ride.originId()).name() + "出发 · "
                        + TripTime.displayWindow(ride.departureAt(), ride.latestDepartureAt())), 0);
        LinearLayout facts = Ui.card(this, Ui.SURFACE);
        LinearLayout status = Ui.row(this);
        Ui.weight(status, Ui.text(this, "出行信息", 18, Ui.INK, true));
        Ui.fit(status, Ui.badge(this, "剩余 " + ride.remaining() + " 人", Ui.TINT, Ui.ON_CONTAINER));
        Ui.add(facts, status, 0);
        if (ride.demo()) Ui.caption(facts, "演示行程，供两个本机账号练习申请与确认。");
        TextView meeting = Ui.caption(facts, "集合点  " + ride.meetingPoint());
        meeting.setTextSize(16);
        meeting.setTextColor(Ui.INK);
        Ui.caption(facts, "发起人  " + session.displayNameFor(ride.ownerId()));
        if (ride.groupSize() > 0) Ui.caption(facts, "发起方 " + ride.groupSize() + " 人，占 " + ride.occupiedSeats() + " 座");
        Ui.caption(facts, "招募 " + ride.capacity() + " 人 · 已确认 " + ride.confirmed() + " 人");
        Ui.block(content, facts);

        List<CampusMap.MapLeg> rideLegs = CampusMap.directRideLegs(ride.originId(), ride.placeId());
        if (!rideLegs.isEmpty()) {
            CampusMapView rideMap = new CampusMapView(this);
            rideMap.showRoute(ride.originId(), ride.placeId(), rideLegs, true);
            String originName = Catalog.ridePlace(ride.originId()).name();
            String destName = Catalog.ridePlace(ride.placeId()).name();
            Ui.block(content, MapDialogs.createRouteMapCard(
                    this, "行程路线图", originName + " → " + destName + " · 集合点：" + ride.meetingPoint(),
                    rideMap, 185,
                    () -> MapDialogs.showRouteDialog(this, originName + " → " + destName,
                            ride.originId(), ride.placeId(), rideLegs, null, null),
                    CampusMap.coordinateOf(ride.placeId()), destName));
        }
        String preferences = ride.preferences().summary();
        String rideNote = ride.preferences().note();
        if (!preferences.isEmpty() || !rideNote.isEmpty()) {
            LinearLayout comfort = Ui.card(this, Ui.SURFACE);
            Ui.heading(comfort, "同行偏好");
            if (!preferences.isEmpty()) Ui.caption(comfort, preferences);
            if (!rideNote.isEmpty()) Ui.caption(comfort, rideNote);
            Ui.block(content, comfort);
        }
        if (page.own()) {
            showApplications(page, upcoming);
        } else if (ride.cancelled()) {
            Ui.empty(content, "已取消", "发布者已取消这条拼车，原报名记录仍会保留。");
        } else if (page.application() != null) {
            Application application = page.application();
            String state = application.status().label();
            String note = switch (application.status()) {
                case PENDING -> upcoming ? "等待发起人确认，可以在「我的申请」查看进度。"
                        : "行程已出发，这条申请未获确认。";
                case CONFIRMED -> "请按约定时间到达集合点。";
                case NOT_SELECTED -> "本次拼车名额已满。";
                case WITHDRAWN -> "你已撤回申请，发布者无法再确认，剩余座位不变。";
            };
            Ui.empty(content, state, note);
        } else if (upcoming && ride.remaining() > 0) {
            footer("申请加入", view -> apply((Button) view, ride.id()));
        }
        if (CommunityService.isRideGroupMember(ride, session.active(), page.application())) {
            footer("进入同行小群", view -> startActivity(PhaseTwoNavigation.group(this, ride.id())))
                    .setId(R.id.ride_group_entry);
        }
    }

    private void showApplications(RidePage page, boolean upcoming) {
        Ui.space(content, 17);
        Ui.heading(content, "报名申请");
        if (page.applications().isEmpty()) {
            Ui.empty(content, "暂无申请", "其他账号申请后会显示在这里。");
            return;
        }
        for (Application application : page.applications()) {
            LinearLayout card = Cards.listCard(this, session.displayNameFor(application.applicantId()),
                    page.ride().applicationLabel(application),
                    !page.ride().cancelled() && application.status() == Status.CONFIRMED);
            Ui.caption(card, TripTime.display(application.createdAt()));
            if (upcoming && application.status() == Status.PENDING && page.ride().remaining() > 0) {
                Ui.block(card, Ui.button(this, "确认申请", true, view ->
                        confirm((Button) view, application.id())));
            }
            Ui.block(content, card);
        }
    }

    private void apply(Button button, long rideId) {
        button.setEnabled(false);
        query(service -> service.apply(rideId), ignored -> loadRide(), failure -> restore(button, failure));
    }

    private void confirm(Button button, long applicationId) {
        button.setEnabled(false);
        query(service -> {
            service.confirm(applicationId);
            return true;
        }, ignored -> loadRide(), failure -> restore(button, failure));
    }

    private void restore(Button button, String failure) {
        button.setEnabled(true);
        message(failure);
    }

    private record RidePage(Ride ride, boolean own, Application application, List<Application> applications) {}
}
