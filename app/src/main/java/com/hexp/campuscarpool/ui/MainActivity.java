package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.Intent;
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
import com.hexp.campuscarpool.domain.CampusMap;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.CommunityRecords.PlaceNote;
import com.hexp.campuscarpool.domain.CommunityService;
import com.hexp.campuscarpool.domain.Fare;
import com.hexp.campuscarpool.domain.RideRouteLink;
import com.hexp.campuscarpool.domain.RideSearch.Criteria;
import com.hexp.campuscarpool.domain.RideSearch.Match;
import com.hexp.campuscarpool.domain.RoutePlanning;
import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.ApplicationUpdate;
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
    private FrameLayout actions;
    private EditText noteSearch;
    private boolean focusRecord;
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
    private String previewRouteId;
    private long noteId;
    private PlaceNotesPage notePage;
    private boolean placeCatalogOpen;
    private boolean resumed;
    private int updateTicket;
    private List<ApplicationUpdate> sharedUpdates = Collections.emptyList();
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
        content = findViewById(R.id.inbox_rows);
        scroll = findViewById(R.id.main_scroll);
        actions = findViewById(R.id.inbox_actions);
        Ui.lift(actions, 4);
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
        } else {
            int ticket = ++updateTicket;
            query(CarpoolService::applicationUpdates, updates -> {
                if (resumed && ticket == updateTicket) showUpdates(updates);
            }, error -> {});
            if (!pendingPromptShown) {
                query(CarpoolService::pendingApplicationsForMyRides, this::showPendingApplications, error -> {});
            }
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
        query(service -> new SharedRideUpdates(service.pendingApplicationsForMyRides(),
                service.applicationUpdates()), updates -> {
            if (resumed) {
                showPendingApplications(updates.pending());
                if (!updates.updates().equals(sharedUpdates)) {
                    sharedUpdates = updates.updates();
                    showUpdates(sharedUpdates);
                }
            }
            finishPendingPoll();
        }, error -> finishPendingPoll());
    }

    private record SharedRideUpdates(Map<Long, Integer> pending, List<ApplicationUpdate> updates) {}

    private void finishPendingPoll() {
        pendingQueryRunning = false;
        if (resumed) pendingHandler.postDelayed(pendingPoll, 3000);
    }

    private void showUpdates(List<ApplicationUpdate> updates) {
        LinearLayout banner = findViewById(R.id.ride_updates);
        banner.removeAllViews();
        banner.setVisibility(View.GONE);
        var seen = getSharedPreferences("ride_updates_" + session.active(), MODE_PRIVATE);
        List<ApplicationUpdate> unread = new ArrayList<>();
        for (ApplicationUpdate update : updates) {
            if (!seen.getBoolean(updateKey(update), false)) unread.add(update);
        }
        if (unread.isEmpty()) return;
        ApplicationUpdate first = unread.get(0);
        boolean single = unread.size() == 1;
        String title = single ? updateTitle(first) : unread.size() + " 条拼车动态";
        String hint = single ? Catalog.ridePlace(first.placeId()).name() + " · 查看详情" : "查看全部";
        Button open = Inbox.action(this, title + "\n" + hint, R.drawable.ic_inbox_ticket, v -> {
            if (single) {
                readUpdate(first, unread);
                return;
            }
            String[] rows = new String[unread.size()];
            for (int i = 0; i < rows.length; i++) {
                ApplicationUpdate item = unread.get(i);
                rows[i] = updateTitle(item) + "\n" + Catalog.ridePlace(item.placeId()).name()
                        + " · " + TripTime.display(item.departureAt());
            }
            new AlertDialog.Builder(this).setTitle("拼车动态")
                    .setItems(rows, (dialog, which) -> readUpdate(unread.get(which), unread))
                    .setNegativeButton("返回", null).show();
        });
        open.setTextSize(14);
        open.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        open.setMaxLines(2);
        open.setEllipsize(android.text.TextUtils.TruncateAt.END);
        open.setTextColor(Ui.ON_CONTAINER);
        banner.setBackground(Ui.shape(this, Ui.TINT, 18, 0));
        Ui.weight(banner, open);
        Ui.fit(banner, Inbox.action(this, single ? "知道了" : "全部已读", 0, v -> {
            var editor = seen.edit();
            for (ApplicationUpdate update : unread) editor.putBoolean(updateKey(update), true);
            editor.apply();
            banner.setVisibility(View.GONE);
        }));
        banner.setVisibility(View.VISIBLE);
    }

    private static String updateTitle(ApplicationUpdate update) {
        if (update.cancelled()) return "行程已取消";
        return switch (update.application().status()) {
            case CONFIRMED -> "申请已确认";
            case NOT_SELECTED -> "名额已满，未入选";
            case WITHDRAWN -> "有同学撤回了申请";
            case PENDING -> "申请待确认";
        };
    }

    private static String updateKey(ApplicationUpdate update) {
        Application app = update.application();
        return app.id() + ":" + app.createdAt() + ":" + (update.cancelled() ? "CANCELLED" : app.status().name());
    }

    private void readUpdate(ApplicationUpdate update, List<ApplicationUpdate> unread) {
        getSharedPreferences("ride_updates_" + session.active(), MODE_PRIVATE)
                .edit().putBoolean(updateKey(update), true).apply();
        showUpdates(unread);
        openDetail(DetailActivity.RIDE, update.application().rideId());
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
                        openRecord(MY_PUBLISHED);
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
        header.removeAllViews();
        noteSearch = null;
        int touch = Ui.dp(this, 48);
        android.widget.ImageButton menu = new android.widget.ImageButton(this);
        menu.setContentDescription("打开导航菜单");
        menu.setImageResource(R.drawable.ic_inbox_menu);
        menu.setBackground(Ui.surface(this, 0, 24, 0));
        menu.setOnClickListener(v -> showMenu());
        header.addView(menu, new LinearLayout.LayoutParams(touch, touch));
        if (tab == PLACES && noteId == 0 && !placeCatalogOpen) {
            noteSearch = Ui.searchField(this, R.id.note_search, "搜索地点笔记", 80);
            Ui.weight(header, noteSearch);
        } else if (tab == RIDES || tab == ROUTES) {
            boolean rides = tab == RIDES;
            LinearLayout find = Ui.row(this);
            find.setMinimumHeight(Ui.dp(this, 56));
            find.setBackground(Ui.surface(this, Ui.WHITE, 50, 0));
            Ui.pad(find, 16, 4);
            String label = rides ? "查找同行" : "选择目的地";
            Ui.weight(find, Ui.text(this, label, 15, Ui.MUTED, false));
            TextView tool = Ui.text(this, rides ? (filtersOpen ? "收起筛选" : "筛选") : "",
                    13, Ui.ON_CONTAINER, true);
            if (!filtersOpen || !rides) {
                tool.setCompoundDrawablesRelative(Inbox.glyph(this, rides ? R.drawable.ic_md_tune
                        : R.drawable.ic_md_search, Ui.MUTED, 20), null, null, null);
                tool.setCompoundDrawablePadding(Ui.dp(this, 6));
            }
            Ui.fit(find, tool);
            find.setFocusable(true);
            find.setOnClickListener(v -> {
                if (rides) {
                    filtersOpen = !filtersOpen;
                    render(true);
                } else chooseRoutePlace("目的地", false);
            });
            Ui.weight(header, find);
        } else {
            TextView title = Ui.text(this, tab == MINE ? "我的" : placeCatalogOpen ? "地点收藏" : "笔记详情",
                    22, Ui.INK, false);
            title.setGravity(Gravity.CENTER);
            title.setAccessibilityHeading(true);
            title.setMinHeight(Ui.dp(this, 56));
            Ui.weight(header, title);
        }
        FrameLayout account = new FrameLayout(this);
        account.setId(R.id.account_action);
        String user = session.active();
        String label = session.displayNameFor(user);
        android.graphics.Bitmap avatar = android.graphics.BitmapFactory.decodeFile(avatarFile(user).getPath());
        View badge;
        if (avatar == null) badge = Inbox.avatar(this, user, label);
        else {
            ImageView picture = new ImageView(this);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImageBitmap(avatar);
            picture.setBackground(Ui.shape(this, Ui.BAR, 24, 0));
            picture.setClipToOutline(true);
            badge = picture;
        }
        int size = Ui.dp(this, 34);
        account.addView(badge, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        // Expose the full nickname even when the avatar shows only one initial.
        account.setContentDescription(getString(R.string.switch_account_description, label));
        account.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setText(label);
                info.setClassName(Button.class.getName());
            }
        });
        Ui.clickable(account, v -> showAccountSwitch());
        header.addView(account, new LinearLayout.LayoutParams(touch, touch));
    }

    private void showMenu() {
        Ui.hideKeyboard(this);
        String[] items = {"拼车", "路线规划", "地点笔记", "我的", "我的发布", "我的申请", "切换账号"};
        int[] icons = {R.drawable.ic_rides, R.drawable.ic_routes, R.drawable.ic_places,
                R.drawable.ic_account, R.drawable.ic_inbox_send, R.drawable.ic_inbox_ticket,
                R.drawable.ic_inbox_logout};
        android.app.Dialog drawer = new android.app.Dialog(this);
        drawer.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel = Ui.column(this);
        Ui.pad(panel, 12, 16);
        TextView brand = Ui.text(this, "校园拼车", 22, Ui.INK, false);
        Ui.leading(brand, R.drawable.ic_campus_car, 30);
        Ui.pad(brand, 10, 12);
        Ui.add(panel, brand, 0);
        Ui.space(panel, 10);
        for (int i = 0; i < items.length; i++) {
            if (i == 4 || i == 6) {
                View divider = new View(this);
                divider.setBackgroundColor(Ui.OUTLINE);
                Ui.space(panel, 8);
                panel.addView(divider, new LinearLayout.LayoutParams(-1, Ui.dp(this, 1)));
                Ui.space(panel, 8);
            }
            int index = i;
            Button entry = Inbox.shortcut(this, items[i], icons[i],
                    i == tab ? Ui.ON_CONTAINER : Ui.MUTED, v -> {
                        drawer.dismiss();
                        if (index < 4) select(index);
                        else if (index == 6) showAccountSwitch();
                        else openRecord(index - 3);
                    });
            entry.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            Ui.pad(entry, 16, 8);
            entry.setCompoundDrawablePadding(Ui.dp(this, 18));
            if (i == tab) {
                entry.setSelected(true);
                entry.setBackground(Ui.surface(this, Ui.SECONDARY_CONTAINER, 40, 0));
            }
            Ui.add(panel, entry, 0);
        }
        ScrollView list = new ScrollView(this);
        list.addView(panel);
        drawer.setContentView(list);
        drawer.setCanceledOnTouchOutside(true);
        android.view.Window window = drawer.getWindow();
        window.setBackgroundDrawable(Ui.shape(this, Ui.PAPER, 22, 0));
        window.setGravity(Gravity.START);
        drawer.show();
        int width = Math.min(Ui.dp(this, 340), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 52));
        window.setLayout(width, android.view.WindowManager.LayoutParams.MATCH_PARENT);
    }

    private void openRecord(int index) {
        history = index;
        focusRecord = true;
        select(MINE);
    }

    private void compose(String title, int icon, View.OnClickListener click) {
        Button button = Inbox.compose(this, title, icon, click);
        actions.addView(button);
        actions.setBackground(Ui.shape(this, 0xffc2e7ff, 17, 0));
        // The action owns a measured slot instead of obscuring a row in the scroll view.
        actions.setVisibility(View.VISIBLE);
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
        bar.setBackgroundColor(Ui.BAR);
        String[] names = {"拼车", "路线规划", "地点笔记", "我的"};
        int[] ids = {R.id.nav_rides, R.id.nav_routes, R.id.nav_places, R.id.nav_account};
        int[] icons = {R.drawable.ic_rides, R.drawable.ic_routes, R.drawable.ic_places, R.drawable.ic_account};
        for (int index = 0; index < names.length; index++) {
            int target = index;
            Button button = Ui.navItem(this, names[index], icons[index], view -> select(target));
            button.setId(ids[index]);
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
            navigation[i].setSelected(i == tab);
        }
        setupHeader();
        actions.removeAllViews();
        actions.setBackground(null);
        actions.setVisibility(View.GONE);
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

    private record RideFeed(List<Match> matches, Map<Long, Application> applications) {}

    private void rides(int ticket) {
        if (!filtersOpen) compose("发布拼车", R.drawable.ic_inbox_compose, view ->
                startActivityForResult(new Intent(this, PublishRideActivity.class), PUBLISH_RIDE));
        if (!filtersOpen || sharedDemo()) {
            LinearLayout feedHeader = Ui.row(this);
            Ui.weight(feedHeader, Inbox.label(this, "同学行程"));
            if (sharedDemo()) Ui.fit(feedHeader, Inbox.action(this, "刷新", 0, view -> render(false)));
            Ui.add(content, feedHeader, 4);
        }

        List<String> activeFilters = new ArrayList<>();
        if (origin != null) activeFilters.add("从" + Catalog.ridePlace(origin).name() + "出发");
        if (destination != null) activeFilters.add("去" + Catalog.ridePlace(destination).name());
        if (date != null) activeFilters.add(Ui.dateLabel(date));
        if (earliest != null) activeFilters.add(earliest + "–" + latest);
        if (seats > 1) activeFilters.add("至少 " + seats + " 个空位");
        if (filtersOpen) {
            Ui.add(content, rideFilters(), 6);
            compose("查看行程", R.drawable.ic_md_search, v -> {
                filtersOpen = false;
                render(true);
            });
        }
        else if (!activeFilters.isEmpty()) Ui.caption(content, "筛选条件  " + String.join(" · ", activeFilters));

        if (activeFilters.isEmpty() && !filtersOpen) {
            LinearLayout shortcuts = Inbox.group(content, 4);
            if (getResources().getConfiguration().screenHeightDp < 610) {
                shortcuts.setOrientation(LinearLayout.HORIZONTAL);
                Ui.weight(shortcuts, Inbox.shortcut(this, "我的发布", R.drawable.ic_inbox_send,
                        Inbox.TEAL, v -> openRecord(MY_PUBLISHED)));
                Ui.weight(shortcuts, Inbox.shortcut(this, "我的申请", R.drawable.ic_inbox_ticket,
                        Inbox.AMBER, v -> openRecord(2)));
            } else {
                Inbox.item(shortcuts, R.drawable.ic_inbox_send, Inbox.TEAL, "我的发布", "管理行程和收到的申请",
                        null, v -> openRecord(MY_PUBLISHED));
                Inbox.line(shortcuts);
                Inbox.item(shortcuts, R.drawable.ic_inbox_ticket, Inbox.AMBER, "我的申请", "查看同行确认状态",
                        null, v -> openRecord(2));
            }
        }
        LinearLayout result = Ui.column(this);
        result.setId(R.id.ride_list);
        Ui.add(content, result, 4);
        Ui.caption(result, "正在读取拼车…");
        Criteria criteria = new Criteria(origin, destination, date, earliest, latest, seats);
        query(service -> {
            List<Match> matches = service.searchMatchingRides(criteria);
            Map<Long, Application> applications = new java.util.HashMap<>();
            for (AppliedRide applied : service.listMyApplications()) {
                applications.put(applied.ride().id(), applied.application());
            }
            return new RideFeed(matches, applications);
        }, feed -> {
            if (ticket != revision) return;
            result.removeAllViews();
            showRideFeed(result, feed, !activeFilters.isEmpty());
        }, error -> showError(result, ticket, error));
    }

    private void showRideFeed(LinearLayout result, RideFeed feed, boolean filtered) {
        List<Ride> mine = new ArrayList<>();
        boolean hasPeers = false;
        LinearLayout inbox = null;
        String account = session.active();
        long now = System.currentTimeMillis();
        for (Match match : feed.matches()) {
            Ride ride = match.ride();
            if (ride.ownerId().equals(account)) {
                mine.add(ride);
            } else {
                hasPeers = true;
                if (inbox == null) inbox = Inbox.group(result, 4);
                else Inbox.line(inbox);
                Application application = feed.applications().get(ride.id());
                String state = application == null ? ride.label(now) : ride.applicationLabel(application);
                Inbox.trip(inbox, match, state, application == null, session,
                        view -> openDetail(DetailActivity.RIDE, ride.id()));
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

    private LinearLayout rideFilters() {
        LinearLayout filters = Ui.card(this, Ui.SURFACE);
        LinearLayout header = Ui.row(this);
        TextView title = Ui.text(this, "筛选拼车", Ui.SECTION, Ui.INK, true);
        title.setAccessibilityHeading(true);
        Ui.weight(header, title);
        if (origin != null || destination != null || date != null || seats > 1) {
            Button reset = Inbox.action(this, "清除筛选", 0, view -> {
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
        Forms.rule(filters);
        Ui.add(filters, tripPlaceFilter(false), 0);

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
        Forms.selector(time, R.drawable.ic_md_clock, false);
        time.setId(R.id.time_filter);
        time.setContentDescription("出发时段 " + timeLabel);
        Ui.add(filters, time, 8);

        Button seatsButton = Ui.button(this, seats == 1 ? "仅看有空位" : "至少 " + seats + " 个空位",
                false, view -> chooseSeats());
        Forms.rule(filters);
        Forms.selector(seatsButton, R.drawable.ic_form_people, false);
        seatsButton.setId(R.id.seats_filter);
        Ui.add(filters, seatsButton, 6);
        return filters;
    }

    private Button tripPlaceFilter(boolean choosingOrigin) {
        String label = choosingOrigin ? "出发地" : "目的地";
        String id = choosingOrigin ? origin : destination;
        String name = id == null ? "全部" + label : Catalog.ridePlace(id).name();
        Button button = Ui.button(this, name, false, view -> chooseTripPlace(choosingOrigin));
        Forms.selector(button, choosingOrigin ? R.drawable.ic_md_origin : R.drawable.ic_md_pin, false);
        button.setId(choosingOrigin ? R.id.origin_filter : R.id.place_filter);
        button.setContentDescription(label + " " + name);
        button.setSelected(id != null);
        return button;
    }

    private Button addDateOption(LinearLayout row, String label, boolean selected, View.OnClickListener click) {
        Button button = Ui.button(this, label, false, click);
        button.setTextSize(14);
        button.setBackground(Ui.surface(this, selected ? Ui.SECONDARY_CONTAINER : Ui.PAPER, 12, 0));
        button.setTextColor(selected ? Ui.ON_CONTAINER : Ui.INK);
        button.setSelected(selected);
        Ui.pad(button, 2, 8);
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
        Ui.choose(this, "选择" + label, labels, selected, index -> {
                    String chosen = index == 0 ? null : places.get(index - 1).id();
                    if (choosingOrigin) origin = chosen;
                    else destination = chosen;
                    render(false);
                });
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
        Ui.choose(this, "所需空位", labels, seats - 1, index -> {
                    seats = index + 1;
                    render(false);
                });
    }

    private void routes() {
        Ui.add(content, Inbox.label(this, "路线规划"), 4);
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
            previewRouteId = null;
            render(false);
        }));

        String mapOriginId = routeOrigin.placeId();
        String mapDestId = routeDestination.placeId();
        List<Catalog.Route> queriedRoutes = (routeQueried && mapOriginId != null && mapDestId != null
                && !mapOriginId.equals(mapDestId))
                ? Catalog.getRoutes(mapOriginId, mapDestId)
                : Collections.emptyList();
        Catalog.Route activeMapRoute = null;
        if (!queriedRoutes.isEmpty()) {
            for (Catalog.Route r : queriedRoutes) {
                if (r.id().equals(previewRouteId)) {
                    activeMapRoute = r;
                    break;
                }
            }
            if (activeMapRoute == null) activeMapRoute = queriedRoutes.get(0);
        }
        List<CampusMap.MapLeg> mapLegs = activeMapRoute != null
                ? CampusMap.routeLegs(activeMapRoute)
                : (mapOriginId != null && mapDestId != null && !mapOriginId.equals(mapDestId)
                        ? CampusMap.directRideLegs(mapOriginId, mapDestId)
                        : Collections.emptyList());

        CampusMapView routeMap = new CampusMapView(this);
        if (!mapLegs.isEmpty()) routeMap.showRoute(mapOriginId, mapDestId, mapLegs, true);
        else routeMap.showAllPlaces(mapOriginId, mapDestId);
        routeMap.setOnPlaceSelectedListener(pin -> showMapPinPicker(pin));
        String mapHint = activeMapRoute != null
                ? "当前高亮：" + activeMapRoute.name() + "（点下方方案可切换高亮）"
                : "点击地图上的地标可直接设为出发地或目的地";
        String dialogTitle = activeMapRoute != null ? activeMapRoute.name() + " · 路线地图" : "丰台校区出行地图";
        Catalog.Route finalMapRoute = activeMapRoute;
        Ui.block(content, MapDialogs.createRouteMapCard(
                this, "出行地图", mapHint, routeMap, 215,
                () -> MapDialogs.showRouteDialog(this, dialogTitle, mapOriginId, mapDestId, mapLegs, null, null),
                CampusMap.coordinateOf(mapDestId),
                mapDestId == null ? null : Catalog.ridePlace(mapDestId).name()));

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
        List<Catalog.Route> routes = queriedRoutes;
        if (routes.isEmpty()) {
            Ui.empty(content, "暂无参考方案", "可查询丰台校区与热门目的地之间的往返路线。");
            return;
        }
        Ui.add(content, Inbox.label(this, "出行方案"), 12);
        LinearLayout options = Inbox.group(content, 4);
        for (Catalog.Route route : routes) {
            if (options.getChildCount() > 0) Inbox.line(options);
            RideRouteLink link = route.carpoolLink();
            LinearLayout card = Ui.column(this);
            Ui.pad(card, 0, 8);
            boolean shownOnMap = finalMapRoute != null && route.id().equals(finalMapRoute.id());
            LinearLayout title = Inbox.item(card, link == null ? R.drawable.ic_inbox_bus : R.drawable.ic_inbox_rail,
                    link == null ? Inbox.TEAL : Ui.PRIMARY,
                    shownOnMap ? route.name() + " · 地图已高亮" : route.name(),
                    null, route.minutes() + " 分钟", view -> {
                        previewRouteId = route.id();
                        render(false);
                    });
            title.setMinimumHeight(Ui.dp(this, 40));
            LinearLayout legs = Ui.column(this);
            legs.setPaddingRelative(Ui.dp(this, 64), 0, Ui.dp(this, 16), Ui.dp(this, 8));
            for (Catalog.Segment segment : route.segments()) {
                String label = segment.mode() + " " + segment.minutes() + " 分钟";
                TextView leg = Ui.text(this, label, 14, Ui.MUTED, false);
                String combined = label + " · " + segment.description();
                int width = Ui.dp(this, getResources().getConfiguration().screenWidthDp - 100);
                boolean fits = leg.getPaint().measureText(combined) <= width;
                if (fits) leg.setText(combined);
                else leg.setTextColor(Ui.ON_CONTAINER);
                Ui.add(legs, leg, 6);
                if (!fits) Ui.caption(legs, segment.description());
            }
            if (link != null) {
                Button carpool = Inbox.action(this, "去拼车", 0, view -> startActivity(
                        PhaseTwoNavigation.rideSearch(this, link.originId(), link.placeId())));
                carpool.setCompoundDrawablesRelative(null, null,
                        Inbox.glyph(this, R.drawable.ic_md_arrow, Ui.PRIMARY, 18), null);
                carpool.setCompoundDrawablePadding(Ui.dp(this, 8));
                LinearLayout tools = Ui.row(this);
                tools.setGravity(Gravity.END);
                Ui.fit(tools, carpool);
                Ui.add(legs, tools, 4);
            }
            Ui.add(card, legs, 0);
            Ui.add(options, card, 0);
        }
        compose("比较与保存路线", R.drawable.ic_inbox_map,
                view -> startActivity(DetailActivity.routeComparison(this, originId, destinationId)));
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

    private void showMapPinPicker(CampusMap.MapPin pin) {
        Catalog.Place place = Catalog.ridePlace(pin.id());
        String[] choices = {"设为目的地", "设为出发地"};
        new AlertDialog.Builder(this)
                .setTitle(place.name() + "（" + place.area() + "）")
                .setItems(choices, (dialog, which) -> setRouteEndpoint(place, which == 1))
                .setNegativeButton("取消", null)
                .show();
    }

    private void setRouteEndpoint(Catalog.Place place, boolean isOrigin) {
        RoutePlanning.Endpoint endpoint = RoutePlanning.resolve(place.id(), null, null);
        if (isOrigin) routeOrigin = endpoint;
        else routeDestination = endpoint;
        routeQueried = false;
        previewRouteId = null;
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
        if (noteId == 0) compose("发布图文笔记", R.drawable.ic_inbox_compose,
                view -> startActivity(new Intent(this, PlaceNoteEditorActivity.class)));
        notePage.show(content, noteId, noteSearch, () -> ticket == revision, () -> select(PLACES));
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
        Ui.pageTitle(content, "地点收藏");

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
        SKY("晴空蓝", Ui.TINT, Ui.ON_CONTAINER),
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
        ProfileTheme theme = ProfileTheme.SKY;
        for (ProfileTheme option : ProfileTheme.values()) {
            if (option.name().equals(session.profileTheme())) theme = option;
        }
        LinearLayout profile = Inbox.group(content, 6);
        profile.setBackground(Ui.shape(this, theme == ProfileTheme.SKY ? Ui.WHITE : theme.pale, 26, 0));
        Ui.pad(profile, 12, 14);
        Ui.add(profile, profileBanner(theme), 0);
        if (managementNotice != null) {
            TextView notice = Ui.text(this, managementNotice, 14,
                    managementNoticeError ? Ui.ERROR : Ui.PRIMARY, false);
            notice.setId(R.id.management_notice);
            notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            Ui.block(content, notice);
        }
        ProfileTheme current = theme;
        LinearLayout edit = Ui.row(this);
        edit.setGravity(Gravity.CENTER);
        Ui.fit(edit, Inbox.action(this, "更换头像", 0, view -> chooseAvatar()));
        Ui.fit(edit, Inbox.action(this, "修改昵称", 0, view -> editNickname()));
        Ui.add(profile, edit, 4);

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

        Ui.add(content, Inbox.label(this, "偏好设置"), 12);
        LinearLayout settings = Inbox.group(content, 4);
        Inbox.item(settings, R.drawable.ic_inbox_bookmark, Inbox.AMBER, "收藏地点", null,
                Integer.toString(session.favoritePlaces().size()), view -> openPlaceCatalog(true));
        Inbox.item(settings, R.drawable.ic_inbox_palette, Inbox.VIOLET, "更换主题", null,
                current.label, view -> chooseProfileTheme(current));
        Inbox.item(settings, R.drawable.ic_inbox_logout, Ui.MUTED, "退出登录", null, null, view -> showAccountSwitch());
    }

    private FrameLayout profileBanner(ProfileTheme theme) {
        FrameLayout banner = new FrameLayout(this);
        Ui.pad(banner, 0, 6);
        LinearLayout identity = Ui.row(this);
        TextView avatar = Ui.text(this, "demo_a".equals(session.active()) ? "A" : "B", 26, Ui.WHITE, false);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.shape(this, theme.ink, 28, 0));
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
        TextView name = Ui.text(this, session.displayNameFor(session.active()), Ui.HERO, theme.ink, false);
        name.setAccessibilityHeading(true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.add(info, name, 0);
        Ui.add(info, Ui.text(this, "丰台校区", 14, Ui.MUTED, false), 3);
        Ui.weight(identity, info);
        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
        layout.setMarginStart(Ui.dp(this, 4));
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
        Ui.add(section, Inbox.label(this, "出行记录"), 0);
        LinearLayout metrics = Inbox.group(section, 4);
        int[] icons = {R.drawable.ic_inbox_map, R.drawable.ic_inbox_send, R.drawable.ic_inbox_ticket,
                R.drawable.ic_inbox_journal, R.drawable.ic_inbox_bookmark};
        String[] labels = {"我的路线", "我的发布", "我的申请", "我的笔记", "我的收藏"};
        int[] counts = {data.plans().size(), data.rides().size(), data.applications().size(),
                data.notes().size(), data.favorites().size()};
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            boolean active = history == i;
            LinearLayout row = Inbox.item(metrics, icons[i], active ? theme.ink : Ui.MUTED,
                    labels[i], null, Integer.toString(counts[i]), v -> {
                        history = index;
                        focusRecord = true;
                        showProfileRecords(section, data, theme);
                    });
            row.setSelected(active);
            row.setContentDescription(labels[i] + "，" + counts[i] + " 条");
            if (active) row.setBackgroundColor(theme == ProfileTheme.SKY ? Ui.SECONDARY_CONTAINER : theme.pale);
        }
        LinearLayout result = Ui.column(this);
        Ui.add(section, result, 10);
        Ui.add(result, Inbox.label(this, labels[history]), 0);
        if (focusRecord) {
            focusRecord = false;
            result.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                      int oldL, int oldT, int oldR, int oldB) {
                    v.removeOnLayoutChangeListener(this);
                    if (tab == MINE) scroll.smoothScrollTo(0, section.getTop() + t);
                }
            });
        }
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
        Ui.fit(panel, Inbox.action(this, action, 0, click));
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
            Ui.add(card, Ui.text(this, pending + " 条申请待确认", 14, Ui.PRIMARY, true), 8);
        }
        Ui.clickable(card, view -> openDetail(DetailActivity.RIDE, ride.id()));
        if (ride.canCancel(System.currentTimeMillis())) {
            Button cancel = Ui.button(this, "取消拼车", false, null);
            Ui.destructive(cancel);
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
            Ui.destructive(withdraw);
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
