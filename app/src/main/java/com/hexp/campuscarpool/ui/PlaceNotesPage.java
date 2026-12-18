package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.domain.CommunityRecords.NoteComment;
import com.hexp.campuscarpool.domain.CommunityRecords.NoteLikes;
import com.hexp.campuscarpool.domain.CommunityRecords.NotePhoto;
import com.hexp.campuscarpool.domain.CommunityRecords.PlaceNote;
import com.hexp.campuscarpool.domain.CommunityService;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripTime;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

final class PlaceNotesPage {
    private record FeedItem(PlaceNote note, Bitmap cover, long likes) {}
    private record DisplayPhoto(NotePhoto photo, Bitmap image) {}
    private record Detail(PlaceNote note, List<DisplayPhoto> images, List<NoteComment> comments,
                          boolean favorite, NoteLikes likes) {}

    private final BaseActivity activity;
    private String keyword = "";
    private Category category;
    private int searchRevision;

    PlaceNotesPage(BaseActivity activity, Bundle previous) {
        this.activity = activity;
        if (previous == null) return;
        keyword = previous.getString("noteKeyword", "");
        String savedCategory = previous.getString("noteCategory");
        if (savedCategory != null) category = Category.valueOf(savedCategory);
    }

    void saveState(Bundle state) {
        state.putString("noteKeyword", keyword);
        state.putString("noteCategory", category == null ? null : category.name());
    }

    void show(LinearLayout content, long noteId, EditText search, BooleanSupplier current, Runnable backToList) {
        if (noteId == 0) {
            showList(content, search, current);
        } else {
            Ui.fit(content, Inbox.action(activity, "返回笔记列表", R.drawable.ic_form_back, view -> backToList.run()));
            LinearLayout result = Ui.column(activity);
            Ui.block(content, result);
            loadDetail(result, noteId, current);
        }
    }

    private void showList(LinearLayout content, EditText search, BooleanSupplier current) {
        search.setText(keyword);
        LinearLayout result = Ui.column(activity);
        Runnable reload = () -> loadList(result, current);
        LinearLayout tools = Ui.row(activity);
        Ui.weight(tools, Inbox.label(activity, "地点笔记"));
        Button filter = Inbox.action(activity, categoryLabel(), 0, view -> {
            Ui.hideKeyboard(activity);
            pickCategory((Button) view, result, current);
        });
        filter.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_account_switch, 0);
        filter.setCompoundDrawablePadding(Ui.dp(activity, 6));
        filter.setMaxWidth(Ui.dp(activity, activity.getResources().getConfiguration().screenWidthDp * 0.5f));
        Ui.fit(tools, filter);
        Ui.add(content, tools, 0);
        Ui.add(content, result, 0);
        search.setOnEditorActionListener((v, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            Ui.hideKeyboard(activity);
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                keyword = s.toString();
                searchRevision++;
                result.removeCallbacks(reload);
                result.postDelayed(reload, 180);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        loadList(result, current);
    }

    private String categoryLabel() {
        return "分类：" + (category == null ? "全部" : category.label());
    }

    private void pickCategory(Button button, LinearLayout result, BooleanSupplier current) {
        Category[] categories = Category.values();
        String[] names = new String[categories.length + 1];
        names[0] = "全部";
        for (int i = 0; i < categories.length; i++) names[i + 1] = categories[i].label();
        Ui.choose(activity, "选择分类", names, category == null ? 0 : category.ordinal() + 1, selected -> {
            category = selected == 0 ? null : categories[selected - 1];
            button.setText(categoryLabel());
            loadList(result, current);
        });
    }

    private void loadList(LinearLayout result, BooleanSupplier current) {
        if (!current.getAsBoolean()) return;
        int ticket = ++searchRevision;
        String search = keyword;
        Category filter = category;
        if (result.getChildCount() == 0) Ui.caption(result, "正在加载笔记…");
        activity.query(service -> {
            CommunityService community = service.community();
            List<FeedItem> entries = new ArrayList<>();
            for (PlaceNote note : community.listNotes(search, filter)) {
                Bitmap cover = note.photos().isEmpty() ? null : image(community, note.photos().get(0), 420);
                entries.add(new FeedItem(note, cover, community.noteLikes(note.id()).count()));
            }
            return entries;
        }, entries -> {
            if (!current.getAsBoolean() || ticket != searchRevision) return;
            result.removeAllViews();
            if (entries.isEmpty()) {
                boolean searching = !search.trim().isEmpty() || filter != null;
                LinearLayout empty = Inbox.group(result, 0);
                Ui.pad(empty, 8, 24);
                Cards.illustration(empty, R.drawable.art_journal,
                        searching ? "还没有符合条件的笔记" : "还没有地点笔记",
                        searching ? "换个关键词或分类试试。" : "分享沿途见闻，给同学留一份出行参考。");
                return;
            }
            LinearLayout group = Inbox.group(result, 0);
            for (FeedItem entry : entries) addCard(group, entry);
        }, error -> {
            if (current.getAsBoolean() && ticket == searchRevision) showError(result, error,
                    () -> loadList(result, current));
        });
    }

    private void addCard(LinearLayout result, FeedItem entry) {
        PlaceNote note = entry.note();
        if (result.getChildCount() > 0) Inbox.line(result);
        LinearLayout card = Ui.row(activity);
        card.setGravity(android.view.Gravity.TOP);
        Ui.pad(card, 12, 14);
        String author = activity.session.displayNameFor(note.authorId());
        int size = Ui.dp(activity, 40);
        card.addView(Inbox.avatar(activity, note.authorId(), author), new LinearLayout.LayoutParams(size, size));
        LinearLayout copy = Ui.column(activity);
        Ui.pad(copy, 12, 0);
        Ui.add(copy, Ui.text(activity, note.title(), 16, Ui.INK, true), 0);
        Ui.caption(copy, author + " · " + note.category().label());
        Ui.caption(copy, note.placeName() + " · " + entry.likes() + " 赞");
        Ui.weight(card, copy);
        if (entry.cover() != null) {
            ImageView photo = imageView(entry.cover());
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo.setBackground(Ui.shape(activity, Ui.TINT, 12, 0));
            photo.setClipToOutline(true);
            int edge = Ui.dp(activity, 64);
            card.addView(photo, new LinearLayout.LayoutParams(edge, edge));
        }
        Ui.clickable(card, view -> activity.startActivity(PhaseTwoNavigation.note(activity, note.id())));
        Ui.add(result, card, 0);
    }

    private void loadDetail(LinearLayout result, long noteId, BooleanSupplier current) {
        result.removeAllViews();
        Ui.caption(result, "正在加载笔记…");
        activity.query(service -> {
            CommunityService community = service.community();
            PlaceNote note = community.getNote(noteId);
            List<DisplayPhoto> gallery = new ArrayList<>();
            for (NotePhoto photo : note.photos()) {
                Bitmap bitmap = image(community, photo, 760);
                if (bitmap != null) gallery.add(new DisplayPhoto(photo, bitmap));
            }
            return new Detail(note, gallery, community.listComments(noteId), community.isNoteFavorite(noteId),
                    community.noteLikes(noteId));
        }, data -> {
            if (!current.getAsBoolean()) return;
            result.removeAllViews();
            showDetail(result, data, current);
        }, error -> {
            if (current.getAsBoolean()) showError(result, error, () -> loadDetail(result, noteId, current));
        });
    }

    private void showDetail(LinearLayout result, Detail data, BooleanSupplier current) {
        PlaceNote note = data.note();
        LinearLayout article = Ui.card(activity, Ui.SURFACE);
        Ui.heading(article, note.title());
        Ui.caption(article, note.category().label() + " · " + note.placeName());
        Ui.caption(article, activity.session.displayNameFor(note.authorId()) + " · "
                + TripTime.display(note.createdAt()));
        if (!note.address().isEmpty()) Ui.caption(article, note.address());
        Ui.add(article, Ui.text(activity, note.content(), 16, Ui.INK, false), 10);
        for (DisplayPhoto photo : data.images()) {
            ImageView view = imageView(photo.image());
            view.setContentDescription("查看第 " + (photo.photo().sortOrder() + 1) + " 张大图");
            view.setOnClickListener(clicked -> showFullPhoto(photo.photo(), current));
            addPhoto(article, view, 186, 10);
        }
        Ui.block(result, article);
        LinearLayout reactions = Ui.row(activity);
        Ui.weight(reactions, likeButton(note.id(), data.likes(), current));
        reactions.addView(new View(activity), new LinearLayout.LayoutParams(Ui.dp(activity, 8), 1));
        Ui.weight(reactions, favoriteButton(note.id(), data.favorite(), current));
        Ui.block(result, reactions);
        Ui.block(result, Ui.button(activity, "查看路线", true, view -> activity.startActivity(
                PhaseTwoNavigation.routes(activity, note.placeId(), note.placeName(), note.address()))));
        addCommentSection(result, note.id(), data.comments(), current);
    }

    private Button likeButton(long noteId, NoteLikes initial, BooleanSupplier current) {
        Button button = Ui.button(activity, "", false, view -> {
            Button clicked = (Button) view;
            boolean requested = !clicked.isSelected();
            clicked.setEnabled(false);
            activity.query(service -> service.community().setNoteLiked(noteId, requested), saved -> {
                if (current.getAsBoolean()) updateLike(clicked, saved);
            }, error -> restore(clicked, error, current));
        });
        updateLike(button, initial);
        return button;
    }

    private void updateLike(Button button, NoteLikes likes) {
        button.setSelected(likes.liked());
        button.setText((likes.liked() ? "取消点赞" : "点赞") + " · " + likes.count());
        button.setEnabled(true);
    }

    private Button favoriteButton(long noteId, boolean favorite, BooleanSupplier current) {
        Button button = Ui.button(activity, "", false, view -> {
            Button clicked = (Button) view;
            boolean requested = !clicked.isSelected();
            clicked.setEnabled(false);
            activity.query(service -> {
                service.community().setNoteFavorite(noteId, requested);
                return requested;
            }, saved -> {
                if (current.getAsBoolean()) updateFavorite(clicked, saved);
            }, error -> restore(clicked, error, current));
        });
        updateFavorite(button, favorite);
        return button;
    }

    private void updateFavorite(Button button, boolean favorite) {
        button.setSelected(favorite);
        button.setText(favorite ? "取消收藏" : "收藏笔记");
        button.setEnabled(true);
    }

    private void addCommentSection(LinearLayout result, long noteId, List<NoteComment> initial,
                                   BooleanSupplier current) {
        LinearLayout section = Ui.card(activity, Ui.SURFACE);
        LinearLayout entries = Ui.column(activity);
        Ui.add(section, entries, 0);
        showComments(entries, noteId, initial, current);
        EditText input = Ui.field(section, R.id.note_comment, "写评论", "留言交流，最多 200 字",
                InputType.TYPE_CLASS_TEXT, 800);
        Ui.block(section, Ui.button(activity, "发表评论", true, view -> {
            Button button = (Button) view;
            button.setEnabled(false);
            String text = input.getText().toString();
            activity.query(service -> {
                CommunityService community = service.community();
                community.addComment(noteId, text);
                return community.listComments(noteId);
            }, comments -> {
                if (!current.getAsBoolean()) return;
                Ui.hideKeyboard(activity);
                input.setText("");
                button.setEnabled(true);
                showComments(entries, noteId, comments, current);
            }, error -> restore(button, error, current));
        }));
        Ui.block(result, section);
    }

    private void showComments(LinearLayout entries, long noteId, List<NoteComment> comments,
                              BooleanSupplier current) {
        entries.removeAllViews();
        Ui.heading(entries, "评论 " + comments.size());
        String account = activity.session.active();
        for (NoteComment comment : comments) {
            Ui.add(entries, Ui.text(activity, activity.session.displayNameFor(comment.authorId()) + " · "
                    + TripTime.display(comment.createdAt()), 13, Ui.MUTED, true), 14);
            Ui.add(entries, Ui.text(activity, comment.content(), 15, Ui.INK, false), 4);
            if (comment.authorId().equals(account)) {
                Ui.add(entries, Inbox.action(activity, "删除这条评论", 0, view ->
                        new AlertDialog.Builder(activity).setMessage("删除这条评论？")
                                .setNegativeButton("取消", null).setPositiveButton("删除", (dialog, which) -> {
                                    Button button = (Button) view;
                                    button.setEnabled(false);
                                    activity.query(service -> {
                                        CommunityService community = service.community();
                                        community.deleteMyComment(comment.id());
                                        return community.listComments(noteId);
                                    }, updated -> {
                                        if (current.getAsBoolean()) showComments(entries, noteId, updated, current);
                                    }, error -> restore(button, error, current));
                                }).show()), 5);
            }
        }
    }

    private void restore(Button button, String error, BooleanSupplier current) {
        if (!current.getAsBoolean()) return;
        button.setEnabled(true);
        activity.message(error);
    }

    private void showError(LinearLayout result, String error, Runnable retry) {
        result.removeAllViews();
        Ui.empty(result, "加载失败", error);
        Ui.block(result, Ui.button(activity, "重试", false, view -> retry.run()));
    }

    private void showFullPhoto(NotePhoto photo, BooleanSupplier current) {
        activity.query(service -> image(service.community(), photo, 2048), bitmap -> {
            if (!current.getAsBoolean()) return;
            if (bitmap == null) {
                activity.message("这张图片暂时无法打开。");
                return;
            }
            ImageView view = imageView(bitmap);
            view.setAdjustViewBounds(true);
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ScrollView scroll = new ScrollView(activity);
            scroll.addView(view);
            new AlertDialog.Builder(activity).setTitle("笔记图片").setView(scroll)
                    .setPositiveButton("关闭", null).show();
        }, error -> {
            if (current.getAsBoolean()) activity.message(error);
        });
    }

    private static Bitmap image(CommunityService community, NotePhoto photo, int maxEdge) {
        File file;
        try {
            file = community.getNotePhotoFile(photo.id());
        } catch (RuleViolation missing) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        int edge = Math.max(options.outWidth, options.outHeight);
        int sample = 1;
        while (edge / sample > maxEdge) sample *= 2;
        options.inJustDecodeBounds = false;
        options.inSampleSize = sample;
        return BitmapFactory.decodeFile(file.getPath(), options);
    }

    private ImageView imageView(Bitmap bitmap) {
        ImageView view = new ImageView(activity);
        view.setImageBitmap(bitmap);
        return view;
    }

    static void addPhoto(LinearLayout parent, ImageView image, int height, int top) {
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(Ui.shape(parent.getContext(), Ui.SECONDARY_CONTAINER, Ui.CONTROL_RADIUS, 0));
        image.setClipToOutline(true);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, Ui.dp(parent.getContext(), height));
        layout.topMargin = Ui.dp(parent.getContext(), top);
        parent.addView(image, layout);
    }
}
