package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.CommunityRecords.PlaceNote;
import com.hexp.campuscarpool.domain.CommunityService;
import com.hexp.campuscarpool.domain.Fare;
import com.hexp.campuscarpool.domain.RideRouteLink;
import com.hexp.campuscarpool.domain.RideSearch.Criteria;
import com.hexp.campuscarpool.domain.RideSearch.Match;
import com.hexp.campuscarpool.domain.RoutePlanning;
import com.hexp.campuscarpool.domain.TripRecords.AppliedRide;
import com.hexp.campuscarpool.domain.TripRecords.Plan;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;
import com.hexp.campuscarpool.domain.TripTime;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

public final class MainActivity extends BaseActivity {
    private static final int RIDES = 0;
    private static final int ROUTES = 1;
    private static final int PLACES = 2;
    private static final int MINE = 3;
    private static final int PUBLISH_RIDE = 1;
    private static final int PICK_AVATAR = 2;
    private static final int MY_PUBLISHED = 1;
    private final Button[] navigation = new Button[4];
    private LinearLayout content;
    private Button accountButton;
    private ScrollView scroll;
    private int tab = RIDES;
    private int revision;
    private int history = 0;
    private String origin;
    private String destination;
    private LocalDate date;
    private LocalTime earliest;
    private LocalTime latest;
    private int seats = 1;
    private boolean filtersOpen;
    private boolean favoritesOnly;
    private String keyword = "";
    private String category;
    private RoutePlanning.Endpoint routeOrigin = RoutePlanning.resolve(Catalog.CAMPUS_ID, null, null);
    private RoutePlanning.Endpoint routeDestination = RoutePlanning.resolve(null, null, null);
    private boolean routeQueried;
    private long noteId;
    private PlaceNotesPage notePage;
    private boolean placeCatalogOpen;
    private boolean resumed;
    private boolean pendingPromptShown;
    private final Handler pendingHandler = new Handler(Looper.getMainLooper());
    private final Runnable pendingPoll = this::refreshSharedPending;
    private Map<Long, Integer> sharedPending = Collections.emptyMap();
    private boolean pendingQueryRunning;
    private AlertDialog pendingDialog;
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
            pendingPromptShown = previous.getBoolean("pendingPromptShown");
            origin = previous.getString("origin");
            destination = previous.getString("destination");
            String savedDate = previous.getString("date");
            date = savedDate == null ? null : LocalDate.parse(savedDate);
            if (previous.containsKey("earliest")) {
                earliest = LocalTime.ofSecondOfDay(previous.getInt("earliest"));
                latest = LocalTime.ofSecondOfDay(previous.getInt("latest"));
            }
            seats = previous.getInt("seats", 1);
            filtersOpen = previous.getBoolean("filtersOpen");
            keyword = previous.getString("keyword", "");
            category = previous.getString("category");
            favoritesOnly = previous.getBoolean("favoritesOnly");
            routeOrigin = readRouteEndpoint(previous, "routeOrigin", Catalog.CAMPUS_ID);
            routeDestination = readRouteEndpoint(previous, "routeDestination", null);
            routeQueried = previous.getBoolean("routeQueried");
            noteId = previous.getLong("noteId");
            placeCatalogOpen = previous.getBoolean("placeCatalogOpen");
        } else {
            applyNavigation(getIntent());
        }
        setContentView(R.layout.activity_main);
        Ui.applyInsets(findViewById(R.id.main_root));
        content = findViewById(R.id.main_content);
        scroll = findViewById(R.id.main_scroll);
        setupHeader();
        setupNav();
        notePage = new PlaceNotesPage(this, previous);
    }

    @Override protected void onResume() {
        super.onResume();
        if (content == null || !requireSession()) return;
        resumed = true;
        render(false);
        if (sharedDemo()) {
            refreshSharedPending();
        } else if (!pendingPromptShown) {
            query(CarpoolService::pendingApplicationsForMyRides, this::showPendingApplications, error -> {});
        }
    }

    @Override protected void onPause() {
        resumed = false;
        pendingHandler.removeCallbacks(pendingPoll);
        super.onPause();
    }

    private void refreshSharedPending() {
        if (!resumed || pendingQueryRunning) return;
        pendingQueryRunning = true;
        query(CarpoolService::pendingApplicationsForMyRides, pending -> {
            showPendingApplications(pending);
            finishPendingPoll();
        }, error -> finishPendingPoll());
    }

    private void finishPendingPoll() {
        pendingQueryRunning = false;
        if (resumed) pendingHandler.postDelayed(pendingPoll, 3000);
    }

    private void showPendingApplications(Map<Long, Integer> pendingByRide) {
        if (!resumed || pendingDialog != null) return;
        if (sharedDemo()) {
            boolean hasNew = pendingByRide.entrySet().stream()
                    .anyMatch(item -> item.getValue() > sharedPending.getOrDefault(item.getKey(), 0));
            sharedPending = pendingByRide;
            if (!hasNew) return;
        } else {
            if (pendingPromptShown || pendingByRide.isEmpty()) return;
            pendingPromptShown = true;
        }
        int count = pendingByRide.values().stream().mapToInt(Integer::intValue).sum();
        pendingDialog = new AlertDialog.Builder(this)
                .setTitle("拼车申请提醒")
                .setMessage("你有 " + count + " 条拼车申请待确认。")
                .setNegativeButton("稍后处理", null)
                .setPositiveButton("查看申请", (dialog, which) -> {
                    if (pendingByRide.size() == 1) {
                        openDetail(DetailActivity.RIDE, pendingByRide.keySet().iterator().next());
                    } else {
                        history = MY_PUBLISHED;
                        select(MINE);
                    }
                }).create();
        pendingDialog.setOnDismissListener(dialog -> pendingDialog = null);
        pendingDialog.show();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyNavigation(intent);
        if (scroll != null) scroll.scrollTo(0, 0);
    }

    private void applyNavigation(Intent intent) {
        String target = intent.getStringExtra(PhaseTwoNavigation.TARGET);
        if (PhaseTwoNavigation.ROUTES.equals(target)) {
            routeOrigin = RoutePlanning.resolve(Catalog.CAMPUS_ID, null, null);
            routeDestination = RoutePlanning.resolve(intent.getStringExtra(PhaseTwoNavigation.PLACE_ID),
                    intent.getStringExtra(PhaseTwoNavigation.PLACE_NAME),
                    intent.getStringExtra(PhaseTwoNavigation.ADDRESS));
            routeQueried = routeDestination.selected();
            tab = ROUTES;
        } else if (PhaseTwoNavigation.RIDES.equals(target)) {
            RideRouteLink link = RideRouteLink.fromSelection(intent.getStringExtra(PhaseTwoNavigation.ORIGIN_ID),
                    intent.getStringExtra(PhaseTwoNavigation.PLACE_ID));
            if (link == null) {
                Toast.makeText(this, "无法使用这组起终点，请手动筛选。", Toast.LENGTH_SHORT).show();
                return;
            }
            origin = link.originId();
            destination = link.placeId();
            date = null;
            earliest = null;
            latest = null;
            seats = 1;
            filtersOpen = false;
            tab = RIDES;
        } else if (PhaseTwoNavigation.NOTE.equals(target)) {
            noteId = intent.getLongExtra(PhaseTwoNavigation.NOTE_ID, 0);
            placeCatalogOpen = false;
            tab = PLACES;
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_AVATAR && resultCode == RESULT_OK && data != null && data.getData() != null) {
            saveAvatar(data.getData());
        }
        if (requestCode == PUBLISH_RIDE && resultCode == RESULT_OK) {
            origin = null;
            destination = null;
            date = null;
            earliest = null;
            latest = null;
            seats = 1;
            filtersOpen = false;
            scroll.scrollTo(0, 0);
            Toast.makeText(this, "拼车已发布", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
        state.putInt("history", history);
        state.putBoolean("pendingPromptShown", pendingPromptShown);
        state.putString("origin", origin);
        state.putString("destination", destination);
        state.putString("date", date == null ? null : date.toString());
        if (earliest != null) {
            state.putInt("earliest", earliest.toSecondOfDay());
            state.putInt("latest", latest.toSecondOfDay());
        }
        state.putInt("seats", seats);
        state.putBoolean("filtersOpen", filtersOpen);
        state.putString("keyword", keyword);
        state.putString("category", category);
        state.putBoolean("favoritesOnly", favoritesOnly);
        writeRouteEndpoint(state, "routeOrigin", routeOrigin);
        writeRouteEndpoint(state, "routeDestination", routeDestination);
        state.putBoolean("routeQueried", routeQueried);
        state.putLong("noteId", noteId);
        state.putBoolean("placeCatalogOpen", placeCatalogOpen);
        if (notePage != null) notePage.saveState(state);
    }

    private void setupHeader() {
        LinearLayout header = findViewById(R.id.main_header);
        TextView brand = Ui.text(this, "校园拼车", 23, Ui.INK, true);
        brand.setAccessibilityHeading(true);
        Ui.weight(header, brand);
        String label = session.displayNameFor(session.active());
        Button account = Ui.button(this, label, false, view -> showAccountSwitch());
        account.setId(R.id.account_action);
        account.setContentDescription(getString(R.string.switch_account_description, label));
        Ui.fit(header, account);
        accountButton = account;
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
        String[] names = {"拼车", "路线规划", "地点笔记", "我的"};
        int[] ids = {R.id.nav_rides, R.id.nav_routes, R.id.nav_places, R.id.nav_account};
        int[] icons = {R.drawable.ic_rides, R.drawable.ic_routes, R.drawable.ic_places, R.drawable.ic_account};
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
        if (target == PLACES) {
            noteId = 0;
            placeCatalogOpen = false;
        }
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
        findViewById(R.id.main_root).setBackgroundColor(Ui.PAPER);
        switch (tab) {
            case RIDES -> rides(ticket);
            case ROUTES -> routes();
            case PLACES -> notes(ticket);
            case MINE -> mine(ticket);
            default -> throw new IllegalStateException("Unknown tab " + tab);
        }
        if (resetScroll) scroll.scrollTo(0, 0);
    }

    private void rides(int ticket) {
        content.addView(rideBanner(), new LinearLayout.LayoutParams(-1, Ui.dp(this, 112)));
        Ui.block(content, Ui.button(this, "发布拼车", true, view ->
                startActivityForResult(new Intent(this, PublishRideActivity.class), PUBLISH_RIDE)));

        LinearLayout feedHeader = Ui.row(this);
        TextView title = Ui.text(this, "同学行程", 20, Ui.INK, true);
        title.setAccessibilityHeading(true);
        Ui.weight(feedHeader, title);
        if (sharedDemo()) Ui.fit(feedHeader, Ui.button(this, "刷新", false, view -> render(false)));
        Ui.fit(feedHeader, Ui.button(this, filtersOpen ? "收起筛选" : "筛选", false, view -> {
            filtersOpen = !filtersOpen;
            render(false);
        }));
        Ui.block(content, feedHeader);

        List<String> activeFilters = new ArrayList<>();
        if (origin != null) activeFilters.add("从" + Catalog.ridePlace(origin).name() + "出发");
        if (destination != null) activeFilters.add("去" + Catalog.ridePlace(destination).name());
        if (date != null) activeFilters.add(Ui.dateLabel(date));
        if (earliest != null) activeFilters.add(earliest + "–" + latest);
        if (seats > 1) activeFilters.add("至少 " + seats + " 个空位");
        if (filtersOpen) Ui.add(content, rideFilters(), 6);
        else if (!activeFilters.isEmpty()) Ui.caption(content, "筛选条件  " + String.join(" · ", activeFilters));

        LinearLayout result = Ui.column(this);
        result.setId(R.id.ride_list);
        Ui.add(content, result, 4);
        Ui.caption(result, "正在读取拼车…");
        Criteria criteria = new Criteria(origin, destination, date, earliest, latest, seats);
        query(service -> {
            if (activeFilters.isEmpty()) service.ensurePracticeRide();
            return service.searchMatchingRides(criteria);
        }, matches -> {
            if (ticket != revision) return;
            result.removeAllViews();
            showRideFeed(result, matches, !activeFilters.isEmpty());
        }, error -> showError(result, ticket, error));
    }

    private void showRideFeed(LinearLayout result, List<Match> matches, boolean filtered) {
        List<Ride> mine = new ArrayList<>();
        boolean hasPeers = false;
        String account = session.active();
        long now = System.currentTimeMillis();
        for (Match match : matches) {
            Ride ride = match.ride();
            if (ride.ownerId().equals(account)) {
                mine.add(ride);
            } else {
                hasPeers = true;
                LinearLayout card = Cards.match(this, match, ride.label(now));
                View.OnClickListener details = view -> openDetail(DetailActivity.RIDE, ride.id());
                Ui.clickable(card, details);
                Ui.add(card, Ui.button(this, "查看与申请", false, details), 10);
                Ui.block(result, card);
            }
        }

        if (!hasPeers) {
            if (filtered) {
                Ui.empty(result, "暂无符合条件的同学行程", "可以调整出发地、目的地、时段或空位条件。");
                RideRouteLink link = RideRouteLink.fromSelection(origin, destination);
                if (link != null) {
                    Button publish = Ui.button(this, "发布这段拼车", true, view -> startActivityForResult(
                            PhaseTwoNavigation.publish(this, link.originId(), link.placeId()), PUBLISH_RIDE));
                    publish.setId(R.id.publish_linked_ride);
                    Ui.block(result, publish);
                }
            } else {
                Ui.empty(result, "暂无其他同学的行程", "有新行程时会在这里显示。");
            }
        }
        if (!mine.isEmpty()) {
            Ui.space(result, 16);
            Ui.heading(result, "我的行程");
            for (Ride ride : mine) addRide(result, ride, ride.label(now));
        }
    }

    private FrameLayout rideBanner() {
        FrameLayout banner = new FrameLayout(this);
        banner.setBackground(Ui.shape(this, Ui.FOREST, 20, 0));
        banner.setClipToOutline(true);

        ImageView image = new ImageView(this);
        image.setImageResource(R.drawable.campus_ride_banner);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        banner.addView(image, new FrameLayout.LayoutParams(-1, -1));

        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xe0103129, 0x60103129, 0x00103129}));
        banner.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        TextView heading = Ui.text(this, "找同行", 27, Ui.WHITE, true);
        heading.setAccessibilityHeading(true);
        FrameLayout.LayoutParams title = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM);
        title.setMargins(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 16));
        banner.addView(heading, title);
        return banner;
    }

    private LinearLayout rideFilters() {
        LinearLayout filters = Ui.card(this, Ui.SURFACE);
        LinearLayout header = Ui.row(this);
        TextView title = Ui.text(this, "筛选拼车", 19, Ui.INK, true);
        title.setAccessibilityHeading(true);
        Ui.weight(header, title);
        if (origin != null || destination != null || date != null || seats > 1) {
            Button reset = Ui.button(this, "清除筛选", false, view -> {
                origin = null;
                destination = null;
                date = null;
                earliest = null;
                latest = null;
                seats = 1;
                render(false);
            });
            reset.setTextSize(13);
            Ui.fit(header, reset);
        }
        Ui.add(filters, header, 0);

        Ui.add(filters, tripPlaceFilter(true), 8);
        Ui.add(filters, tripPlaceFilter(false), 4);

        TextView dateLabel = Ui.text(this, "出发日期", 14, Ui.INK, true);
        Ui.add(filters, dateLabel, 12);
        LocalDate today = LocalDate.now(TripTime.ZONE);
        LocalDate tomorrow = today.plusDays(1);
        boolean custom = date != null && !date.equals(today) && !date.equals(tomorrow);

        LinearLayout dates = Ui.row(this);
        addDateOption(dates, "今天", today.equals(date), view -> selectRideDate(today));
        addDateOption(dates, "明天", tomorrow.equals(date), view -> selectRideDate(tomorrow));
        Button calendar = addDateOption(dates, custom ? Ui.dateLabel(date) : "选日期", custom,
                view -> Ui.pickDate(this, date == null ? today : date, this::selectRideDate));
        calendar.setId(R.id.date_filter);
        calendar.setContentDescription(custom ? "出发日期，" + Ui.dateLabel(date) : "选择其他出发日期");
        Ui.add(filters, dates, 4);

        String timeLabel = earliest == null ? "任意时段" : earliest + "–" + latest;
        Button time = Ui.button(this, timeLabel, false, view -> {
            if (date == null) Ui.pickDate(this, tomorrow, this::chooseSearchTime);
            else chooseSearchTime(date);
        });
        time.setId(R.id.time_filter);
        time.setContentDescription("出发时段 " + timeLabel);
        Ui.add(filters, time, 8);

        Button seatsButton = Ui.button(this, seats == 1 ? "仅看有空位" : "至少 " + seats + " 个空位",
                false, view -> chooseSeats());
        seatsButton.setId(R.id.seats_filter);
        Ui.add(filters, seatsButton, 6);
        return filters;
    }

    private Button tripPlaceFilter(boolean choosingOrigin) {
        String label = choosingOrigin ? "出发地" : "目的地";
        String id = choosingOrigin ? origin : destination;
        String name = id == null ? "全部" + label : Catalog.ridePlace(id).name();
        Button button = Ui.button(this, name, false, view -> chooseTripPlace(choosingOrigin));
        button.setId(choosingOrigin ? R.id.origin_filter : R.id.place_filter);
        button.setContentDescription(label + " " + name);
        if (id != null) button.setBackgroundTintList(ColorStateList.valueOf(Ui.SAGE));
        return button;
    }

    private Button addDateOption(LinearLayout row, String label, boolean selected, View.OnClickListener click) {
        Button button = Ui.button(this, label, false, click);
        button.setTextSize(14);
        button.setSelected(selected);
        if (selected) button.setBackgroundTintList(ColorStateList.valueOf(Ui.SAGE));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() != 0) layout.setMarginStart(Ui.dp(this, 6));
        row.addView(button, layout);
        return button;
    }

    private void selectRideDate(LocalDate selected) {
        date = selected.equals(date) ? null : selected;
        if (date == null) {
            earliest = null;
            latest = null;
        }
        render(false);
    }

    private void chooseTripPlace(boolean choosingOrigin) {
        List<Catalog.Place> places = Catalog.ridePlaces();
        String label = choosingOrigin ? "出发地" : "目的地";
        String current = choosingOrigin ? origin : destination;
        String[] labels = new String[places.size() + 1];
        labels[0] = "全部" + label;
        int selected = 0;
        for (int i = 0; i < places.size(); i++) {
            labels[i + 1] = places.get(i).name();
            if (places.get(i).id().equals(current)) selected = i + 1;
        }
        new AlertDialog.Builder(this).setTitle("选择" + label)
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    String chosen = index == 0 ? null : places.get(index - 1).id();
                    if (choosingOrigin) origin = chosen;
                    else destination = chosen;
                    dialog.dismiss();
                    render(false);
                }).setNegativeButton("取消", null).show();
    }

    private void chooseSearchTime(LocalDate selectedDate) {
        LocalTime initialStart = earliest == null ? LocalTime.of(14, 0) : earliest;
        LocalTime initialEnd = latest == null ? LocalTime.of(15, 0) : latest;
        Ui.pickTime(this, "开始时间", initialStart, start -> Ui.pickTime(this, "结束时间",
                initialEnd.isBefore(start) ? start : initialEnd, end -> {
                    if (end.isBefore(start)) {
                        message("最晚出发时间须等于或晚于最早出发时间。");
                        return;
                    }
                    date = selectedDate;
                    earliest = start;
                    latest = end;
                    render(false);
                }));
    }

    private void chooseSeats() {
        String[] labels = {"仅看有空位", "至少 2 个空位", "至少 3 个空位"};
        new AlertDialog.Builder(this).setTitle("所需空位")
                .setSingleChoiceItems(labels, seats - 1, (dialog, index) -> {
                    seats = index + 1;
                    dialog.dismiss();
                    render(false);
                }).setNegativeButton("取消", null).show();
    }

    private void routes() {
        Ui.heading(content, "路线规划");
        int swapSize = Ui.dp(this, 48);
        int gap = Ui.dp(this, 8);
        LinearLayout labels = Ui.row(this);
        Ui.weight(labels, Ui.text(this, "出发地", 14, Ui.MUTED, false));
        labels.addView(new View(this), new LinearLayout.LayoutParams(swapSize + 2 * gap, 0));
        Ui.weight(labels, Ui.text(this, "目的地", 14, Ui.MUTED, false));
        Ui.block(content, labels);

        LinearLayout endpoints = Ui.row(this);
        Ui.weight(endpoints, routeEndpointButton("出发地", routeOrigin, true));
        Button swap = Ui.button(this, "⇄", false, view -> {
            RoutePlanning.Endpoint previousOrigin = routeOrigin;
            routeOrigin = routeDestination;
            routeDestination = previousOrigin;
            routeQueried = false;
            render(false);
        });
        swap.setContentDescription("交换出发地和目的地");
        swap.setTextSize(22);
        Ui.pad(swap, 0, 0);
        boolean canSwap = routeOrigin.selected() && routeDestination.selected();
        swap.setEnabled(canSwap);
        swap.setAlpha(canSwap ? 1f : 0.45f);
        LinearLayout.LayoutParams swapLayout = new LinearLayout.LayoutParams(swapSize, -2);
        swapLayout.setMargins(gap, 0, gap, 0);
        endpoints.addView(swap, swapLayout);
        Ui.weight(endpoints, routeEndpointButton("目的地", routeDestination, false));
        Ui.add(content, endpoints, 4);
        if (!routeDestination.address().isEmpty()) Ui.caption(content, routeDestination.address());
        Ui.block(content, Ui.button(this, "查询路线", true, view -> {
            routeQueried = true;
            render(false);
        }));
        popularRouteDestinations();

        if (!routeQueried) return;
        if (!routeOrigin.selected() || !routeDestination.selected()) {
            Ui.empty(content, "请选择出发地和目的地", "选好后再次点击「查询路线」。");
            return;
        }
        String originId = routeOrigin.placeId();
        String destinationId = routeDestination.placeId();
        if (originId != null && originId.equals(destinationId)) {
            Ui.empty(content, "出发地和目的地相同，请重选", "选择两个不同的地点后再查询。");
            return;
        }
        List<Catalog.Route> options = Catalog.getRoutes(originId, destinationId);
        if (options.isEmpty()) {
            Ui.empty(content, "暂无参考方案", "可查询丰台校区与热门目的地之间的往返路线。");
            return;
        }
        for (Catalog.Route route : options) {
            LinearLayout card = Cards.listCard(this, route.name(), route.minutes() + " 分钟", false);
            for (Catalog.Segment segment : route.segments()) {
                Ui.caption(card, segment.mode() + " · " + segment.minutes() + " 分钟 · " + segment.description());
            }
            RideRouteLink link = route.carpoolLink();
            if (link != null) {
                Ui.block(card, Ui.button(this, "去拼车", true, view -> startActivity(
                        PhaseTwoNavigation.rideSearch(this, link.originId(), link.placeId()))));
            }
            Ui.block(content, card);
        }
        Ui.block(content, Ui.button(this, "比较与保存路线", false,
                view -> startActivity(DetailActivity.routeComparison(this, originId, destinationId))));
    }

    private Button routeEndpointButton(String label, RoutePlanning.Endpoint endpoint, boolean isOrigin) {
        Button picker = Ui.button(this, endpoint.name().isEmpty() ? "选择" + label : endpoint.name(),
                false, view -> chooseRoutePlace(label, isOrigin));
        picker.setContentDescription(label + "，" + picker.getText());
        return picker;
    }

    private void chooseRoutePlace(String label, boolean isOrigin) {
        List<Catalog.Place> places = Catalog.ridePlaces();
        String[] labels = places.stream().map(Catalog.Place::name).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("选择" + label).setItems(labels, (dialog, index) -> {
            setRouteEndpoint(places.get(index), isOrigin);
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void popularRouteDestinations() {
        Ui.heading(content, "热门目的地");
        List<Catalog.Place> places = Catalog.places();
        for (int index = 0; index < places.size(); index += 2) {
            LinearLayout row = Ui.row(this);
            for (Catalog.Place place : places.subList(index, Math.min(index + 2, places.size()))) {
                Button button = Ui.button(this, place.name(), false, view -> setRouteEndpoint(place, false));
                button.setContentDescription("填入目的地 " + place.name());
                Ui.weight(row, button);
            }
            Ui.add(content, row, 4);
        }
    }

    private void setRouteEndpoint(Catalog.Place place, boolean isOrigin) {
        RoutePlanning.Endpoint endpoint = RoutePlanning.resolve(place.id(), null, null);
        if (isOrigin) routeOrigin = endpoint;
        else routeDestination = endpoint;
        routeQueried = false;
        render(false);
    }

    private static RoutePlanning.Endpoint readRouteEndpoint(Bundle state, String key, String defaultId) {
        return RoutePlanning.resolve(state.getString(key + "Id", defaultId),
                state.getString(key + "Name"), state.getString(key + "Address"));
    }

    private static void writeRouteEndpoint(Bundle state, String key, RoutePlanning.Endpoint endpoint) {
        state.putString(key + "Id", endpoint.placeId());
        state.putString(key + "Name", endpoint.name());
        state.putString(key + "Address", endpoint.address());
    }

    private void notes(int ticket) {
        if (placeCatalogOpen) {
            Ui.add(content, Ui.button(this, "返回笔记列表", false, view -> select(PLACES)), 0);
            places();
            return;
        }
        notePage.show(content, noteId, () -> ticket == revision, () -> select(PLACES));
    }

    private void openPlaceCatalog(boolean favorites) {
        keyword = "";
        category = null;
        favoritesOnly = favorites;
        noteId = 0;
        placeCatalogOpen = true;
        Ui.hideKeyboard(this);
        tab = PLACES;
        render(true);
    }

    private void places() {
        FrameLayout banner = Cards.photoPanel(this, R.drawable.campus_discovery_banner, 0xec142d22, 0x10142d22);
        LinearLayout headline = Ui.column(this);
        TextView heading = Ui.text(this, "地点笔记", 26, Ui.WHITE, true);
        heading.setAccessibilityHeading(true);
        Ui.add(headline, heading, 0);
        Ui.add(headline, Ui.text(this, "从丰台校区出发", 14, 0xfff3f2e1, false), 2);
        FrameLayout.LayoutParams headlineLayout = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        headlineLayout.setMargins(Ui.dp(this, 18), 0, Ui.dp(this, 18), Ui.dp(this, 13));
        banner.addView(headline, headlineLayout);
        content.addView(banner, new LinearLayout.LayoutParams(-1, Ui.dp(this, 118)));

        LinearLayout tools = Ui.card(this, Ui.SURFACE);
        EditText search = Ui.field(tools, View.generateViewId(), "找附近的目的地", "搜地点、区域或地址",
                InputType.TYPE_CLASS_TEXT, 40);
        search.setText(keyword);
        LinearLayout result = Ui.column(this);
        Button favoriteFilter = Ui.button(this, "", false, view -> {
            favoritesOnly = !favoritesOnly;
            Button button = (Button) view;
            updateFavoriteFilter(button, session.favoritePlaces().size());
            showPlaces(result, button);
        });
        updateFavoriteFilter(favoriteFilter, session.favoritePlaces().size());
        Ui.add(tools, favoriteFilter, 8);

        HorizontalScrollView categories = new HorizontalScrollView(this);
        categories.setHorizontalScrollBarEnabled(false);
        LinearLayout options = Ui.row(this);
        String[] labels = {"全部", "交通枢纽", "公园", "文化场馆", "商圈"};
        for (int i = 0; i < labels.length; i++) {
            String selectedCategory = i == 0 ? null : labels[i];
            Button button = Ui.button(this, labels[i], false, view -> {
                category = selectedCategory;
                for (int j = 0; j < options.getChildCount(); j++) {
                    styleChoice((Button) options.getChildAt(j), options.getChildAt(j) == view);
                }
                showPlaces(result, favoriteFilter);
            });
            button.setTextSize(13);
            styleChoice(button, java.util.Objects.equals(category, selectedCategory));
            LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2, -2);
            if (i != 0) layout.setMarginStart(Ui.dp(this, 6));
            options.addView(button, layout);
        }
        categories.addView(options);
        Ui.add(tools, categories, 8);
        Ui.block(content, tools);
        Ui.block(content, result);
        showPlaces(result, favoriteFilter);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                keyword = value.toString();
                showPlaces(result, favoriteFilter);
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private static void styleChoice(Button button, boolean selected) {
        button.setSelected(selected);
        button.setBackgroundTintList(selected ? ColorStateList.valueOf(Ui.SAGE) : null);
    }

    private void updateFavoriteFilter(Button button, int count) {
        button.setText((favoritesOnly ? "只看收藏" : "我的收藏") + " · " + count);
        button.setContentDescription((favoritesOnly ? "关闭只看收藏" : "只看收藏") + "，" + count + " 个地点");
        styleChoice(button, favoritesOnly);
    }

    private void showPlaces(LinearLayout result, Button favoriteFilter) {
        result.removeAllViews();
        Set<String> favorites = session.favoritePlaces();
        List<Catalog.Place> matches = new ArrayList<>(Catalog.findPlaces(keyword, category));
        if (favoritesOnly) matches.removeIf(place -> !favorites.contains(place.id()));
        Ui.heading(result, favoritesOnly ? "收藏地点" : "可探索的地点");
        if (matches.isEmpty()) {
            if (favoritesOnly && favorites.isEmpty()) {
                Ui.empty(result, "还没有收藏", "在地点卡片上点收藏，下次就能直接找到。");
            } else {
                Ui.empty(result, "没有找到地点", "换个关键词或类别试试。");
            }
            return;
        }
        for (Catalog.Place place : matches) {
            boolean favorite = favorites.contains(place.id());
            LinearLayout card = Cards.listCard(this, place.name(), place.category(), true);
            Ui.caption(card, place.area() + " · " + place.address());
            LinearLayout actions = Ui.row(this);
            Button star = Ui.button(this, "", false, view -> {
                session.toggleFavoritePlace(place.id());
                Set<String> saved = session.favoritePlaces();
                updateFavoriteFilter(favoriteFilter, saved.size());
                if (favoritesOnly) showPlaces(result, favoriteFilter);
                else updatePlaceFavorite((Button) view, place, saved.contains(place.id()));
            });
            updatePlaceFavorite(star, place, favorite);
            Ui.weight(actions, Ui.button(this, "查看路线", false, view -> startActivity(
                    PhaseTwoNavigation.routes(this, place.id(), place.name(), place.address()))));
            LinearLayout.LayoutParams favoriteLayout = new LinearLayout.LayoutParams(-2, -2);
            favoriteLayout.setMarginStart(Ui.dp(this, 8));
            actions.addView(star, favoriteLayout);
            Ui.add(card, actions, 10);
            Ui.clickable(card, view -> openPlace(DetailActivity.PLACE, place.id()));
            Ui.block(result, card);
        }
    }

    private static void updatePlaceFavorite(Button button, Catalog.Place place, boolean saved) {
        button.setText(saved ? "已收藏" : "收藏");
        button.setContentDescription((saved ? "取消收藏" : "收藏") + place.name());
        styleChoice(button, saved);
    }

    private enum ProfileTheme {
        FOREST("松林绿", 0xffdbeee1, 0xff194c3d),
        BLUE("夜航蓝", 0xffdfe8ff, 0xff223e73),
        AMBER("暖灯琥珀", 0xffffe6cb, 0xff704126);

        final String label;
        final int pale;
        final int ink;

        ProfileTheme(String label, int pale, int ink) {
            this.label = label;
            this.pale = pale;
            this.ink = ink;
        }
    }

    private record ProfileRecords(List<Plan> plans, List<Ride> rides, List<AppliedRide> applications,
                                  List<PlaceNote> notes, List<PlaceNote> favorites,
                                  Map<Long, Integer> pendingByRide) {}

    private void mine(int ticket) {
        ProfileTheme theme = ProfileTheme.FOREST;
        for (ProfileTheme option : ProfileTheme.values()) {
            if (option.name().equals(session.profileTheme())) theme = option;
        }
        findViewById(R.id.main_root).setBackground(new CampusBackdrop(theme.pale, theme.ink, false));
        FrameLayout banner = profileBanner(theme);
        content.addView(banner, new LinearLayout.LayoutParams(-1, Ui.dp(this, 136)));
        if (managementNotice != null) {
            TextView notice = Ui.text(this, managementNotice, 14,
                    managementNoticeError ? Ui.ERROR : Ui.GREEN, false);
            notice.setId(R.id.management_notice);
            notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            Ui.block(content, notice);
        }
        LinearLayout shortcuts = Ui.row(this);
        Button favorites = Ui.button(this, "收藏地点 · " + session.favoritePlaces().size(), false, view -> {
            openPlaceCatalog(true);
        });
        Ui.weight(shortcuts, favorites);
        View gap = new View(this);
        shortcuts.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        ProfileTheme current = theme;
        Ui.weight(shortcuts, Ui.button(this, "更换主题", false, view -> chooseProfileTheme(current)));
        Ui.block(content, shortcuts);
        LinearLayout edit = Ui.row(this);
        Ui.weight(edit, Ui.button(this, "更换头像", false, view -> chooseAvatar()));
        View editGap = new View(this);
        edit.addView(editGap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        Ui.weight(edit, Ui.button(this, "修改昵称", false, view -> editNickname()));
        Ui.block(content, edit);

        LinearLayout records = Ui.column(this);
        Ui.block(content, records);
        Ui.caption(records, "正在读取出行记录…");
        query(service -> {
            CommunityService community = service.community();
            return new ProfileRecords(service.listMyPlans(), service.listMyRides(), service.listMyApplications(),
                    community.listMyNotes(), community.listFavoriteNotes(), service.pendingApplicationsForMyRides());
        }, data -> {
            if (ticket == revision) showProfileRecords(records, data, current);
        }, error -> showError(records, ticket, error));

        Ui.block(content, Ui.button(this, "退出登录", false, view -> showAccountSwitch()));
    }

    private FrameLayout profileBanner(ProfileTheme theme) {
        FrameLayout banner = new FrameLayout(this);
        banner.setBackground(new CampusBackdrop(theme.pale, theme.ink, true));
        banner.setClipToOutline(true);
        LinearLayout identity = Ui.row(this);
        TextView avatar = Ui.text(this, "demo_a".equals(session.active()) ? "A" : "B", 26, theme.ink, true);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.shape(this, theme.pale, 28, 0));
        int avatarSize = Ui.dp(this, 54);
        ImageView portrait = new ImageView(this);
        portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);
        portrait.setBackground(Ui.shape(this, theme.pale, 28, 0));
        portrait.setClipToOutline(true);
        android.graphics.Bitmap image = android.graphics.BitmapFactory.decodeFile(avatarFile(session.active()).getPath());
        View shown = avatar;
        if (image != null) {
            portrait.setImageBitmap(image);
            shown = portrait;
        }
        shown.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        shown.setContentDescription("更换头像");
        Ui.clickable(shown, view -> chooseAvatar());
        identity.addView(shown, new LinearLayout.LayoutParams(avatarSize, avatarSize));

        LinearLayout info = Ui.column(this);
        Ui.pad(info, 12, 0);
        TextView name = Ui.text(this, session.displayNameFor(session.active()), 25, Ui.WHITE, true);
        name.setAccessibilityHeading(true);
        Ui.add(info, name, 0);
        Ui.add(info, Ui.text(this, "丰台校区", 14, 0xffedf0f1, false), 3);
        Ui.weight(identity, info);
        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
        layout.setMarginStart(Ui.dp(this, 18));
        layout.setMarginEnd(Ui.dp(this, 18));
        banner.addView(identity, layout);
        return banner;
    }

    private void editNickname() {
        LinearLayout fields = Ui.card(this, Ui.SURFACE);
        EditText input = Ui.field(fields, View.generateViewId(), "昵称", "输入 1 至 16 个字",
                InputType.TYPE_CLASS_TEXT, 32);
        input.setText(session.displayNameFor(session.active()));
        input.setSelection(input.length());
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("修改昵称").setView(fields)
                .setNegativeButton("取消", null).setPositiveButton("保存", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String nickname = input.getText().toString().trim();
            if (nickname.isEmpty() || nickname.codePointCount(0, nickname.length()) > 16) {
                input.setError("请输入 1 至 16 个字。");
                return;
            }
            session.setNickname(nickname);
            accountButton.setText(nickname);
            accountButton.setContentDescription(getString(R.string.switch_account_description, nickname));
            dialog.dismiss();
            render(false);
        });
    }

    private java.io.File avatarFile(String account) {
        return new java.io.File(getFilesDir(), "avatar_" + account + ".png");
    }

    private void chooseAvatar() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(picker, PICK_AVATAR);
    }

    private void saveAvatar(android.net.Uri uri) {
        String account = session.active();
        if (account == null) return;
        java.io.File path = avatarFile(account);
        new Thread(() -> {
            android.util.AtomicFile file = new android.util.AtomicFile(path);
            java.io.FileOutputStream output = null;
            boolean saved = false;
            try {
                android.graphics.ImageDecoder.Source source = android.graphics.ImageDecoder.createSource(
                        getContentResolver(), uri);
                android.graphics.Bitmap image = android.graphics.ImageDecoder.decodeBitmap(source,
                        (decoder, info, ignored) -> {
                            int edge = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                            decoder.setTargetSampleSize(Math.max(1, (edge + 383) / 384));
                            decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                output = file.startWrite();
                if (!image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) {
                    throw new java.io.IOException("Cannot encode avatar");
                }
                file.finishWrite(output);
                saved = true;
            } catch (java.io.IOException | RuntimeException failure) {
                if (output != null) file.failWrite(output);
            }
            boolean success = saved;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !account.equals(session.active())) return;
                if (success) render(false);
                else message("这张图片暂时无法读取，请换一张试试。");
            });
        }, "avatar-import").start();
    }

    private void chooseProfileTheme(ProfileTheme current) {
        ProfileTheme[] themes = ProfileTheme.values();
        String[] labels = new String[themes.length];
        for (ProfileTheme theme : themes) labels[theme.ordinal()] = theme.label;
        new AlertDialog.Builder(this).setTitle("个人页主题")
                .setSingleChoiceItems(labels, current.ordinal(), (dialog, index) -> {
                    session.setProfileTheme(themes[index].name());
                    dialog.dismiss();
                    render(false);
                }).setNegativeButton("取消", null).show();
    }

    private void showProfileRecords(LinearLayout section, ProfileRecords data, ProfileTheme theme) {
        section.removeAllViews();
        Ui.heading(section, "出行记录");
        LinearLayout metrics = Ui.row(this);
        String[] labels = {"我的路线", "我的发布", "我的申请", "我的笔记", "我的收藏"};
        int[] counts = {data.plans().size(), data.rides().size(), data.applications().size(),
                data.notes().size(), data.favorites().size()};
        for (int i = 0; i < labels.length; i++) {
            if (i == 3) {
                Ui.add(section, metrics, 8);
                metrics = Ui.row(this);
            }
            int selected = i;
            boolean active = i == history;
            LinearLayout tile = Ui.card(this, active ? theme.pale : Ui.SURFACE);
            Ui.pad(tile, 6, 10);
            TextView value = Ui.text(this, Integer.toString(counts[i]), 24, active ? theme.ink : Ui.INK, true);
            value.setGravity(Gravity.CENTER);
            Ui.add(tile, value, 0);
            TextView label = Ui.text(this, labels[i], 13, Ui.MUTED, false);
            label.setGravity(Gravity.CENTER);
            Ui.add(tile, label, 2);
            tile.setContentDescription(labels[i] + "，" + counts[i] + " 条");
            tile.setSelected(active);
            Ui.clickable(tile, view -> {
                history = selected;
                showProfileRecords(section, data, theme);
            });
            LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -2, 1);
            if (i != 0 && i != 3) layout.setMarginStart(Ui.dp(this, 8));
            metrics.addView(tile, layout);
        }
        Ui.add(section, metrics, 8);
        LinearLayout result = Ui.column(this);
        Ui.block(section, result);
        Ui.heading(result, labels[history]);
        switch (history) {
            case 0 -> {
                result.setId(R.id.plan_list);
                if (data.plans().isEmpty()) {
                    profileEmpty(result, "还没有保存的路线", "选一条路线保存，出发前可以随时回来看。",
                            "去规划路线", view -> select(ROUTES));
                } else {
                    LinearLayout plans = Ui.column(this);
                    Ui.add(result, plans, 0);
                    showPlans(plans, data.plans());
                }
            }
            case MY_PUBLISHED -> {
                result.setId(R.id.my_published_list);
                if (data.rides().isEmpty()) {
                    profileEmpty(result, "还没有发布", "有想一起走的行程，可以发给同学看。",
                            "发布拼车", view -> {
                                select(RIDES);
                                startActivityForResult(new Intent(this, PublishRideActivity.class), PUBLISH_RIDE);
                            });
                }
                for (Ride ride : data.rides()) {
                    addOwnedRide(result, ride, data.pendingByRide().getOrDefault(ride.id(), 0));
                }
            }
            case 2 -> {
                result.setId(R.id.application_list);
                if (data.applications().isEmpty()) {
                    profileEmpty(result, "还没有申请", "看到合适的行程，可以申请加入。",
                            "去找拼车", view -> select(RIDES));
                }
                for (AppliedRide applied : data.applications()) addAppliedRide(result, applied);
            }
            case 3 -> showProfileNotes(result, data.notes(), "还没有发布笔记");
            case 4 -> showProfileNotes(result, data.favorites(), "还没有收藏笔记");
            default -> throw new IllegalStateException("Unknown history " + history);
        }
    }

    private void showProfileNotes(LinearLayout result, List<PlaceNote> notes, String emptyTitle) {
        if (notes.isEmpty()) Ui.empty(result, emptyTitle, "在「地点笔记」中发布或收藏后可在这里查看。");
        for (PlaceNote note : notes) {
            LinearLayout card = Cards.listCard(this, note.title(), note.category().label(), false);
            Ui.caption(card, note.placeName());
            Ui.caption(card, TripTime.display(note.createdAt()));
            Ui.clickable(card, view -> startActivity(PhaseTwoNavigation.note(this, note.id())));
            Ui.block(result, card);
        }
    }

    private void profileEmpty(LinearLayout result, String title, String description, String action,
                              View.OnClickListener click) {
        LinearLayout panel = Ui.card(this, Ui.SURFACE);
        Ui.heading(panel, title);
        Ui.caption(panel, description);
        Ui.add(panel, Ui.button(this, action, true, click), 12);
        Ui.block(result, panel);
    }

    private void showPlans(LinearLayout result, List<Plan> plans) {
        result.removeAllViews();
        if (plans.isEmpty()) Ui.empty(result, "还没有计划", "在路线对比页选一条路线并保存。");
        for (Plan plan : plans) {
            Catalog.Route route = Catalog.route(plan.routeId());
            LinearLayout card = Cards.listCard(this, Catalog.ridePlace(plan.placeId()).name(),
                    plan.rideId() == 0 ? "已保存" : "已发布", true);
            Ui.caption(card, "出发地  " + Catalog.ridePlace(route.originId()).name());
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

    private void addOwnedRide(LinearLayout result, Ride ride, int pending) {
        LinearLayout card = Cards.ride(this, ride, ride.label(System.currentTimeMillis()));
        if (pending > 0) {
            Ui.add(card, Ui.text(this, pending + " 条申请待确认", 14, Ui.GREEN, true), 8);
        }
        Ui.clickable(card, view -> openDetail(DetailActivity.RIDE, ride.id()));
        if (ride.canCancel(System.currentTimeMillis())) {
            Button cancel = Ui.button(this, "取消拼车", false, null);
            cancel.setId(R.id.cancel_ride_action);
            cancel.setContentDescription("取消前往" + Catalog.ridePlace(ride.placeId()).name() + "的拼车");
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
            withdraw.setContentDescription("撤回前往" + Catalog.ridePlace(ride.placeId()).name() + "的待确认申请");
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
