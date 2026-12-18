package com.hexp.campuscarpool.ui;

import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.domain.RuleViolation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class PlaceNoteEditorActivity extends DraftEditorActivity {
    private static final int PICK_IMAGES = 1;
    private static final int MAX_IMAGES = 3;
    private static final Category[] CATEGORIES = Category.values();


    private LinearLayout content;
    private LinearLayout gallery;
    private final Forms.Feedback feedback = new Forms.Feedback();
    private LinearLayout manual;
    private android.widget.TextView addressPreview;
    private Button categoryPicker;
    private EditText manualName;
    private EditText manualAddress;
    private String placeId;
    private Category category;
    private final ArrayList<Uri> selectedImages = new ArrayList<>();

    @Override protected void onCreate(Bundle previous) {
        super.onCreate(previous);
        if (!requireSession()) return;
        prepareDraft("note", R.id.note_title, R.id.note_body, R.id.note_place_name, R.id.note_address);
        Bundle state = initialChoices(previous);
        if (state != null) {
            placeId = state.getString("placeId");
            String saved = state.getString("category");
            if (saved != null) category = Category.valueOf(saved);
            for (int i = 0; i < MAX_IMAGES; i++) {
                String image = state.getString("photo" + i);
                if (image != null) selectedImages.add(Uri.parse(image));
            }
        }
        setContentView(R.layout.activity_detail);
        Ui.applyInsets(findViewById(R.id.detail_root));
        content = findViewById(R.id.detail_content);
        Ui.detailHeader(this, "发布笔记");
        buildEditor();
        restoreFields(previous);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("placeId", placeId);
        state.putString("category", category == null ? null : category.name());
        for (int i = 0; i < selectedImages.size(); i++) {
            state.putString("photo" + i, selectedImages.get(i).toString());
        }
    }

    @Override protected boolean choicesChanged() {
        return placeId != null || category != null || !selectedImages.isEmpty();
    }

    @Override protected void writeChoices(android.content.SharedPreferences.Editor editor) {
        editor.putString("placeId", placeId).putString("category", category == null ? null : category.name());
        for (int i = 0; i < selectedImages.size(); i++) {
            Uri uri = selectedImages.get(i);
            editor.putString("photo" + i, uri.toString());
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Some providers issue temporary grants only. Keep the slot visible for reselection.
            }
        }
    }

    @Override protected void beforeDraftChange(android.content.SharedPreferences previous, boolean replacing) {
        for (int i = 0; i < MAX_IMAGES; i++) {
            String value = previous.getString("photo" + i, null);
            if (value == null) continue;
            Uri uri = Uri.parse(value);
            if (replacing && selectedImages.contains(uri)) continue;
            // Android grants are app-wide; another account may still need the same document.
            String other = "demo_a".equals(session.active()) ? "demo_b" : "demo_a";
            if (getSharedPreferences("draft_v1_" + other + "_note", MODE_PRIVATE)
                    .getAll().containsValue(value)) continue;
            try {
                getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Already revoked or a temporary grant.
            }
        }
    }

    private void buildEditor() {
        LinearLayout form = Forms.section(content, null, 0);
        EditText title = Ui.input(this, R.id.note_title, "笔记标题",
                InputType.TYPE_CLASS_TEXT, 160);
        title.setTextSize(22);
        title.setBackground(null);
        Ui.pad(title, 2, 6);
        Ui.add(form, title, 0);
        Forms.counter(form, title, 40);
        Forms.rule(form);
        EditText body = multiline(form);
        Forms.counter(form, body, 1000);

        LinearLayout location = Forms.section(content, "关联地点", R.drawable.ic_md_pin);
        Button place = Ui.button(this, placeId == null ? "地点：手填或选择目录" :
                Catalog.ridePlace(placeId).name(), false, view -> pickPlace((Button) view));
        Forms.selector(place, 0, true);
        Ui.add(location, place, 12);
        addressPreview = Ui.caption(location, "");
        manual = Ui.column(this);
        Ui.add(location, manual, 0);
        manualName = Ui.field(manual, R.id.note_place_name, "地点名称", "例如：湖边书店",
                InputType.TYPE_CLASS_TEXT, 160);
        manualAddress = Ui.field(manual, R.id.note_address, "参考地址", "填写街道或附近地标",
                InputType.TYPE_CLASS_TEXT, 160);
        setManualPlaceEnabled();
        categoryPicker = Ui.button(this, category == null ? "选择分类" : category.label(),
                false, view -> pickCategory((Button) view));
        Forms.selector(categoryPicker, R.drawable.ic_inbox_journal, false);
        Ui.add(location, categoryPicker, 8);
        feedback.bind(title, body, manualName, manualAddress, categoryPicker);
        gallery = Forms.section(content, null, 0);
        refreshGallery();
        LinearLayout actions = findViewById(R.id.detail_actions);
        actions.setVisibility(View.VISIBLE);
        Ui.add(actions, Ui.button(this, "发布笔记", true, view -> publish((Button) view, title, body)), 0);
    }

    private EditText multiline(LinearLayout container) {
        EditText input = Ui.input(this, R.id.note_body, "分享你在这里的体验",
                InputType.TYPE_CLASS_TEXT, 4096);
        input.setSingleLine(false);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        input.setBackground(null);
        Ui.pad(input, 2, 8);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        Ui.add(container, input, 4);
        return input;
    }

    private void pickPlace(Button button) {
        Ui.hideKeyboard(this);
        List<Catalog.Place> places = Catalog.ridePlaces();
        String[] names = new String[places.size() + 1];
        names[0] = "手填新地点";
        for (int i = 0; i < places.size(); i++) names[i + 1] = places.get(i).name();
        int selected = 0;
        for (int i = 0; i < places.size(); i++) {
            if (places.get(i).id().equals(placeId)) selected = i + 1;
        }
        Ui.choose(this, "选择地点", names, selected, index -> {
            placeId = index == 0 ? null : places.get(index - 1).id();
            button.setText(names[index]);
            feedback.clear();
            setManualPlaceEnabled();
        });
    }

    private void setManualPlaceEnabled() {
        // A catalog selection is a preview, not a destructive edit of the manual draft.
        manual.setVisibility(placeId == null ? View.VISIBLE : View.GONE);
        addressPreview.setVisibility(placeId == null ? View.GONE : View.VISIBLE);
        if (placeId != null) addressPreview.setText(Catalog.ridePlace(placeId).address());
    }

    private void pickCategory(Button button) {
        Ui.hideKeyboard(this);
        String[] labels = new String[CATEGORIES.length];
        for (int i = 0; i < CATEGORIES.length; i++) labels[i] = CATEGORIES[i].label();
        Ui.choose(this, "选择分类", labels, category == null ? -1 : category.ordinal(), index -> {
            category = CATEGORIES[index];
            button.setText(category.label());
        });
    }

    private void refreshGallery() {
        gallery.removeAllViews();
        Ui.heading(gallery, "图片 " + selectedImages.size() + " / " + MAX_IMAGES);
        for (int i = 0; i < selectedImages.size(); i++) {
            Uri uri = selectedImages.get(i);
            ImageView preview = new ImageView(this);
            try {
                preview.setImageBitmap(decode(uri, 320));
            } catch (IOException | RuntimeException error) {
                Ui.caption(gallery, "图片已失效，请移除后重新选择");
            }
            PlaceNotesPage.addPhoto(gallery, preview, 104, 8);
            Ui.add(gallery, Ui.button(this, "移除第 " + (i + 1) + " 张", false, view -> {
                selectedImages.remove(uri);
                refreshGallery();
            }), 4);
        }
        if (selectedImages.size() < MAX_IMAGES) {
            Ui.block(gallery, Inbox.action(this, "从相册选图", R.drawable.ic_form_photo, view -> {
                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(picker, PICK_IMAGES);
            }));
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_IMAGES || resultCode != RESULT_OK || data == null) return;
        int previousCount = selectedImages.size();
        ClipData photos = data.getClipData();
        if (photos != null) {
            for (int i = 0; i < photos.getItemCount(); i++) addSelection(photos.getItemAt(i).getUri());
        } else {
            addSelection(data.getData());
        }
        refreshGallery();
        if (photos != null && photos.getItemCount() > MAX_IMAGES - previousCount) message("最多保留 3 张图片。");
    }

    private void addSelection(Uri uri) {
        if (uri != null && selectedImages.size() < MAX_IMAGES && !selectedImages.contains(uri)) {
            selectedImages.add(uri);
        }
    }

    private Bitmap decode(Uri uri, int maxEdge) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
            int edge = Math.max(info.getSize().getHeight(), info.getSize().getWidth());
            decoder.setTargetSampleSize(Math.max(1, (edge + maxEdge - 1) / maxEdge));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    private void publish(Button button, EditText title, EditText body) {
        if (saving || !requireSession()) return;
        feedback.clear();
        int titleSize = Forms.length(title.getText());
        int bodySize = Forms.length(body.getText());
        if (titleSize == 0 || titleSize > 40) {
            feedback.show(title, "标题请填写 1 至 40 字。");
            return;
        }
        if (bodySize == 0 || bodySize > 1000) {
            feedback.show(body, "正文请填写 1 至 1000 字。");
            return;
        }
        if (placeId == null && Forms.length(manualName.getText()) == 0) {
            feedback.show(manualName, "请填写地点名称，或从目录选择。");
            return;
        }
        if (placeId == null && Forms.length(manualAddress.getText()) == 0) {
            feedback.show(manualAddress, "请填写参考地址。");
            return;
        }
        if (category == null) {
            feedback.show(categoryPicker, "请选择笔记分类。");
            return;
        }
        String selectedPlace = placeId;
        String name = manualName.getText().toString();
        String address = manualAddress.getText().toString();
        String headline = title.getText().toString();
        String article = body.getText().toString();
        Category selectedCategory = category;
        List<Uri> images = new ArrayList<>(selectedImages);
        Ui.hideKeyboard(this);
        saving = true;
        button.setEnabled(false);
        button.setText("正在发布…");
        query(service -> service.community().publishNote(selectedPlace, name, address, selectedCategory,
                headline, article, images), id -> {
            clearDraft();
            startActivity(PhaseTwoNavigation.note(this, id));
            finish();
        }, error -> {
            saving = false;
            button.setEnabled(true);
            button.setText("发布笔记");
            message(error);
        });
    }
}
