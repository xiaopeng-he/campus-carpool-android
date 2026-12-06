package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.Fare;
import com.hexp.campuscarpool.domain.TripRecords.AppliedRide;
import com.hexp.campuscarpool.domain.TripRecords.Plan;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripTime;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class MainActivity extends BaseActivity {
    private static final int RIDES = 0;
    private static final int PLACES = 1;
    private static final int MINE = 2;
    private static final int PUBLISH_RIDE = 1;
    private static final int PICK_AVATAR = 2;
    private final Button[] navigation = new Button[3];
    private LinearLayout content;
    private Button accountButton;
    private ScrollView scroll;
    private int tab = RIDES;
    private int revision;
    private int history = 0;
    private String destination;
    private LocalDate date;
    private boolean seatsOnly;
    private boolean filtersOpen;
    private boolean favoritesOnly;
    private String keyword = "";
    private String category;

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        if (previous != null) {
            tab = previous.getInt("tab");
            history = previous.getInt("history");
            destination = previous.getString("destination");
            String savedDate = previous.getString("date");
            date = savedDate == null ? null : LocalDate.parse(savedDate);
            seatsOnly = previous.getBoolean("seatsOnly");
            filtersOpen = previous.getBoolean("filtersOpen");
            keyword = previous.getString("keyword", "");
            category = previous.getString("category");
            favoritesOnly = previous.getBoolean("favoritesOnly");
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

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_AVATAR && resultCode == RESULT_OK && data != null && data.getData() != null) {
            saveAvatar(data.getData());
        }
        if (requestCode == PUBLISH_RIDE && resultCode == RESULT_OK) {
            destination = null;
            date = null;
            seatsOnly = false;
            filtersOpen = false;
            scroll.scrollTo(0, 0);
            Toast.makeText(this, "拼车已发布", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
        state.putInt("history", history);
        state.putString("destination", destination);
        state.putString("date", date == null ? null : date.toString());
        state.putBoolean("seatsOnly", seatsOnly);
        state.putBoolean("filtersOpen", filtersOpen);
        state.putString("keyword", keyword);
        state.putString("category", category);
        state.putBoolean("favoritesOnly", favoritesOnly);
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
        findViewById(R.id.main_root).setBackgroundColor(Ui.PAPER);
        switch (tab) {
            case RIDES -> rides(ticket);
            case PLACES -> places();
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
        Ui.fit(feedHeader, Ui.button(this, filtersOpen ? "收起筛选" : "筛选", false, view -> {
            filtersOpen = !filtersOpen;
            render(false);
        }));
        Ui.block(content, feedHeader);

        List<String> activeFilters = new ArrayList<>(3);
        if (destination != null) activeFilters.add(Catalog.ridePlace(destination).name());
        if (date != null) activeFilters.add(Ui.dateLabel(date));
        if (seatsOnly) activeFilters.add("有空位");
        if (filtersOpen) Ui.add(content, rideFilters(), 6);
        else if (!activeFilters.isEmpty()) Ui.caption(content, "筛选条件  " + String.join(" · ", activeFilters));

        LinearLayout result = Ui.column(this);
        result.setId(R.id.ride_list);
        Ui.add(content, result, 4);
        Ui.caption(result, "正在读取拼车…");
        String selectedPlace = destination;
        LocalDate selectedDate = date;
        boolean availableOnly = seatsOnly;
        query(service -> {
            if (activeFilters.isEmpty()) service.ensurePracticeRide();
            return service.searchRides(selectedPlace, selectedDate);
        }, list -> {
            if (ticket != revision) return;
            result.removeAllViews();
            showRideFeed(result, list, availableOnly, !activeFilters.isEmpty());
        }, error -> showError(result, ticket, error));
    }

    private void showRideFeed(LinearLayout result, List<Ride> rides, boolean availableOnly, boolean filtered) {
        List<Ride> mine = new ArrayList<>();
        boolean hasPeers = false;
        String account = session.active();
        long now = System.currentTimeMillis();
        for (Ride ride : rides) {
            if (availableOnly && ride.remaining() == 0) continue;
            if (ride.ownerId().equals(account)) {
                mine.add(ride);
            } else {
                hasPeers = true;
                LinearLayout card = Cards.ride(this, ride, ride.label(now));
                View.OnClickListener details = view -> openDetail(DetailActivity.RIDE, ride.id());
                Ui.clickable(card, details);
                String action = ride.remaining() > 0 ? "查看与申请" : "查看详情";
                Ui.add(card, Ui.button(this, action, false, details), 10);
                Ui.block(result, card);
            }
        }

        if (!hasPeers) {
            if (filtered) {
                Ui.empty(result, "暂无符合条件的同学行程", "可以调整目的地、日期或空位条件。");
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
        if (destination != null || date != null || seatsOnly) {
            Button reset = Ui.button(this, "清除筛选", false, view -> {
                destination = null;
                date = null;
                seatsOnly = false;
                render(false);
            });
            reset.setTextSize(13);
            Ui.fit(header, reset);
        }
        Ui.add(filters, header, 0);

        TextView placeLabel = Ui.text(this, "目的地", 14, Ui.INK, true);
        placeLabel.setLabelFor(R.id.place_filter);
        Ui.add(filters, placeLabel, 12);
        String placeName = destination == null ? "全部目的地" : Catalog.ridePlace(destination).name();
        Button place = Ui.button(this, placeName, false, view -> chooseDestination());
        place.setId(R.id.place_filter);
        if (destination != null) place.setBackgroundTintList(ColorStateList.valueOf(Ui.SAGE));
        Ui.add(filters, place, 4);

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

        Switch available = new Switch(this);
        available.setText("只看有空位");
        available.setTextColor(Ui.INK);
        available.setMinHeight(Ui.dp(this, 48));
        available.setChecked(seatsOnly);
        available.setOnCheckedChangeListener((view, checked) -> {
            seatsOnly = checked;
            render(false);
        });
        Ui.add(filters, available, 6);
        return filters;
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
        render(false);
    }

    private void chooseDestination() {
        List<Catalog.Place> places = Catalog.ridePlaces();
        String[] labels = new String[places.size() + 1];
        labels[0] = "全部目的地";
        for (int i = 0; i < places.size(); i++) labels[i + 1] = places.get(i).name();
        int selected = 0;
        for (int i = 0; i < places.size(); i++) {
            if (places.get(i).id().equals(destination)) selected = i + 1;
        }
        new AlertDialog.Builder(this).setTitle("选择目的地")
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    destination = index == 0 ? null : places.get(index - 1).id();
                    dialog.dismiss();
                    render(false);
                }).setNegativeButton("取消", null).show();
    }

    private void places() {
        FrameLayout banner = Cards.photoPanel(this, R.drawable.campus_discovery_banner, 0xec142d22, 0x10142d22);
        LinearLayout headline = Ui.column(this);
        TextView heading = Ui.text(this, "发现地点", 26, Ui.WHITE, true);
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
            Ui.weight(actions, Ui.button(this, "查看路线", false, view -> openPlace(DetailActivity.PLACE, place.id())));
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
        FOREST("松林绿", 0xeb123c30, 0x44123c30, 0xffdbeee1, 0xff194c3d),
        BLUE("夜航蓝", 0xec14254a, 0x40152548, 0xffdfe8ff, 0xff223e73),
        AMBER("暖灯琥珀", 0xee4a281d, 0x484a281d, 0xffffe6cb, 0xff704126);

        final String label;
        final int shade;
        final int edge;
        final int pale;
        final int ink;

        ProfileTheme(String label, int shade, int edge, int pale, int ink) {
            this.label = label;
            this.shade = shade;
            this.edge = edge;
            this.pale = pale;
            this.ink = ink;
        }
    }

    private record ProfileRecords(List<Plan> plans, List<Ride> rides, List<AppliedRide> applications) {}

    private void mine(int ticket) {
        ProfileTheme theme = ProfileTheme.FOREST;
        for (ProfileTheme option : ProfileTheme.values()) {
            if (option.name().equals(session.profileTheme())) theme = option;
        }
        android.graphics.drawable.Drawable photo = getDrawable(R.drawable.campus_profile_wallpaper);
        android.graphics.drawable.Drawable wash = new android.graphics.drawable.ColorDrawable(
                (theme.pale & 0x00ffffff) | 0xd3000000);
        findViewById(R.id.main_root).setBackground(
                new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{photo, wash}));
        FrameLayout banner = profileBanner(theme);
        content.addView(banner, new LinearLayout.LayoutParams(-1, Ui.dp(this, 136)));
        LinearLayout shortcuts = Ui.row(this);
        Button favorites = Ui.button(this, "收藏地点 · " + session.favoritePlaces().size(), false, view -> {
            keyword = "";
            category = null;
            favoritesOnly = true;
            select(PLACES);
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
        query(service -> new ProfileRecords(service.listMyPlans(), service.listMyRides(),
                service.listMyApplications()), data -> {
            if (ticket == revision) showProfileRecords(records, data, current);
        }, error -> showError(records, ticket, error));

        Ui.block(content, Ui.button(this, "退出登录", false, view -> showAccountSwitch()));
    }

    private FrameLayout profileBanner(ProfileTheme theme) {
        FrameLayout banner = Cards.photoPanel(this, R.drawable.campus_profile_banner, theme.shade, theme.edge);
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
        String[] labels = {"我的计划", "我的发布", "我的申请"};
        int[] counts = {data.plans().size(), data.rides().size(), data.applications().size()};
        for (int i = 0; i < labels.length; i++) {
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
            if (i != 0) layout.setMarginStart(Ui.dp(this, 8));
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
                    profileEmpty(result, "还没有计划", "选一条路线保存，出发前可以随时回来看。",
                            "去发现地点", view -> {
                                keyword = "";
                                category = null;
                                favoritesOnly = false;
                                select(PLACES);
                            });
                } else {
                    LinearLayout plans = Ui.column(this);
                    Ui.add(result, plans, 0);
                    showPlans(plans, data.plans());
                }
            }
            case 1 -> {
                if (data.rides().isEmpty()) {
                    profileEmpty(result, "还没有发布", "有想一起走的行程，可以发给同学看。",
                            "发布拼车", view -> {
                                select(RIDES);
                                startActivityForResult(new Intent(this, PublishRideActivity.class), PUBLISH_RIDE);
                            });
                }
                for (Ride ride : data.rides()) addRide(result, ride, ride.label(System.currentTimeMillis()));
            }
            case 2 -> {
                result.setId(R.id.application_list);
                if (data.applications().isEmpty()) {
                    profileEmpty(result, "还没有申请", "看到合适的行程，可以申请加入。",
                            "去找拼车", view -> select(RIDES));
                }
                for (AppliedRide applied : data.applications()) {
                    addRide(result, applied.ride(), applied.application().status().label());
                }
            }
            default -> throw new IllegalStateException("Unknown history " + history);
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

    private void showError(LinearLayout result, int ticket, String error) {
        if (ticket != revision) return;
        result.removeAllViews();
        Ui.empty(result, "加载失败", error);
        Ui.block(result, Ui.button(this, "重试", false, view -> render(false)));
    }
}
